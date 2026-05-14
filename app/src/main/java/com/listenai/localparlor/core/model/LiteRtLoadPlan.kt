package com.listenai.localparlor.core.model

enum class VisionBackendMode {
  Gpu,
  Cpu,
}

object LiteRtLoadPlan {
  fun visionBackendAttempts(): List<VisionBackendMode> =
    listOf(VisionBackendMode.Gpu, VisionBackendMode.Cpu)
}
