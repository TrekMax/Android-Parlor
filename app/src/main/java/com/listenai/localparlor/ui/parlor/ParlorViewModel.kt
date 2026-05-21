package com.listenai.localparlor.ui.parlor

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.listenai.localparlor.BuildConfig
import com.listenai.localparlor.core.audio.SherpaOnnxVad
import com.listenai.localparlor.core.audio.VadConfig
import com.listenai.localparlor.core.audio.VadDebugSnapshot
import com.listenai.localparlor.core.audio.VadState
import com.listenai.localparlor.core.audio.VoiceActivityRecorder
import com.listenai.localparlor.core.audio.WavEncoder
import com.listenai.localparlor.core.audio.sanitized
import com.listenai.localparlor.core.model.AssistantEngine
import com.listenai.localparlor.core.model.AssistantEvent
import com.listenai.localparlor.core.model.AssistantRequest
import com.listenai.localparlor.core.model.LiteRtAssistantEngine
import com.listenai.localparlor.core.model.ModelLoadMode
import com.listenai.localparlor.core.modelstore.LocalModel
import com.listenai.localparlor.core.modelstore.ModelCatalog
import com.listenai.localparlor.core.modelstore.ModelDownloadRepository
import com.listenai.localparlor.core.modelstore.ModelDownloadState
import com.listenai.localparlor.core.modelstore.ModelSettingsStore
import com.listenai.localparlor.core.session.AppSessionGuard
import com.listenai.localparlor.core.tools.AssistantTools
import com.listenai.localparlor.core.tts.AndroidStreamingTtsPlayer
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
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

enum class CameraFacing(val label: String) {
  Back("后置"),
  Front("前置"),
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
  val cameraFacing: CameraFacing = CameraFacing.Back,
  val amplitude: Float = 0f,
  val waveform: List<Float> = List(28) { 0f },
  val vadConfig: VadConfig = VadConfig(),
  val vadState: VadState = VadState.Idle,
  val vadEvent: String = "None",
  val vadTransition: String = "Idle -> Idle",
  val inputSuppressed: Boolean = false,
  val currentTranscript: String = "",
  val currentReply: String = "",
  val typedMessage: String = "",
  val turns: List<ConversationTurn> = emptyList(),
  val models: List<LocalModel> = emptyList(),
  val selectedModelPath: String? = null,
  val modelLoadMode: ModelLoadMode = ModelLoadMode.Gpu,
  val downloadUrl: String = "",
  val downloadState: ModelDownloadState = ModelDownloadState.Idle,
  val showSettings: Boolean = false,
)

class ParlorViewModel(application: Application) : AndroidViewModel(application) {
  private val ownerId = UUID.randomUUID().toString()
  private val appContext = application.applicationContext
  private val appModelsDir =
    File(application.getExternalFilesDir(null) ?: application.filesDir, "models").apply { mkdirs() }
  private val modelSettingsStore = ModelSettingsStore(appContext)
  private val modelCatalog =
    ModelCatalog(
      buildList {
        BuildConfig.LOCAL_MODEL_DIR.takeIf { it.isNotBlank() }?.let { add(File(it)) }
        add(appModelsDir)
      }
    )
  private val downloader = ModelDownloadRepository(appContext, appModelsDir)
  private var engine: AssistantEngine = LiteRtAssistantEngine(appContext)
  private val tools = AssistantTools()
  private val tts = AndroidStreamingTtsPlayer(appContext)
  private val _uiState = MutableStateFlow(ParlorUiState())
  val uiState: StateFlow<ParlorUiState> = _uiState.asStateFlow()

  private var recorder: VoiceActivityRecorder? = null
  private var activeJob: Job? = null
  private var requestJob: Job? = null
  private var downloadObservationJob: Job? = null
  @Volatile private var inputSuppressed = false
  @Volatile private var latestFrame: Bitmap? = null

  init {
    _uiState.update {
      it.copy(
        downloadUrl = modelSettingsStore.downloadUrl,
        modelLoadMode = modelSettingsStore.modelLoadMode,
        vadConfig = modelSettingsStore.vadConfig,
      )
    }
    refreshModels()
    modelSettingsStore.activeDownloadWorkId
      ?.let { id -> runCatching { UUID.fromString(id) }.getOrNull() }
      ?.let(::observeDownloadWork)
  }

  fun start() {
    if (recorder != null || activeJob?.isActive == true) return
    refreshModels()
    val selectedModelPath = _uiState.value.selectedModelPath
    if (selectedModelPath == null) {
      _uiState.update {
        it.copy(
          phase = ConversationPhase.Disconnected,
          statusText = "请先在设置页下载或选择 .litertlm 模型",
        )
      }
      return
    }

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
        val error = engine.warmUp(selectedModelPath, _uiState.value.modelLoadMode)
        if (error != null) {
          engine.close()
          AppSessionGuard.instance.release(ownerId)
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

  fun toggleCameraFacing() {
    _uiState.update {
      it.copy(
        cameraFacing =
          when (it.cameraFacing) {
            CameraFacing.Back -> CameraFacing.Front
            CameraFacing.Front -> CameraFacing.Back
          }
      )
    }
  }

  fun setTypedMessage(message: String) {
    val suppressVad = message.isNotBlank()
    inputSuppressed = suppressVad
    _uiState.update { it.copy(typedMessage = message, inputSuppressed = suppressVad) }
  }

  fun submitTypedMessage() {
    val text = _uiState.value.typedMessage.trim()
    if (text.isBlank()) return
    submitAssistantRequest(audioPcm = null, typedText = text)
  }

  fun openSettings() {
    refreshModels()
    _uiState.update { it.copy(showSettings = true) }
  }

  fun closeSettings() {
    _uiState.update { it.copy(showSettings = false) }
  }

  fun setDownloadUrl(url: String) {
    modelSettingsStore.downloadUrl = url
    _uiState.update { it.copy(downloadUrl = url) }
  }

  fun downloadModel() {
    val url = _uiState.value.downloadUrl.trim()
    modelSettingsStore.downloadUrl = url
    downloadObservationJob?.cancel()
    val fileName = ModelCatalog.targetFileNameFromUrl(url).orEmpty()
    val workId =
      runCatching { downloader.enqueue(url) }
        .getOrElse { throwable ->
          _uiState.update {
            it.copy(
              downloadState = ModelDownloadState.Failed(throwable.message ?: "模型下载失败"),
              statusText = throwable.message ?: "模型下载失败",
            )
          }
          return
        }
    modelSettingsStore.activeDownloadWorkId = workId.toString()
    _uiState.update {
      it.copy(
        downloadState = ModelDownloadState.Queued(url = url, fileName = fileName),
        statusText = "模型下载已进入后台任务",
      )
    }
    observeDownloadWork(workId)
  }

  private fun observeDownloadWork(workId: UUID) {
    downloadObservationJob?.cancel()
    downloadObservationJob =
      viewModelScope.launch {
        downloader.observe(workId).collect { state ->
          handleDownloadState(state)
        }
      }
  }

  private fun handleDownloadState(state: ModelDownloadState) {
    when (state) {
      ModelDownloadState.Idle -> _uiState.update { it.copy(downloadState = state) }
      is ModelDownloadState.Queued ->
        _uiState.update {
          it.copy(downloadState = state, statusText = "等待网络后继续下载模型")
        }
      is ModelDownloadState.Running ->
        _uiState.update {
          it.copy(downloadState = state, statusText = "正在后台下载模型 ${state.fileName}")
        }
      is ModelDownloadState.Completed -> {
        modelSettingsStore.activeDownloadWorkId = null
        modelSettingsStore.selectedModelPath = state.model.path
        refreshModels()
        _uiState.update {
          it.copy(
            downloadState = state,
            selectedModelPath = state.model.path,
            statusText = "模型下载完成：${state.model.name}",
          )
        }
        restartSessionAfterModelChange("正在加载新模型")
      }
      is ModelDownloadState.Failed -> {
        modelSettingsStore.activeDownloadWorkId = null
        _uiState.update { it.copy(downloadState = state, statusText = state.message) }
      }
    }
  }

  fun selectModel(path: String) {
    if (path == _uiState.value.selectedModelPath) return
    if (!canSwitchModelNow()) {
      _uiState.update { it.copy(statusText = "请等待当前回答结束后再切换模型") }
      return
    }

    modelSettingsStore.selectedModelPath = path
    _uiState.update {
      it.copy(
        selectedModelPath = path,
        statusText = "已选择模型：${File(path).name}",
        currentTranscript = "",
        currentReply = "",
      )
    }
    restartSessionAfterModelChange("正在加载所选模型")
  }

  fun selectModelLoadMode(loadMode: ModelLoadMode) {
    if (loadMode == _uiState.value.modelLoadMode) return
    if (!canSwitchModelNow()) {
      _uiState.update { it.copy(statusText = "请等待当前回答结束后再切换加载方式") }
      return
    }

    modelSettingsStore.modelLoadMode = loadMode
    _uiState.update {
      it.copy(
        modelLoadMode = loadMode,
        statusText = "已选择加载方式：${loadMode.label}",
        currentTranscript = "",
        currentReply = "",
      )
    }
    restartSessionAfterModelChange("正在按 ${loadMode.label} 加载模型")
  }

  fun setVadPositiveSpeechThreshold(value: Float) {
    updateVadConfig { it.copy(positiveSpeechThreshold = value) }
  }

  fun setVadNegativeSpeechThreshold(value: Float) {
    updateVadConfig { it.copy(negativeSpeechThreshold = value) }
  }

  fun setVadMinSpeechMs(value: Long) {
    updateVadConfig { it.copy(minSpeechMs = value) }
  }

  fun setVadRedemptionMs(value: Long) {
    updateVadConfig { it.copy(redemptionMs = value) }
  }

  fun onCameraFrame(bitmap: Bitmap) {
    latestFrame?.recycle()
    latestFrame = bitmap.copy(Bitmap.Config.ARGB_8888, false)
  }

  private fun updateVadConfig(transform: (VadConfig) -> VadConfig) {
    val updated = transform(_uiState.value.vadConfig).sanitized()
    modelSettingsStore.vadConfig = updated
    _uiState.update { it.copy(vadConfig = updated) }
    restartRecorderWithCurrentVadConfig()
  }

  private fun restartRecorderWithCurrentVadConfig() {
    val existingRecorder = recorder ?: return
    existingRecorder.stop()
    recorder = null
    startRecorder()
  }

  private fun refreshModels() {
    val models = modelCatalog.listModels()
    val selectedModelPath =
      modelSettingsStore.selectedModelPath?.takeIf { selected ->
        models.any { it.path == selected }
      } ?: models.firstOrNull()?.path
    if (selectedModelPath != modelSettingsStore.selectedModelPath) {
      modelSettingsStore.selectedModelPath = selectedModelPath
    }
    _uiState.update {
      it.copy(
        models = models,
        selectedModelPath = selectedModelPath,
        modelLoadMode = modelSettingsStore.modelLoadMode,
        downloadUrl = modelSettingsStore.downloadUrl,
        vadConfig = modelSettingsStore.vadConfig,
      )
    }
  }

  private fun canSwitchModelNow(): Boolean =
    _uiState.value.phase !in
      setOf(ConversationPhase.Loading, ConversationPhase.Thinking, ConversationPhase.Speaking)

  private fun restartSessionAfterModelChange(statusText: String) {
    if (!canSwitchModelNow()) return
    recorder?.stop()
    recorder = null
    activeJob?.cancel()
    activeJob = null
    setInputSuppressed(false)
    engine.close()
    engine = LiteRtAssistantEngine(appContext)
    AppSessionGuard.instance.release(ownerId)
    _uiState.update {
      it.copy(
        phase = ConversationPhase.Loading,
        statusText = statusText,
        currentTranscript = "",
        currentReply = "",
      )
    }
    start()
  }

  private fun startRecorder() {
    val newRecorder =
      VoiceActivityRecorder(
          context = appContext,
          scope = viewModelScope,
          vad = SherpaOnnxVad.create(appContext, _uiState.value.vadConfig),
          inputSuppressed = { inputSuppressed },
          onAmplitude = ::updateAmplitude,
          onVadDebug = ::updateVadDebug,
          onSpeechStarted = {
            if (_uiState.value.phase == ConversationPhase.Listening) {
              _uiState.update { it.copy(statusText = "正在听你说话") }
            }
          },
          onUtterance = ::handleUtterance,
          onError = { message ->
            recorder?.stop()
            recorder = null
            AppSessionGuard.instance.release(ownerId)
            _uiState.update {
              it.copy(phase = ConversationPhase.Disconnected, statusText = message)
            }
          },
        )
    recorder = newRecorder
    newRecorder.start()
  }

  private fun updateAmplitude(amplitude: Float) {
    _uiState.update {
      it.copy(amplitude = amplitude, waveform = (it.waveform.drop(1) + amplitude).takeLast(28))
    }
  }

  private fun updateVadDebug(snapshot: VadDebugSnapshot) {
    _uiState.update {
      it.copy(
        vadState = snapshot.state,
        vadEvent = snapshot.event,
        vadTransition =
          if (snapshot.previousState != snapshot.state) {
            "${snapshot.previousState.name} -> ${snapshot.state.name}"
          } else {
            it.vadTransition
          },
        inputSuppressed = snapshot.inputSuppressed,
      )
    }
  }

  private fun setInputSuppressed(suppressed: Boolean) {
    inputSuppressed = suppressed
    _uiState.update { it.copy(inputSuppressed = suppressed) }
  }

  private fun handleUtterance(pcm: ByteArray) {
    submitAssistantRequest(audioPcm = pcm, typedText = null)
  }

  private fun submitAssistantRequest(audioPcm: ByteArray?, typedText: String?) {
    val text = typedText?.trim().orEmpty()
    if (_uiState.value.phase != ConversationPhase.Listening) return
    if (requestJob?.isActive == true) return
    if (audioPcm?.isEmpty() == true || (audioPcm == null && text.isBlank())) return
    setInputSuppressed(true)
    val image =
      if (audioPcm != null && _uiState.value.cameraEnabled) {
        latestFrame?.copy(Bitmap.Config.ARGB_8888, false)
      } else {
        null
      }
    val turn =
      ConversationTurn(
        transcript = text.ifBlank { "正在识别..." },
        imageAttached = image != null,
      )
    _uiState.update {
      it.copy(
        phase = ConversationPhase.Thinking,
        statusText = "正在理解",
        currentTranscript = text.ifBlank { "正在识别..." },
        currentReply = "",
        typedMessage = "",
        turns = it.turns + turn,
      )
    }

    requestJob =
      viewModelScope.launch {
        val ttsChannel = Channel<String>(Channel.UNLIMITED)
        var finishedByTts = false
        val ttsJob =
          launch {
            try {
              tts.speak(
                textFlow = ttsChannel.consumeAsFlow(),
                onStarted = {
                  _uiState.update {
                    it.copy(phase = ConversationPhase.Speaking, statusText = "正在回答")
                  }
                },
                onFinished = {
                  finishedByTts = true
                  viewModelScope.launch { finishResponseAfterCooldown() }
                },
              )
            } catch (throwable: Throwable) {
              if (throwable is CancellationException) throw throwable
              Log.w(TAG, "TTS 播放失败", throwable)
              ttsChannel.close()
              _uiState.update {
                if (it.phase == ConversationPhase.Disconnected) it
                else it.copy(statusText = "语音播报不可用，已显示文字回复")
              }
            }
          }

        try {
          engine
            .respond(
              AssistantRequest(
                audioWav =
                  audioPcm?.let {
                    WavEncoder.encodeMono16Bit(it, VoiceActivityRecorder.SAMPLE_RATE)
                  },
                text = text.ifBlank { null },
                cameraFrame = image,
                deterministicContext = null,
                deterministicContextLookup = { transcript ->
                  tools.lookupRequestContext(transcript)
                },
              )
            )
            .collect { event ->
              when (event) {
                is AssistantEvent.Transcript -> {
                  _uiState.updateTurn(turn.id) {
                    it.copy(
                      currentTranscript = event.text,
                      turns =
                        it.turns.replaceTurn(turn.id) { t -> t.copy(transcript = event.text) },
                    )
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
                  setInputSuppressed(false)
                  _uiState.update {
                    it.copy(phase = ConversationPhase.Disconnected, statusText = event.message)
                  }
                }
              }
            }
        } catch (throwable: Throwable) {
          if (throwable is CancellationException) throw throwable
          Log.w(TAG, "推理请求失败", throwable)
          ttsChannel.close()
          setInputSuppressed(false)
          _uiState.update {
            it.copy(
              phase = ConversationPhase.Disconnected,
              statusText = throwable.message ?: "推理失败",
            )
          }
        } finally {
          ttsChannel.close()
          ttsJob.join()
          if (!finishedByTts && _uiState.value.phase != ConversationPhase.Disconnected) {
            finishResponseAfterCooldown()
          }
        }
      }
  }

  private suspend fun finishResponseAfterCooldown() {
    _uiState.update {
      it.copy(phase = ConversationPhase.Speaking, statusText = "回声冷却中")
    }
    delay(ECHO_COOLDOWN_MS)
    setInputSuppressed(false)
    _uiState.update {
      it.copy(
        phase = ConversationPhase.Listening,
        statusText = "正在听",
        currentTranscript = "",
        currentReply = "",
      )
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
    private const val TAG = "ParlorViewModel"
    private const val ECHO_COOLDOWN_MS = 1_200L
  }
}
