package com.listenai.localparlor.core.modelstore

import java.io.File
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class LocalModel(
  val name: String,
  val path: String,
  val sizeBytes: Long,
)

class ModelCatalog(private val modelDirs: List<File>) {
  fun listModels(): List<LocalModel> {
    return modelDirs
      .asSequence()
      .filter { it.exists() }
      .flatMap { dir ->
        when {
          dir.isFile && dir.hasModelExtension() -> sequenceOf(dir)
          dir.isDirectory -> dir.walkTopDown().maxDepth(1).filter { it.isFile && it.hasModelExtension() }
          else -> emptySequence()
        }
      }
      .map { file -> runCatching { file.canonicalFile }.getOrDefault(file.absoluteFile) }
      .distinctBy { it.absolutePath }
      .sortedBy { it.name.lowercase() }
      .map { LocalModel(name = it.name, path = it.absolutePath, sizeBytes = it.length()) }
      .toList()
  }

  private fun File.hasModelExtension(): Boolean = extension.equals(MODEL_EXTENSION, ignoreCase = true)

  companion object {
    private const val MODEL_EXTENSION = "litertlm"

    fun targetFileNameFromUrl(url: String): String? {
      val cleanPath = url.substringBefore('?').substringBefore('#').trimEnd('/')
      val name = cleanPath.substringAfterLast('/', missingDelimiterValue = "")
      val decoded = URLDecoder.decode(name, StandardCharsets.UTF_8.name())
      return decoded.takeIf { it.endsWith(".$MODEL_EXTENSION") }
    }
  }
}
