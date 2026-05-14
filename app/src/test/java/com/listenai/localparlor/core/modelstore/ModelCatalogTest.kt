package com.listenai.localparlor.core.modelstore

import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelCatalogTest {
  @Test
  fun listModels_returnsLitertlmFilesSortedByName() {
    val root = createTempDirectory().toFile()
    File(root, "zeta.litertlm").writeText("z")
    File(root, "alpha.litertlm").writeText("a")
    File(root, "ignored.part").writeText("p")

    val models = ModelCatalog(listOf(root)).listModels()

    assertEquals(listOf("alpha.litertlm", "zeta.litertlm"), models.map { it.name })
  }

  @Test
  fun listModels_deduplicatesSameAbsolutePath() {
    val root = createTempDirectory().toFile()
    File(root, "model.litertlm").writeText("m")

    val models = ModelCatalog(listOf(root, root)).listModels()

    assertEquals(1, models.size)
  }

  @Test
  fun targetFileNameFromUrl_usesLastPathSegmentWithoutQuery() {
    assertEquals(
      "gemma.litertlm",
      ModelCatalog.targetFileNameFromUrl("https://example.com/models/gemma.litertlm?download=1"),
    )
  }

  @Test
  fun targetFileNameFromUrl_rejectsNonModelUrl() {
    assertNull(ModelCatalog.targetFileNameFromUrl("https://example.com/download"))
  }
}
