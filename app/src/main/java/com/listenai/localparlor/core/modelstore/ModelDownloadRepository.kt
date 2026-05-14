package com.listenai.localparlor.core.modelstore

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

sealed interface ModelDownloadState {
  data object Idle : ModelDownloadState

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

class ModelDownloadRepository(private val modelsDir: File) {
  fun download(url: String): Flow<ModelDownloadState> =
    flow {
        var connection: HttpURLConnection? = null
        var partial: File? = null
        try {
          val fileName =
            ModelCatalog.targetFileNameFromUrl(url)
              ?: throw IllegalArgumentException("下载源必须指向 .litertlm 文件")
          modelsDir.mkdirs()
          val target = File(modelsDir, fileName)
          partial = File(modelsDir, "$fileName.part")
          connection = URL(url).openConnection() as HttpURLConnection
          connection.connectTimeout = 15_000
          connection.readTimeout = 30_000
          if (connection.responseCode !in 200..299) {
            throw IllegalStateException("模型下载失败：HTTP ${connection.responseCode}")
          }
          val totalBytes = connection.contentLengthLong.takeIf { it > 0L }
          emit(ModelDownloadState.Running(url, fileName, 0L, totalBytes))
          var downloaded = 0L
          var lastEmitted = 0L
          connection.inputStream.use { input ->
            partial.outputStream().use { output ->
              val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
              while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                downloaded += read
                if (downloaded - lastEmitted >= PROGRESS_STEP_BYTES) {
                  emit(ModelDownloadState.Running(url, fileName, downloaded, totalBytes))
                  lastEmitted = downloaded
                }
              }
            }
          }
          if (partial.length() == 0L) throw IllegalStateException("模型下载失败：文件为空")
          if (target.exists()) target.delete()
          if (!partial.renameTo(target)) throw IllegalStateException("模型下载失败：无法保存文件")
          emit(
            ModelDownloadState.Completed(
              LocalModel(name = target.name, path = target.absolutePath, sizeBytes = target.length())
            )
          )
        } catch (throwable: Throwable) {
          partial?.takeIf { it.exists() }?.delete()
          emit(ModelDownloadState.Failed(throwable.message ?: "模型下载失败"))
        } finally {
          connection?.disconnect()
        }
      }
      .flowOn(Dispatchers.IO)

  companion object {
    private const val PROGRESS_STEP_BYTES = 512L * 1024L
  }
}
