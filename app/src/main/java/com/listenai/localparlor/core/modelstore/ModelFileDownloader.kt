package com.listenai.localparlor.core.modelstore

import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

class ModelFileDownloader(private val modelsDir: File) {
  fun download(url: String): Flow<ModelDownloadState> =
    flow {
        val fileName =
          ModelCatalog.targetFileNameFromUrl(url)
            ?: throw IllegalArgumentException("下载源必须指向 .litertlm 文件")
        modelsDir.mkdirs()
        val target = File(modelsDir, fileName)
        if (target.exists() && target.length() > 0L) {
          emit(
            ModelDownloadState.Completed(
              LocalModel(name = target.name, path = target.absolutePath, sizeBytes = target.length())
            )
          )
          return@flow
        }

        val partial = File(modelsDir, "$fileName.part")
        var existingBytes = partial.length().takeIf { it > 0L } ?: 0L
        val connection = openConnection(url, existingBytes)
        try {
          val responseCode = connection.responseCode
          val shouldAppend = existingBytes > 0L && responseCode == HttpURLConnection.HTTP_PARTIAL
          if (existingBytes > 0L && responseCode == HttpURLConnection.HTTP_OK) {
            existingBytes = 0L
            partial.delete()
          } else if (responseCode !in 200..299) {
            throw IllegalStateException("模型下载失败：HTTP $responseCode")
          }

          val totalBytes = resolveTotalBytes(connection, existingBytes)
          emit(ModelDownloadState.Running(url, fileName, existingBytes, totalBytes))

          var downloaded = existingBytes
          var lastEmitted = existingBytes
          connection.inputStream.use { input ->
            FileOutputStream(partial, shouldAppend).buffered().use { output ->
              val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
              while (true) {
                currentCoroutineContext().ensureActive()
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
        } finally {
          connection.disconnect()
        }
      }
      .flowOn(Dispatchers.IO)

  private fun openConnection(url: String, existingBytes: Long): HttpURLConnection {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 30_000
    if (existingBytes > 0L) connection.setRequestProperty("Range", "bytes=$existingBytes-")
    return connection
  }

  private fun resolveTotalBytes(connection: HttpURLConnection, existingBytes: Long): Long? {
    parseContentRangeTotal(connection.getHeaderField("Content-Range"))?.let { return it }
    val contentLength = connection.contentLengthLong.takeIf { it > 0L } ?: return null
    return if (connection.responseCode == HttpURLConnection.HTTP_PARTIAL) existingBytes + contentLength
    else contentLength
  }

  private fun parseContentRangeTotal(value: String?): Long? =
    value?.substringAfter('/', missingDelimiterValue = "")?.toLongOrNull()?.takeIf { it > 0L }

  companion object {
    private const val PROGRESS_STEP_BYTES = 512L * 1024L
  }
}
