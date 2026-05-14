package com.listenai.localparlor.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LiteRtLoadPlanTest {
  @Test
  fun backendAttempts_usesGpuForMainAndVisionBackendsInGpuMode() {
    assertEquals(
      listOf(
        LiteRtBackendAttempt(
          languageBackend = LiteRtBackendMode.Gpu,
          visionBackend = LiteRtBackendMode.Gpu,
          audioBackend = LiteRtBackendMode.Cpu,
        )
      ),
      LiteRtLoadPlan.backendAttempts(ModelLoadMode.Gpu),
    )
  }

  @Test
  fun backendAttempts_usesCpuForMainAndVisionBackendsInCpuMode() {
    assertEquals(
      listOf(
        LiteRtBackendAttempt(
          languageBackend = LiteRtBackendMode.Cpu,
          visionBackend = LiteRtBackendMode.Cpu,
          audioBackend = LiteRtBackendMode.Cpu,
        )
      ),
      LiteRtLoadPlan.backendAttempts(ModelLoadMode.Cpu),
    )
  }

  @Test
  fun backendAttempts_fallsBackFromGpuToCpuForAutoMode() {
    assertEquals(
      listOf(
        LiteRtBackendAttempt(
          languageBackend = LiteRtBackendMode.Gpu,
          visionBackend = LiteRtBackendMode.Gpu,
          audioBackend = LiteRtBackendMode.Cpu,
        ),
        LiteRtBackendAttempt(
          languageBackend = LiteRtBackendMode.Cpu,
          visionBackend = LiteRtBackendMode.Cpu,
          audioBackend = LiteRtBackendMode.Cpu,
        ),
      ),
      LiteRtLoadPlan.backendAttempts(ModelLoadMode.Auto),
    )
  }

  @Test
  fun defaultMaxNumTokens_matchesGemma4Default() {
    assertEquals(
      4_000,
      LiteRtLoadPlan.DEFAULT_MAX_NUM_TOKENS,
    )
  }
}
