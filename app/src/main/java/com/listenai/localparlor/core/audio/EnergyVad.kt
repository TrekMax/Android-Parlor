package com.listenai.localparlor.core.audio

import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

data class VadConfig(
  val sampleRate: Int = 16_000,
  val positiveSpeechThreshold: Float = 0.50f,
  val negativeSpeechThreshold: Float = 0.35f,
  val minSpeechMs: Long = 180,
  val redemptionMs: Long = 700,
  val preSpeechPadMs: Long = 300,
  val maxSpeechMs: Long = 20_000,
)

fun VadConfig.sanitized(): VadConfig {
  val positiveThreshold = positiveSpeechThreshold.coerceIn(0.01f, 0.99f)
  val negativeThreshold = negativeSpeechThreshold.coerceIn(0.01f, positiveThreshold * 0.95f)
  return copy(
    sampleRate = sampleRate.coerceIn(8_000, 48_000),
    positiveSpeechThreshold = positiveThreshold,
    negativeSpeechThreshold = negativeThreshold,
    minSpeechMs = minSpeechMs.coerceIn(40L, 2_000L),
    redemptionMs = redemptionMs.coerceIn(100L, 4_000L),
    preSpeechPadMs = preSpeechPadMs.coerceIn(0L, 1_000L),
    maxSpeechMs = maxSpeechMs.coerceIn(1_000L, 60_000L),
  )
}

interface VoiceActivityDetector : AutoCloseable {
  val config: VadConfig

  val state: VadState

  fun reset()

  fun acceptFrame(frame: ByteArray, nowMs: Long, inputSuppressed: Boolean = false): VadEvent

  override fun close() = Unit
}

enum class VadState {
  Idle,
  PossibleSpeech,
  Speech,
}

data class VadDebugSnapshot(
  val amplitude: Float,
  val positiveSpeechThreshold: Float,
  val negativeSpeechThreshold: Float,
  val previousState: VadState,
  val state: VadState,
  val event: String,
  val inputSuppressed: Boolean,
)

sealed interface VadEvent {
  data object None : VadEvent

  data class Amplitude(val normalizedRms: Float) : VadEvent

  data object SpeechStarted : VadEvent

  data class SpeechEnded(val pcm: ByteArray) : VadEvent
}

class EnergyVad(override val config: VadConfig = VadConfig()) : VoiceActivityDetector {
  private val frameMs = 20L
  private val preSpeechFrames = ceil(config.preSpeechPadMs / frameMs.toDouble()).toInt()
  private val preSpeechBuffer = ArrayDeque<ByteArray>()
  private val speechBuffer = ByteArrayOutputStream()
  private var possibleSpeechStartMs = 0L
  private var speechStartMs = 0L
  private var lastSpeechMs = 0L

  override var state: VadState = VadState.Idle
    private set

  override fun reset() {
    state = VadState.Idle
    possibleSpeechStartMs = 0L
    speechStartMs = 0L
    lastSpeechMs = 0L
    preSpeechBuffer.clear()
    speechBuffer.reset()
  }

  override fun acceptFrame(
    frame: ByteArray,
    nowMs: Long,
    inputSuppressed: Boolean,
  ): VadEvent {
    val amplitude = normalizedRms(frame)
    if (inputSuppressed) {
      rememberPreSpeech(frame)
      return VadEvent.Amplitude(amplitude)
    }

    when (state) {
      VadState.Idle -> {
        rememberPreSpeech(frame)
        if (amplitude >= config.positiveSpeechThreshold) {
          state = VadState.PossibleSpeech
          possibleSpeechStartMs = nowMs
          lastSpeechMs = nowMs
        }
      }

      VadState.PossibleSpeech -> {
        rememberPreSpeech(frame)
        if (amplitude >= config.positiveSpeechThreshold) {
          lastSpeechMs = nowMs
          if (nowMs - possibleSpeechStartMs >= config.minSpeechMs) {
            state = VadState.Speech
            speechStartMs = possibleSpeechStartMs
            speechBuffer.reset()
            preSpeechBuffer.forEach { speechBuffer.write(it) }
            speechBuffer.write(frame)
            return VadEvent.SpeechStarted
          }
        } else if (amplitude < config.negativeSpeechThreshold) {
          state = VadState.Idle
        }
      }

      VadState.Speech -> {
        speechBuffer.write(frame)
        if (amplitude >= config.negativeSpeechThreshold) {
          lastSpeechMs = nowMs
        }
        val silenceExpired = nowMs - lastSpeechMs >= config.redemptionMs
        val tooLong = nowMs - speechStartMs >= config.maxSpeechMs
        if (silenceExpired || tooLong) {
          val pcm = speechBuffer.toByteArray()
          reset()
          return VadEvent.SpeechEnded(pcm)
        }
      }
    }

    return VadEvent.Amplitude(amplitude)
  }

  private fun rememberPreSpeech(frame: ByteArray) {
    preSpeechBuffer += frame.copyOf()
    while (preSpeechBuffer.size > preSpeechFrames) {
      preSpeechBuffer.removeFirst()
    }
  }

  companion object {
    fun normalizedRms(frame: ByteArray): Float {
      if (frame.size < 2) return 0f

      var index = 0
      var sumSquares = 0.0
      var samples = 0
      while (index + 1 < frame.size) {
        val sample =
          ((frame[index + 1].toInt() shl 8) or (frame[index].toInt() and 0xff)).toShort()
        val normalized = abs(sample.toInt()) / 32768.0
        sumSquares += normalized * normalized
        samples += 1
        index += 2
      }

      if (samples == 0) return 0f
      return sqrt(sumSquares / samples).toFloat().coerceIn(0f, 1f)
    }
  }
}
