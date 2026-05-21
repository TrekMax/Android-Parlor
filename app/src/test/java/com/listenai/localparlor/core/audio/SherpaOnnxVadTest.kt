package com.listenai.localparlor.core.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class SherpaOnnxVadTest {
  @Test
  fun modelConfigFor_usesSileroAssetAndCurrentVadTiming() {
    val config =
      VadConfig(
        sampleRate = 16_000,
        positiveSpeechThreshold = 0.62f,
        minSpeechMs = 320,
        redemptionMs = 880,
        maxSpeechMs = 12_500,
      )

    val modelConfig = SherpaOnnxVad.modelConfigFor(config)

    assertEquals(16_000, modelConfig.sampleRate)
    assertEquals(1, modelConfig.numThreads)
    assertEquals("cpu", modelConfig.provider)
    assertEquals("silero_vad.onnx", modelConfig.sileroVadModelConfig.model)
    assertEquals(0.62f, modelConfig.sileroVadModelConfig.threshold, 0.0001f)
    assertEquals(0.32f, modelConfig.sileroVadModelConfig.minSpeechDuration, 0.0001f)
    assertEquals(0.88f, modelConfig.sileroVadModelConfig.minSilenceDuration, 0.0001f)
    assertEquals(12.5f, modelConfig.sileroVadModelConfig.maxSpeechDuration, 0.0001f)
    assertEquals(512, modelConfig.sileroVadModelConfig.windowSize)
  }
}
