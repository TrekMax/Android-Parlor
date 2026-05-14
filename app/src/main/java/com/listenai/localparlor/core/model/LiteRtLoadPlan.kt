package com.listenai.localparlor.core.model

enum class LiteRtBackendMode {
  Gpu,
  Cpu,
}

data class LiteRtBackendAttempt(
  val languageBackend: LiteRtBackendMode,
  val visionBackend: LiteRtBackendMode,
  val audioBackend: LiteRtBackendMode = LiteRtBackendMode.Cpu,
)

enum class ModelLoadMode(val label: String) {
  Gpu("GPU"),
  Cpu("CPU"),
  Auto("自动切换"),
}

object LiteRtLoadPlan {
  const val DEFAULT_MAX_NUM_TOKENS = 4_000

  fun backendAttempts(loadMode: ModelLoadMode): List<LiteRtBackendAttempt> =
    when (loadMode) {
      ModelLoadMode.Gpu ->
        listOf(
          LiteRtBackendAttempt(
            languageBackend = LiteRtBackendMode.Gpu,
            visionBackend = LiteRtBackendMode.Gpu,
          )
        )

      ModelLoadMode.Cpu ->
        listOf(
          LiteRtBackendAttempt(
            languageBackend = LiteRtBackendMode.Cpu,
            visionBackend = LiteRtBackendMode.Cpu,
          )
        )

      ModelLoadMode.Auto ->
        listOf(
          LiteRtBackendAttempt(
            languageBackend = LiteRtBackendMode.Gpu,
            visionBackend = LiteRtBackendMode.Gpu,
          ),
          LiteRtBackendAttempt(
            languageBackend = LiteRtBackendMode.Cpu,
            visionBackend = LiteRtBackendMode.Cpu,
          ),
        )
    }
}
