package com.listenai.localparlor.core.model

import android.graphics.Bitmap
import kotlinx.coroutines.flow.Flow

data class AssistantRequest(
  val audioWav: ByteArray? = null,
  val text: String? = null,
  val cameraFrame: Bitmap?,
  val deterministicContext: String?,
  val deterministicContextLookup: suspend (String) -> String? = { null },
)

sealed interface AssistantEvent {
  data class Transcript(val text: String) : AssistantEvent

  data class ReplyDelta(val text: String) : AssistantEvent

  data object Completed : AssistantEvent

  data class Failed(val message: String) : AssistantEvent
}

interface AssistantEngine {
  suspend fun warmUp(
    modelPath: String? = null,
    loadMode: ModelLoadMode = ModelLoadMode.Gpu,
  ): String?

  fun respond(request: AssistantRequest): Flow<AssistantEvent>

  fun close()
}
