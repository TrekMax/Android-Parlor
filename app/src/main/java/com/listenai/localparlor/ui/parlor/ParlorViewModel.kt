package com.listenai.localparlor.ui.parlor

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.listenai.localparlor.core.audio.VoiceActivityRecorder
import com.listenai.localparlor.core.audio.WavEncoder
import com.listenai.localparlor.core.model.AssistantEngine
import com.listenai.localparlor.core.model.AssistantEvent
import com.listenai.localparlor.core.model.AssistantRequest
import com.listenai.localparlor.core.model.LiteRtAssistantEngine
import com.listenai.localparlor.core.session.AppSessionGuard
import com.listenai.localparlor.core.tools.AssistantTools
import com.listenai.localparlor.core.tts.AndroidStreamingTtsPlayer
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ConversationPhase(val label: String) {
  Loading("Loading"),
  Listening("Listening"),
  Thinking("Thinking"),
  Speaking("Speaking"),
  Disconnected("Disconnected"),
}

data class ConversationTurn(
  val id: String = UUID.randomUUID().toString(),
  val transcript: String = "",
  val reply: String = "",
  val imageAttached: Boolean = false,
)

data class ParlorUiState(
  val phase: ConversationPhase = ConversationPhase.Loading,
  val statusText: String = "正在准备本地会话",
  val cameraEnabled: Boolean = true,
  val amplitude: Float = 0f,
  val waveform: List<Float> = List(28) { 0f },
  val currentTranscript: String = "",
  val currentReply: String = "",
  val turns: List<ConversationTurn> = emptyList(),
)

class ParlorViewModel(application: Application) : AndroidViewModel(application) {
  private val ownerId = UUID.randomUUID().toString()
  private val engine: AssistantEngine = LiteRtAssistantEngine(application.applicationContext)
  private val tools = AssistantTools()
  private val tts = AndroidStreamingTtsPlayer(application.applicationContext)
  private val _uiState = MutableStateFlow(ParlorUiState())
  val uiState: StateFlow<ParlorUiState> = _uiState.asStateFlow()

  private var recorder: VoiceActivityRecorder? = null
  private var activeJob: Job? = null
  @Volatile private var inputSuppressed = false
  @Volatile private var latestFrame: Bitmap? = null

  fun start() {
    if (recorder != null || activeJob?.isActive == true) return
    if (!AppSessionGuard.instance.acquire(ownerId)) {
      _uiState.update {
        it.copy(
          phase = ConversationPhase.Disconnected,
          statusText = "已有活跃语音会话，请关闭其它页面或稍后再试",
        )
      }
      return
    }

    _uiState.update {
      it.copy(phase = ConversationPhase.Loading, statusText = "正在加载本地模型")
    }
    activeJob =
      viewModelScope.launch {
        val error = engine.warmUp()
        if (error != null) {
          _uiState.update {
            it.copy(phase = ConversationPhase.Disconnected, statusText = error)
          }
          return@launch
        }
        startRecorder()
        _uiState.update {
          it.copy(phase = ConversationPhase.Listening, statusText = "正在听")
        }
      }
  }

  fun toggleCamera() {
    _uiState.update {
      it.copy(
        cameraEnabled = !it.cameraEnabled,
        statusText = if (it.cameraEnabled) "摄像头已关闭" else "摄像头已打开",
      )
    }
  }

  fun onCameraFrame(bitmap: Bitmap) {
    latestFrame?.recycle()
    latestFrame = bitmap.copy(Bitmap.Config.ARGB_8888, false)
  }

  private fun startRecorder() {
    val context = getApplication<Application>().applicationContext
    recorder =
      VoiceActivityRecorder(
          context = context,
          scope = viewModelScope,
          inputSuppressed = { inputSuppressed },
          onAmplitude = ::updateAmplitude,
          onSpeechStarted = {
            if (_uiState.value.phase == ConversationPhase.Listening) {
              _uiState.update { it.copy(statusText = "正在听你说话") }
            }
          },
          onUtterance = ::handleUtterance,
          onError = { message ->
            _uiState.update {
              it.copy(phase = ConversationPhase.Disconnected, statusText = message)
            }
          },
        )
        .also { it.start() }
  }

  private fun updateAmplitude(amplitude: Float) {
    _uiState.update {
      it.copy(amplitude = amplitude, waveform = (it.waveform.drop(1) + amplitude).takeLast(28))
    }
  }

  private fun handleUtterance(pcm: ByteArray) {
    if (_uiState.value.phase != ConversationPhase.Listening || pcm.isEmpty()) return
    inputSuppressed = true
    val image =
      if (_uiState.value.cameraEnabled) latestFrame?.copy(Bitmap.Config.ARGB_8888, false) else null
    val turn = ConversationTurn(imageAttached = image != null)
    _uiState.update {
      it.copy(
        phase = ConversationPhase.Thinking,
        statusText = "正在理解",
        currentTranscript = "正在识别...",
        currentReply = "",
        turns = it.turns + turn,
      )
    }

    viewModelScope.launch {
      val ttsChannel = Channel<String>(Channel.UNLIMITED)
      val ttsJob =
        launch {
          tts.speak(
            textFlow = ttsChannel.consumeAsFlow(),
            onStarted = {
              _uiState.update {
                it.copy(phase = ConversationPhase.Speaking, statusText = "正在回答")
              }
            },
            onFinished = {
              viewModelScope.launch {
                _uiState.update {
                  it.copy(phase = ConversationPhase.Speaking, statusText = "回声冷却中")
                }
                delay(ECHO_COOLDOWN_MS)
                inputSuppressed = false
                _uiState.update {
                  it.copy(
                    phase = ConversationPhase.Listening,
                    statusText = "正在听",
                    currentTranscript = "",
                    currentReply = "",
                  )
                }
              }
            },
          )
        }

      engine
        .respond(
          AssistantRequest(
            audioWav = WavEncoder.encodeMono16Bit(pcm, VoiceActivityRecorder.SAMPLE_RATE),
            cameraFrame = image,
            deterministicContext = null,
            deterministicContextLookup = { transcript -> tools.lookupRequestContext(transcript) },
          )
        )
        .collect { event ->
          when (event) {
            is AssistantEvent.Transcript -> {
              _uiState.updateTurn(turn.id) {
                it.copy(currentTranscript = event.text, turns = it.turns.replaceTurn(turn.id) { t -> t.copy(transcript = event.text) })
              }
            }

            is AssistantEvent.ReplyDelta -> {
              ttsChannel.trySend(event.text)
              _uiState.updateTurn(turn.id) {
                val reply = it.currentReply + event.text
                it.copy(
                  currentReply = reply,
                  turns = it.turns.replaceTurn(turn.id) { t -> t.copy(reply = reply) },
                )
              }
            }

            AssistantEvent.Completed -> {
              ttsChannel.close()
            }

            is AssistantEvent.Failed -> {
              ttsChannel.close()
              inputSuppressed = false
              _uiState.update {
                it.copy(phase = ConversationPhase.Disconnected, statusText = event.message)
              }
            }
          }
        }
      ttsChannel.close()
      ttsJob.join()
    }
  }

  private fun MutableStateFlow<ParlorUiState>.updateTurn(
    turnId: String,
    transform: (ParlorUiState) -> ParlorUiState,
  ) {
    update(transform)
  }

  private fun List<ConversationTurn>.replaceTurn(
    turnId: String,
    transform: (ConversationTurn) -> ConversationTurn,
  ): List<ConversationTurn> = map { if (it.id == turnId) transform(it) else it }

  override fun onCleared() {
    recorder?.stop()
    engine.close()
    tts.close()
    latestFrame?.recycle()
    AppSessionGuard.instance.release(ownerId)
    super.onCleared()
  }

  companion object {
    private const val ECHO_COOLDOWN_MS = 1_200L
  }
}
