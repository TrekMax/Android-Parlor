package com.listenai.localparlor.core.modelstore

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.listenai.localparlor.R
import java.io.File

class ModelDownloadWorker(
  context: Context,
  params: WorkerParameters,
) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    val url =
      inputData.getString(KEY_URL)
        ?: return Result.failure(workDataOf(KEY_ERROR_MESSAGE to "缺少下载源"))
    val fileName =
      inputData.getString(KEY_FILE_NAME)
        ?: return Result.failure(workDataOf(KEY_ERROR_MESSAGE to "缺少模型文件名"))
    val modelsDir =
      inputData.getString(KEY_MODELS_DIR)?.let(::File)
        ?: return Result.failure(workDataOf(KEY_ERROR_MESSAGE to "缺少模型目录"))

    return runCatching {
        setProgress(progressData(url, fileName, 0L, UNKNOWN_TOTAL_BYTES))
        setForeground(createForegroundInfo(fileName, 0L, null))
        var completedModel: LocalModel? = null
        ModelFileDownloader(modelsDir).download(url).collect { state ->
          when (state) {
            ModelDownloadState.Idle,
            is ModelDownloadState.Queued -> Unit
            is ModelDownloadState.Running -> {
              setProgress(
                progressData(url, fileName, state.downloadedBytes, state.totalBytes ?: UNKNOWN_TOTAL_BYTES)
              )
              setForeground(createForegroundInfo(fileName, state.downloadedBytes, state.totalBytes))
            }
            is ModelDownloadState.Completed -> completedModel = state.model
            is ModelDownloadState.Failed -> error(state.message)
          }
        }
        val model = completedModel ?: error("模型下载未完成")
        Result.success(
          workDataOf(
            KEY_URL to url,
            KEY_FILE_NAME to model.name,
            KEY_MODEL_PATH to model.path,
            KEY_MODEL_SIZE_BYTES to model.sizeBytes,
          )
        )
      }
      .getOrElse { throwable ->
        Result.failure(
          workDataOf(
            KEY_URL to url,
            KEY_FILE_NAME to fileName,
            KEY_ERROR_MESSAGE to (throwable.message ?: "模型下载失败"),
          )
        )
      }
  }

  private fun progressData(
    url: String,
    fileName: String,
    downloadedBytes: Long,
    totalBytes: Long,
  ) =
    workDataOf(
      KEY_URL to url,
      KEY_FILE_NAME to fileName,
      KEY_DOWNLOADED_BYTES to downloadedBytes,
      KEY_TOTAL_BYTES to totalBytes,
    )

  private fun createForegroundInfo(
    fileName: String,
    downloadedBytes: Long,
    totalBytes: Long?,
  ): ForegroundInfo {
    ensureNotificationChannel()
    val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
    val progressText =
      totalBytes?.takeIf { it > 0L }?.let {
        "${formatBytes(downloadedBytes)} / ${formatBytes(it)}"
      } ?: formatBytes(downloadedBytes)
    val notification =
      NotificationCompat.Builder(applicationContext, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(applicationContext.getString(R.string.model_download_notification_title))
        .setContentText("$fileName · $progressText")
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setProgress(
          if (totalBytes != null && totalBytes > 0L) 100 else 0,
          totalBytes?.takeIf { it > 0L }?.let { ((downloadedBytes * 100) / it).toInt() } ?: 0,
          totalBytes == null || totalBytes <= 0L,
        )
        .addAction(
          android.R.drawable.ic_menu_close_clear_cancel,
          applicationContext.getString(R.string.cancel_model_download),
          cancelIntent,
        )
        .build()
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
      ForegroundInfo(NOTIFICATION_ID, notification)
    }
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager =
      applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (manager.getNotificationChannel(CHANNEL_ID) != null) return
    manager.createNotificationChannel(
      NotificationChannel(
        CHANNEL_ID,
        applicationContext.getString(R.string.model_download_notification_channel),
        NotificationManager.IMPORTANCE_LOW,
      )
    )
  }

  private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val units = listOf("KB", "MB", "GB")
    var value = bytes.toDouble() / 1024.0
    var index = 0
    while (value >= 1024.0 && index < units.lastIndex) {
      value /= 1024.0
      index += 1
    }
    return "%.1f %s".format(value, units[index])
  }

  companion object {
    const val KEY_URL = "url"
    const val KEY_FILE_NAME = "file_name"
    const val KEY_MODELS_DIR = "models_dir"
    const val KEY_DOWNLOADED_BYTES = "downloaded_bytes"
    const val KEY_TOTAL_BYTES = "total_bytes"
    const val KEY_MODEL_PATH = "model_path"
    const val KEY_MODEL_SIZE_BYTES = "model_size_bytes"
    const val KEY_ERROR_MESSAGE = "error_message"
    const val UNKNOWN_TOTAL_BYTES = -1L
    private const val CHANNEL_ID = "model_download"
    private const val NOTIFICATION_ID = 9201
  }
}
