package com.listenai.localparlor.core.audio

import android.content.Context
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.ByteArrayOutputStream
import kotlin.math.ceil

class SherpaOnnxVad private constructor(
  private val nativeVad: Vad,
  override val config: VadConfig,
) : VoiceActivityDetector {
  private val frameMs = 20L
  private val preSpeechFrames = ceil(config.preSpeechPadMs / frameMs.toDouble()).toInt()
  private val preSpeechBuffer = ArrayDeque<ByteArray>()
  private val speechBuffer = ByteArrayOutputStream()
  private var speechStartMs = 0L
  private var closed = false

  override var state: VadState = VadState.Idle
    private set

  override fun reset() {
    state = VadState.Idle
    speechStartMs = 0L
    preSpeechBuffer.clear()
    speechBuffer.reset()
    if (closed) return
    nativeVad.reset()
    nativeVad.clear()
  }

  override fun acceptFrame(
    frame: ByteArray,
    nowMs: Long,
    inputSuppressed: Boolean,
  ): VadEvent {
    val amplitude = EnergyVad.normalizedRms(frame)
    if (closed) return VadEvent.Amplitude(amplitude)
    if (inputSuppressed) {
      rememberPreSpeech(frame)
      nativeVad.reset()
      nativeVad.clear()
      return VadEvent.Amplitude(amplitude)
    }

    nativeVad.acceptWaveform(frame.toFloatSamples())
    val speechDetected = nativeVad.isSpeechDetected()
    nativeVad.clear()

    if (speechDetected) {
      if (state != VadState.Speech) {
        state = VadState.Speech
        speechStartMs = nowMs
        speechBuffer.reset()
        preSpeechBuffer.forEach { speechBuffer.write(it) }
        speechBuffer.write(frame)
        return VadEvent.SpeechStarted
      }

      speechBuffer.write(frame)
      if (nowMs - speechStartMs >= config.maxSpeechMs) {
        val pcm = speechBuffer.toByteArray()
        reset()
        return VadEvent.SpeechEnded(pcm)
      }
      return VadEvent.Amplitude(amplitude)
    }

    rememberPreSpeech(frame)
    if (state == VadState.Speech) {
      speechBuffer.write(frame)
      val pcm = speechBuffer.toByteArray()
      reset()
      return VadEvent.SpeechEnded(pcm)
    }

    state = VadState.Idle
    return VadEvent.Amplitude(amplitude)
  }

  override fun close() {
    if (closed) return
    nativeVad.release()
    closed = true
  }

  private fun rememberPreSpeech(frame: ByteArray) {
    preSpeechBuffer += frame.copyOf()
    while (preSpeechBuffer.size > preSpeechFrames) {
      preSpeechBuffer.removeFirst()
    }
  }

  companion object {
    private const val SILERO_MODEL = "silero_vad.onnx"
    private const val SILERO_WINDOW_SIZE = 512

    fun create(context: Context, config: VadConfig = VadConfig()): SherpaOnnxVad {
      val sanitized = config.sanitized()
      return SherpaOnnxVad(
        nativeVad = Vad(assetManager = context.applicationContext.assets, config = modelConfigFor(sanitized)),
        config = sanitized,
      )
    }

    fun modelConfigFor(config: VadConfig): VadModelConfig {
      val sanitized = config.sanitized()
      return VadModelConfig(
        sileroVadModelConfig =
          SileroVadModelConfig(
            model = SILERO_MODEL,
            threshold = sanitized.positiveSpeechThreshold,
            minSilenceDuration = sanitized.redemptionMs.toSeconds(),
            minSpeechDuration = sanitized.minSpeechMs.toSeconds(),
            windowSize = SILERO_WINDOW_SIZE,
            maxSpeechDuration = sanitized.maxSpeechMs.toSeconds(),
          ),
        sampleRate = sanitized.sampleRate,
        numThreads = 1,
        provider = "cpu",
      )
    }
  }
}

private fun Long.toSeconds(): Float = (this / 1000f).coerceAtLeast(0.001f)

private fun ByteArray.toFloatSamples(): FloatArray {
  val samples = FloatArray(size / 2)
  var byteIndex = 0
  var sampleIndex = 0
  while (byteIndex + 1 < size) {
    val sample =
      ((this[byteIndex + 1].toInt() shl 8) or (this[byteIndex].toInt() and 0xff)).toShort()
    samples[sampleIndex] = sample.toInt() / 32768f
    byteIndex += 2
    sampleIndex += 1
  }
  return samples
}
