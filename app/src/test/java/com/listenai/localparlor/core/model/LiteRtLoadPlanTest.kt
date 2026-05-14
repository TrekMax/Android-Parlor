package com.listenai.localparlor.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LiteRtLoadPlanTest {
  @Test
  fun visionBackendAttempts_fallsBackFromGpuToCpu() {
    assertEquals(
      listOf(VisionBackendMode.Gpu, VisionBackendMode.Cpu),
      LiteRtLoadPlan.visionBackendAttempts(),
    )
  }
}
