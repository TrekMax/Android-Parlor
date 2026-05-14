package com.listenai.localparlor.core.model

import android.content.Context
import com.listenai.localparlor.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LocalModelConfig(
  val configuredModelDir: String? = BuildConfig.LOCAL_MODEL_DIR,
  val defaultModelFileName: String = BuildConfig.DEFAULT_MODEL_FILE_NAME,
  val defaultModelUrl: String = BuildConfig.DEFAULT_MODEL_URL,
)

class ModelResolver(
  private val context: Context,
  private val config: LocalModelConfig = LocalModelConfig(),
) {
  suspend fun resolve(): File =
    withContext(Dispatchers.IO) {
      config.configuredModelDir
        ?.takeIf { it.isNotBlank() }
        ?.let { File(it).findLiteRtModel() }
        ?.let { return@withContext it }

      val modelsDir = File(context.getExternalFilesDir(null), "models").apply { mkdirs() }
      modelsDir.findLiteRtModel()?.let { return@withContext it }

      val target = File(modelsDir, config.defaultModelFileName)
      download(config.defaultModelUrl, target)
      target
    }

  private fun File.findLiteRtModel(): File? {
    return when {
      isFile && extension == "litertlm" -> this
      isDirectory -> listFiles()?.firstOrNull { it.isFile && it.extension == "litertlm" }
      else -> null
    }
  }

  private fun download(url: String, target: File) {
    val partial = File(target.parentFile, "${target.name}.part")
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 30_000
    try {
      if (connection.responseCode !in 200..299) {
        error("模型下载失败：HTTP ${connection.responseCode}")
      }
      connection.inputStream.use { input ->
        partial.outputStream().use { output -> input.copyTo(output) }
      }
      if (partial.length() == 0L) error("模型下载失败：文件为空")
      if (target.exists()) target.delete()
      partial.renameTo(target)
    } finally {
      connection.disconnect()
      if (partial.exists()) partial.delete()
    }
  }
}
