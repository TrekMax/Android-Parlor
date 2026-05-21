package com.listenai.localparlor.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyVadTest {
  @Test
  fun energyVad_canBeUsedThroughDetectorContract() {
    val detector: VoiceActivityDetector =
      EnergyVad(
        VadConfig(
          positiveSpeechThreshold = 0.30f,
          negativeSpeechThreshold = 0.18f,
          minSpeechMs = 120,
          redemptionMs = 160,
          preSpeechPadMs = 40,
        )
      )
    val events = mutableListOf<VadEvent>()

    repeat(2) { events += detector.acceptFrame(silenceFrame(), nowMs = it * 40L) }
    repeat(4) { events += detector.acceptFrame(speechFrame(), nowMs = 80L + it * 40L) }
    repeat(5) { events += detector.acceptFrame(silenceFrame(), nowMs = 240L + it * 40L) }

    assertTrue(events.any { it is VadEvent.SpeechStarted })
    assertTrue(events.any { it is VadEvent.SpeechEnded })
  }

  @Test
  fun acceptFrame_detectsSpeechStartAndEndAfterRedemption() {
    val vad =
      EnergyVad(
        config =
          VadConfig(
            sampleRate = 16_000,
            positiveSpeechThreshold = 0.30f,
            negativeSpeechThreshold = 0.18f,
            minSpeechMs = 120,
            redemptionMs = 160,
            preSpeechPadMs = 40,
            maxSpeechMs = 5_000,
          )
      )
    val events = mutableListOf<VadEvent>()

    repeat(2) { events += vad.acceptFrame(silenceFrame(), nowMs = it * 40L) }
    repeat(4) { events += vad.acceptFrame(speechFrame(), nowMs = 80L + it * 40L) }
    repeat(5) { events += vad.acceptFrame(silenceFrame(), nowMs = 240L + it * 40L) }

    assertTrue(events.any { it is VadEvent.SpeechStarted })
    val completed = events.filterIsInstance<VadEvent.SpeechEnded>().single()
    assertTrue(completed.pcm.size >= speechFrame().size * 4)
    assertEquals(VadState.Idle, vad.state)
  }

  @Test
  fun mutedFrames_doNotTriggerSpeech() {
    val vad = EnergyVad(VadConfig())

    repeat(10) { vad.acceptFrame(speechFrame(), nowMs = it * 20L, inputSuppressed = true) }

    assertEquals(VadState.Idle, vad.state)
  }

  @Test
  fun sanitizedConfig_keepsThresholdsAndDurationsInSupportedRange() {
    val config =
      VadConfig(
          sampleRate = 1_000,
          positiveSpeechThreshold = 0.40f,
          negativeSpeechThreshold = 0.38f,
          minSpeechMs = 10,
          redemptionMs = 50,
          preSpeechPadMs = -20,
          maxSpeechMs = 800,
        )
        .sanitized()

    assertEquals(8_000, config.sampleRate)
    assertEquals(0.40f, config.positiveSpeechThreshold, 0.0001f)
    assertEquals(0.38f, config.negativeSpeechThreshold, 0.0001f)
    assertEquals(40L, config.minSpeechMs)
    assertEquals(100L, config.redemptionMs)
    assertEquals(0L, config.preSpeechPadMs)
    assertEquals(1_000L, config.maxSpeechMs)
  }

  @Test
  fun defaultConfig_detectsModerateMicSpeech() {
    val vad =
      EnergyVad(VadConfig(positiveSpeechThreshold = 0.04f, negativeSpeechThreshold = 0.02f))
    val events = mutableListOf<VadEvent>()

    repeat(4) { events += vad.acceptFrame(silenceFrame(), nowMs = it * 20L) }
    repeat(12) { events += vad.acceptFrame(moderateSpeechFrame(), nowMs = 80L + it * 20L) }
    repeat(40) { events += vad.acceptFrame(silenceFrame(), nowMs = 320L + it * 20L) }

    assertTrue(events.any { it is VadEvent.SpeechStarted })
    assertTrue(events.any { it is VadEvent.SpeechEnded })
  }

  private fun silenceFrame(): ByteArray = shortFrame(ShortArray(320) { 0 })

  private fun speechFrame(): ByteArray = shortFrame(ShortArray(320) { 18_000 })

  private fun moderateSpeechFrame(): ByteArray = shortFrame(ShortArray(320) { 2_400 })

  private fun shortFrame(samples: ShortArray): ByteArray {
    val bytes = ByteArray(samples.size * 2)
    samples.forEachIndexed { index, value ->
      bytes[index * 2] = (value.toInt() and 0xff).toByte()
      bytes[index * 2 + 1] = (value.toInt() shr 8 and 0xff).toByte()
    }
    return bytes
  }
}
