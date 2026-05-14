package com.listenai.localparlor.core.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.listenai.localparlor.BuildConfig
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

data class TtsVoiceConfig(
  val fixedVoiceName: String = BuildConfig.DEFAULT_TTS_VOICE_NAME,
  val voiceDescription: String = BuildConfig.TTS_VOICE_DESCRIPTION,
  val referenceAudio: String = BuildConfig.TTS_REFERENCE_AUDIO,
  val referenceText: String = BuildConfig.TTS_REFERENCE_TEXT,
)

class AndroidStreamingTtsPlayer(
  private val context: Context,
  private val config: TtsVoiceConfig = TtsVoiceConfig(),
) {
  private var tts: TextToSpeech? = null
  private val pending = linkedMapOf<String, CompletableDeferred<Unit>>()

  suspend fun speak(textFlow: Flow<String>, onStarted: () -> Unit, onFinished: () -> Unit) {
    val engine = ensureTts()
    var hasStarted = false
    val buffer = StringBuilder()

    fun flush(force: Boolean = false) {
      val chunk = takeSpeakableChunk(buffer, force) ?: return
      if (!hasStarted) {
        hasStarted = true
        onStarted()
      }
      speakChunk(engine, chunk)
    }

    textFlow.collect { delta ->
      buffer.append(delta)
      flush(force = buffer.length >= 32)
    }
    flush(force = true)
    pending.values.toList().forEach { it.await() }
    onFinished()
  }

  fun stop() {
    tts?.stop()
    pending.values.forEach { it.complete(Unit) }
    pending.clear()
  }

  fun close() {
    stop()
    tts?.shutdown()
    tts = null
  }

  private suspend fun ensureTts(): TextToSpeech =
    withContext(Dispatchers.Main) {
      tts?.let { return@withContext it }
      suspendCancellableCoroutine { continuation ->
        var created: TextToSpeech? = null
        created =
          TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS && created != null) {
              val engine = created!!
              engine.language = Locale.CHINESE
              if (config.fixedVoiceName.isNotBlank()) {
                engine.voices.firstOrNull { it.name == config.fixedVoiceName }?.let {
                  engine.voice = it
                }
              }
              engine.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                  override fun onStart(utteranceId: String?) = Unit

                  override fun onDone(utteranceId: String?) {
                    utteranceId?.let { pending.remove(it)?.complete(Unit) }
                  }

                  @Deprecated("Deprecated in Java")
                  override fun onError(utteranceId: String?) {
                    utteranceId?.let { pending.remove(it)?.complete(Unit) }
                  }

                  override fun onError(utteranceId: String?, errorCode: Int) {
                    utteranceId?.let { pending.remove(it)?.complete(Unit) }
                  }
                }
              )
              tts = engine
              continuation.resume(engine)
            } else {
              continuation.resumeWith(Result.failure(IllegalStateException("TTS 初始化失败")))
            }
          }
      }
    }

  private fun speakChunk(engine: TextToSpeech, chunk: String) {
    val utteranceId = UUID.randomUUID().toString()
    pending[utteranceId] = CompletableDeferred()
    engine.speak(
      chunk,
      TextToSpeech.QUEUE_ADD,
      Bundle().apply { putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId) },
      utteranceId,
    )
  }

  private fun takeSpeakableChunk(buffer: StringBuilder, force: Boolean): String? {
    if (buffer.isEmpty()) return null
    val punctuationIndex = buffer.indexOfFirst { it in "。！？!?；;\n" }
    val endIndex =
      when {
        punctuationIndex >= 0 -> punctuationIndex + 1
        force -> buffer.length
        else -> return null
      }
    val chunk = buffer.substring(0, endIndex).trim()
    buffer.delete(0, endIndex)
    return chunk.ifBlank { null }
  }
}
