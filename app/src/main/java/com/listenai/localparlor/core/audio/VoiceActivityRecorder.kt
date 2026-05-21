package com.listenai.localparlor.core.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VoiceActivityRecorder(
  private val context: Context,
  private val scope: CoroutineScope,
  private val vad: VoiceActivityDetector = EnergyVad(),
  private val inputSuppressed: () -> Boolean,
  private val onAmplitude: (Float) -> Unit,
  private val onVadDebug: (VadDebugSnapshot) -> Unit = {},
  private val onSpeechStarted: () -> Unit,
  private val onUtterance: (ByteArray) -> Unit,
  private val onError: (String) -> Unit,
) {
  private var job: Job? = null
  private var audioRecord: AudioRecord? = null

  fun start() {
    if (job?.isActive == true) return
    if (
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
        PackageManager.PERMISSION_GRANTED
    ) {
      onError("缺少麦克风权限")
      return
    }

    job = scope.launch(Dispatchers.IO) { recordLoop() }
  }

  fun stop() {
    job?.cancel()
    job = null
    audioRecord?.runCatching {
      if (recordingState == AudioRecord.RECORDSTATE_RECORDING) stop()
      release()
    }
    audioRecord = null
    vad.reset()
    vad.close()
  }

  @SuppressLint("MissingPermission")
  private suspend fun recordLoop() {
    val minBufferSize =
      AudioRecord.getMinBufferSize(
        SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
    if (minBufferSize <= 0) {
      withContext(Dispatchers.Main) { onError("设备不支持当前录音参数") }
      return
    }

    val bufferSize = minBufferSize.coerceAtLeast(FRAME_BYTES * 2)
    val recorder =
      AudioRecord(
        MediaRecorder.AudioSource.VOICE_RECOGNITION,
        SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
        bufferSize,
      )
    audioRecord = recorder

    val buffer = ByteArray(FRAME_BYTES)
    try {
      recorder.startRecording()
      var nowMs = System.currentTimeMillis()
      var lastDebugLogMs = 0L
      while (scope.isActive && job?.isActive == true) {
        val bytesRead = recorder.read(buffer, 0, buffer.size)
        if (bytesRead <= 0) continue

        val frame = if (bytesRead == buffer.size) buffer.copyOf() else buffer.copyOf(bytesRead)
        val suppressed = inputSuppressed()
        val previousState = vad.state
        val event = vad.acceptFrame(frame, nowMs, suppressed)
        val amplitude =
          when (event) {
            is VadEvent.Amplitude -> event.normalizedRms
            else -> EnergyVad.normalizedRms(frame)
          }
        val debugSnapshot =
          VadDebugSnapshot(
            amplitude = amplitude,
            positiveSpeechThreshold = vad.config.positiveSpeechThreshold,
            negativeSpeechThreshold = vad.config.negativeSpeechThreshold,
            previousState = previousState,
            state = vad.state,
            event = event.label(),
            inputSuppressed = suppressed,
          )
        val stateChanged = previousState != vad.state
        val boundaryEvent = event is VadEvent.SpeechStarted || event is VadEvent.SpeechEnded
        val shouldSampleLog = nowMs - lastDebugLogMs >= DEBUG_LOG_INTERVAL_MS
        if (stateChanged || boundaryEvent || shouldSampleLog) {
          lastDebugLogMs = nowMs
          Log.d(
            TAG,
            "VAD ${previousState.name}->${vad.state.name}, event=${event.label()}, " +
              "amp=${"%.4f".format(amplitude)}, " +
              "threshold=${"%.4f".format(vad.config.positiveSpeechThreshold)}/" +
              "${"%.4f".format(vad.config.negativeSpeechThreshold)}, suppressed=$suppressed",
          )
        }
        withContext(Dispatchers.Main) {
          onAmplitude(amplitude)
          onVadDebug(debugSnapshot)
        }
        when (event) {
          VadEvent.SpeechStarted -> withContext(Dispatchers.Main) { onSpeechStarted() }
          is VadEvent.SpeechEnded -> withContext(Dispatchers.Main) { onUtterance(event.pcm) }
          else -> Unit
        }
        nowMs += FRAME_MS
      }
    } catch (throwable: Throwable) {
      withContext(Dispatchers.Main) { onError(throwable.message ?: "录音失败") }
    } finally {
      recorder.runCatching {
        if (recordingState == AudioRecord.RECORDSTATE_RECORDING) stop()
        release()
      }
      if (audioRecord == recorder) audioRecord = null
      vad.close()
    }
  }

  companion object {
    const val SAMPLE_RATE = 16_000
    private const val TAG = "VoiceActivityRecorder"
    private const val FRAME_MS = 20L
    private const val DEBUG_LOG_INTERVAL_MS = 500L
    private const val FRAME_BYTES = SAMPLE_RATE * 2 * FRAME_MS.toInt() / 1000
  }
}

private fun VadEvent.label(): String =
  when (this) {
    VadEvent.None -> "None"
    is VadEvent.Amplitude -> "Amplitude"
    VadEvent.SpeechStarted -> "SpeechStarted"
    is VadEvent.SpeechEnded -> "SpeechEnded"
  }
