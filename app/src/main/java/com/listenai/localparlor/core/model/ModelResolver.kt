package com.listenai.localparlor.core.model

import android.content.Context
import com.listenai.localparlor.BuildConfig
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LocalModelConfig(
  val configuredModelDir: String? = BuildConfig.LOCAL_MODEL_DIR,
)

class ModelResolver(
  private val context: Context,
  private val config: LocalModelConfig = LocalModelConfig(),
) {
  suspend fun resolve(selectedModelPath: String? = null): File =
    withContext(Dispatchers.IO) {
      selectedModelPath
        ?.takeIf { it.isNotBlank() }
        ?.let { path ->
          val model = File(path)
          if (model.isFile && model.hasLiteRtExtension()) return@withContext model
          throw FileNotFoundException("所选模型不存在或不是 .litertlm 文件")
        }

      config.configuredModelDir
        ?.takeIf { it.isNotBlank() }
        ?.let { File(it).findLiteRtModel() }
        ?.let { return@withContext it }

      val modelsRoot = context.getExternalFilesDir(null) ?: context.filesDir
      val modelsDir = File(modelsRoot, "models").apply { mkdirs() }
      modelsDir.findLiteRtModel()?.let { return@withContext it }

      throw FileNotFoundException("请先在设置页下载或选择 .litertlm 模型")
    }

  private fun File.findLiteRtModel(): File? {
    return when {
      isFile && hasLiteRtExtension() -> this
      isDirectory -> listFiles()?.sortedBy { it.name.lowercase() }?.firstOrNull { it.isFile && it.hasLiteRtExtension() }
      else -> null
    }
  }

  private fun File.hasLiteRtExtension(): Boolean = extension.equals("litertlm", ignoreCase = true)
}
