package com.listenai.localparlor.core.modelstore

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import androidx.lifecycle.Observer
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

sealed interface ModelDownloadState {
  data object Idle : ModelDownloadState

  data class Queued(val url: String, val fileName: String) : ModelDownloadState

  data class Running(
    val url: String,
    val fileName: String,
    val downloadedBytes: Long,
    val totalBytes: Long?,
  ) : ModelDownloadState {
    val fraction: Float?
      get() = totalBytes?.takeIf { it > 0L }?.let { downloadedBytes.toFloat() / it.toFloat() }
  }

  data class Completed(val model: LocalModel) : ModelDownloadState

  data class Failed(val message: String) : ModelDownloadState
}

class ModelDownloadRepository(
  context: Context,
  private val modelsDir: File,
) {
  private val workManager = WorkManager.getInstance(context.applicationContext)

  fun enqueue(url: String): UUID {
    val fileName =
      ModelCatalog.targetFileNameFromUrl(url)
        ?: throw IllegalArgumentException("下载源必须指向 .litertlm 文件")
    modelsDir.mkdirs()
    val request =
      OneTimeWorkRequestBuilder<ModelDownloadWorker>()
        .setInputData(
          workDataOf(
            ModelDownloadWorker.KEY_URL to url,
            ModelDownloadWorker.KEY_FILE_NAME to fileName,
            ModelDownloadWorker.KEY_MODELS_DIR to modelsDir.absolutePath,
          )
        )
        .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
        .addTag(TAG_MODEL_DOWNLOAD)
        .build()
    workManager.enqueueUniqueWork(UNIQUE_MODEL_DOWNLOAD, ExistingWorkPolicy.REPLACE, request)
    return request.id
  }

  fun observe(workId: UUID): Flow<ModelDownloadState> =
    callbackFlow {
      val liveData = workManager.getWorkInfoByIdLiveData(workId)
      val observer = Observer<WorkInfo?> { workInfo ->
        trySend(workInfo?.toDownloadState() ?: ModelDownloadState.Idle)
      }
      liveData.observeForever(observer)
      awaitClose { liveData.removeObserver(observer) }
    }

  fun cancel(workId: UUID) {
    workManager.cancelWorkById(workId)
  }

  private fun WorkInfo.toDownloadState(): ModelDownloadState {
    val progress = progress
    val output = outputData
    return when (state) {
      WorkInfo.State.ENQUEUED,
      WorkInfo.State.BLOCKED ->
        ModelDownloadState.Queued(
          url =
            progress.getString(ModelDownloadWorker.KEY_URL)
              ?: output.getString(ModelDownloadWorker.KEY_URL).orEmpty(),
          fileName =
            progress.getString(ModelDownloadWorker.KEY_FILE_NAME)
              ?: output.getString(ModelDownloadWorker.KEY_FILE_NAME).orEmpty(),
        )
      WorkInfo.State.RUNNING ->
        ModelDownloadState.Running(
          url = progress.getString(ModelDownloadWorker.KEY_URL).orEmpty(),
          fileName = progress.getString(ModelDownloadWorker.KEY_FILE_NAME).orEmpty(),
          downloadedBytes = progress.getLong(ModelDownloadWorker.KEY_DOWNLOADED_BYTES, 0L),
          totalBytes =
            progress
              .getLong(ModelDownloadWorker.KEY_TOTAL_BYTES, ModelDownloadWorker.UNKNOWN_TOTAL_BYTES)
              .takeIf { it > 0L },
        )
      WorkInfo.State.SUCCEEDED ->
        ModelDownloadState.Completed(
          LocalModel(
            name = output.getString(ModelDownloadWorker.KEY_FILE_NAME).orEmpty(),
            path = output.getString(ModelDownloadWorker.KEY_MODEL_PATH).orEmpty(),
            sizeBytes = output.getLong(ModelDownloadWorker.KEY_MODEL_SIZE_BYTES, 0L),
          )
        )
      WorkInfo.State.FAILED ->
        ModelDownloadState.Failed(
          output.getString(ModelDownloadWorker.KEY_ERROR_MESSAGE) ?: "模型下载失败"
        )
      WorkInfo.State.CANCELLED -> ModelDownloadState.Failed("下载已取消")
    }
  }

  companion object {
    private const val UNIQUE_MODEL_DOWNLOAD = "local_parlor_model_download"
    private const val TAG_MODEL_DOWNLOAD = "model_download"
  }
}
