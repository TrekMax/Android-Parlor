package com.listenai.localparlor.core.model

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine

@OptIn(ExperimentalApi::class)
class LiteRtAssistantEngine(
  private val context: Context,
  private val modelResolver: ModelResolver = ModelResolver(context),
) : AssistantEngine {
  private var engine: Engine? = null
  private var conversation: Conversation? = null

  override suspend fun warmUp(modelPath: String?, loadMode: ModelLoadMode): String? {
    val model =
      runCatching { modelResolver.resolve(modelPath) }
        .getOrElse { throwable -> return throwable.message ?: "模型文件解析失败" }
    var lastError: Throwable? = null
    LiteRtLoadPlan.backendAttempts(loadMode).forEach { backendAttempt ->
      close()
      val result = runCatching { initialize(model.absolutePath, backendAttempt) }
      if (result.isSuccess) return null
      lastError = result.exceptionOrNull()
      Log.w(TAG, "LiteRT 初始化失败，backendAttempt=$backendAttempt", lastError)
    }
    close()
    val message = lastError?.message ?: "模型初始化失败"
    return if (loadMode == ModelLoadMode.Gpu) "GPU 加载失败，请切换 CPU 或自动切换：$message"
    else message
  }

  private fun initialize(modelPath: String, backendAttempt: LiteRtBackendAttempt) {
    var newEngine: Engine? = null
    try {
      val engineConfig =
        EngineConfig(
          modelPath = modelPath,
          backend = backendAttempt.languageBackend.toLiteRtBackend(),
          audioBackend = backendAttempt.audioBackend.toLiteRtBackend(),
          visionBackend = backendAttempt.visionBackend.toLiteRtBackend(),
          maxNumTokens = LiteRtLoadPlan.DEFAULT_MAX_NUM_TOKENS,
          cacheDir = context.cacheDir.absolutePath,
        )
      newEngine = Engine(engineConfig)
      newEngine.initialize()
      engine = newEngine
      conversation =
        newEngine.createConversation(ConversationConfig(systemInstruction = systemInstruction()))
      newEngine = null
    } finally {
      newEngine?.runCatching { close() }
    }
  }

  private fun LiteRtBackendMode.toLiteRtBackend(): Backend =
    when (this) {
      LiteRtBackendMode.Gpu -> Backend.GPU()
      LiteRtBackendMode.Cpu -> Backend.CPU()
    }

  private fun systemInstruction(): Contents =
    Contents.of(
      """
      你是一个本地运行的中文语音助手。回答要短、自然、口语化。
      当用户问题需要画面时才结合画面；画面不相关时不要强行描述。
      如果系统提供确定性上下文，优先使用该上下文回答时间、日期或天气。
      """.trimIndent()
    )

  override fun respond(request: AssistantRequest): Flow<AssistantEvent> = callbackFlow {
    val output = this
    val activeConversation = conversation
    if (activeConversation == null) {
      trySend(AssistantEvent.Failed("本地模型尚未初始化"))
      output.close()
      return@callbackFlow
    }

    suspend fun send(contents: Contents): String =
      suspendCancellableCoroutine { continuation ->
        val buffer = StringBuilder()
        runCatching {
            activeConversation.sendMessageAsync(
              contents,
              object : MessageCallback {
                override fun onMessage(message: Message) {
                  buffer.clear()
                  buffer.append(message.toString())
                }

                override fun onDone() {
                  if (continuation.isActive) continuation.resume(buffer.toString())
                }

                override fun onError(throwable: Throwable) {
                  if (continuation.isActive) continuation.resume("")
                }
              },
            )
          }
          .onFailure {
            if (continuation.isActive) continuation.resume("")
          }
      }

    val typedText = request.text?.trim().orEmpty()
    val audioWav = request.audioWav
    if (typedText.isBlank() && audioWav == null) {
      trySend(AssistantEvent.Failed("缺少输入内容"))
      output.close()
      return@callbackFlow
    }

    val transcript =
      if (typedText.isNotBlank()) {
        typedText
      } else {
        val transcribeOutput =
          send(
            Contents.of(
              listOf(
                Content.AudioBytes(audioWav!!),
                Content.Text("请准确转写这段语音中的用户原话，只输出 <transcript>原话</transcript>。"),
              )
            )
          )
        ModelOutputParser.extractTaggedValue(transcribeOutput, "transcript")
          .ifBlank { transcribeOutput.trim() }
      }
    trySend(AssistantEvent.Transcript(transcript))
    val deterministicContext =
      request.deterministicContext ?: request.deterministicContextLookup(transcript)

    val answerContents = mutableListOf<Content>()
    request.cameraFrame?.let { answerContents += Content.ImageBytes(it.toPngBytes()) }
    audioWav?.let { answerContents += Content.AudioBytes(it) }
    answerContents +=
      Content.Text(
        """
        用户原话：$transcript
        ${deterministicContext?.let { "确定性上下文：$it" } ?: ""}

        请直接回答用户。回答要求短、自然、口语化。
        如果画面与问题相关，可以结合画面；如果不相关，不要强行提画面。
        只输出 <reply>回答</reply>。
        """.trimIndent()
      )

    val rawReplyBuffer = StringBuilder()
    var emitted = ""
    fun currentReplyText(): String =
      ModelOutputParser.extractTaggedValue(rawReplyBuffer.toString(), "reply")
        .ifBlank { ModelOutputParser.cleanReply(rawReplyBuffer.toString()) }

    fun appendRawReply(raw: String): String {
      if (raw.startsWith(rawReplyBuffer.toString())) {
        rawReplyBuffer.clear()
        rawReplyBuffer.append(raw)
      } else {
        rawReplyBuffer.append(raw)
      }
      return currentReplyText()
    }

    fun emitReplyText(reply: String) {
      if (reply.isBlank() || reply.length <= emitted.length) return
      val delta = reply.substring(emitted.length)
      emitted = reply
      trySend(AssistantEvent.ReplyDelta(delta))
    }

    runCatching {
        activeConversation.sendMessageAsync(
          Contents.of(answerContents),
          object : MessageCallback {
            override fun onMessage(message: Message) {
              emitReplyText(appendRawReply(message.toString()))
            }

            override fun onDone() {
              if (emitted.isBlank()) {
                Log.w(TAG, "模型没有生成有效回复，rawReply=$rawReplyBuffer")
                emitReplyText("我这次没有生成有效回复，请再说一遍。")
              }
              trySend(AssistantEvent.Completed)
              output.close()
            }

            override fun onError(throwable: Throwable) {
              trySend(AssistantEvent.Failed(throwable.message ?: "推理失败"))
              output.close()
            }
          },
        )
      }
      .onFailure { throwable ->
        trySend(AssistantEvent.Failed(throwable.message ?: "推理失败"))
        output.close()
      }

    awaitClose { runCatching { activeConversation.cancelProcess() } }
  }

  override fun close() {
    conversation?.runCatching { close() }
    engine?.runCatching { close() }
    conversation = null
    engine = null
  }

  private fun Bitmap.toPngBytes(): ByteArray {
    val stream = ByteArrayOutputStream()
    compress(Bitmap.CompressFormat.PNG, 90, stream)
    return stream.toByteArray()
  }

  companion object {
    private const val TAG = "LiteRtAssistantEngine"
  }
}
