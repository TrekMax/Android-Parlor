package com.listenai.localparlor.core.model

enum class VisionBackendMode {
  Gpu,
  Cpu,
}

enum class ModelLoadMode(val label: String) {
  Gpu("GPU"),
  Cpu("CPU"),
  Auto("自动切换"),
}

object LiteRtLoadPlan {
  fun visionBackendAttempts(loadMode: ModelLoadMode): List<VisionBackendMode> =
    when (loadMode) {
      ModelLoadMode.Gpu -> listOf(VisionBackendMode.Gpu)
      ModelLoadMode.Cpu -> listOf(VisionBackendMode.Cpu)
      ModelLoadMode.Auto -> listOf(VisionBackendMode.Gpu, VisionBackendMode.Cpu)
    }
}
