package com.listenai.localparlor.core.modelstore

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelFileDownloaderTest {
  @Test
  fun download_resumesFromPartialFileWhenServerSupportsRange() = runTest {
    val root = createTempDirectory().toFile()
    File(root, "model.litertlm.part").writeText("abcd")
    val requestedRanges = mutableListOf<String?>()
    val server =
      testServer { exchange ->
        requestedRanges += exchange.requestHeaders.getFirst("Range")
        exchange.responseHeaders.add("Content-Range", "bytes 4-9/10")
        exchange.sendBytes(206, "efghij".toByteArray())
      }

    try {
      val states = ModelFileDownloader(root).download(server.url("/model.litertlm")).toList()

      assertEquals("bytes=4-", requestedRanges.single())
      assertEquals("abcdefghij", File(root, "model.litertlm").readText())
      assertTrue(File(root, "model.litertlm.part").exists().not())
      assertEquals(10L, (states.last() as ModelDownloadState.Completed).model.sizeBytes)
    } finally {
      server.stop()
    }
  }

  @Test
  fun download_restartsPartialFileWhenServerIgnoresRange() = runTest {
    val root = createTempDirectory().toFile()
    File(root, "model.litertlm.part").writeText("stale")
    val requestedRanges = mutableListOf<String?>()
    val server =
      testServer { exchange ->
        requestedRanges += exchange.requestHeaders.getFirst("Range")
        exchange.sendBytes(200, "fresh".toByteArray())
      }

    try {
      ModelFileDownloader(root).download(server.url("/model.litertlm")).toList()

      assertEquals("bytes=5-", requestedRanges.single())
      assertEquals("fresh", File(root, "model.litertlm").readText())
    } finally {
      server.stop()
    }
  }

  @Test
  fun download_keepsPartialFileWhenRequestFails() = runTest {
    val root = createTempDirectory().toFile()
    File(root, "model.litertlm.part").writeText("partial")
    val server = testServer { exchange -> exchange.sendBytes(500, "error".toByteArray()) }

    try {
      val result = runCatching { ModelFileDownloader(root).download(server.url("/model.litertlm")).toList() }

      assertTrue(result.isFailure)
      assertEquals("partial", File(root, "model.litertlm.part").readText())
    } finally {
      server.stop()
    }
  }

  private fun testServer(handler: (HttpExchange) -> Unit): TestServer {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { exchange -> handler(exchange) }
    server.start()
    return TestServer(server)
  }

  private class TestServer(private val server: HttpServer) {
    fun url(path: String): String = "http://127.0.0.1:${server.address.port}$path"

    fun stop() {
      server.stop(0)
    }
  }

  private fun HttpExchange.sendBytes(status: Int, bytes: ByteArray) {
    sendResponseHeaders(status, bytes.size.toLong())
    responseBody.use { it.write(bytes) }
  }
}
