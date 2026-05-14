package com.listenai.localparlor.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LiteRtLoadPlanTest {
  @Test
  fun visionBackendAttempts_usesGpuOnlyForGpuMode() {
    assertEquals(
      listOf(VisionBackendMode.Gpu),
      LiteRtLoadPlan.visionBackendAttempts(ModelLoadMode.Gpu),
    )
  }

  @Test
  fun visionBackendAttempts_usesCpuOnlyForCpuMode() {
    assertEquals(
      listOf(VisionBackendMode.Cpu),
      LiteRtLoadPlan.visionBackendAttempts(ModelLoadMode.Cpu),
    )
  }

  @Test
  fun visionBackendAttempts_fallsBackFromGpuToCpuForAutoMode() {
    assertEquals(
      listOf(VisionBackendMode.Gpu, VisionBackendMode.Cpu),
      LiteRtLoadPlan.visionBackendAttempts(ModelLoadMode.Auto),
    )
  }
}
