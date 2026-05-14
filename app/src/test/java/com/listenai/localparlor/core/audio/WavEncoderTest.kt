package com.listenai.localparlor.core.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class WavEncoderTest {
  @Test
  fun encodeMono16Bit_writesCanonicalHeader() {
    val pcm = byteArrayOf(1, 0, 2, 0)

    val wav = WavEncoder.encodeMono16Bit(pcm = pcm, sampleRate = 16_000)

    assertEquals(48, wav.size)
    assertEquals("RIFF", wav.copyOfRange(0, 4).decodeToString())
    assertEquals("WAVE", wav.copyOfRange(8, 12).decodeToString())
    assertEquals("fmt ", wav.copyOfRange(12, 16).decodeToString())
    assertEquals("data", wav.copyOfRange(36, 40).decodeToString())
    assertEquals(16_000, wav.readLittleEndianInt(offset = 24))
    assertEquals(32_000, wav.readLittleEndianInt(offset = 28))
    assertEquals(4, wav.readLittleEndianInt(offset = 40))
    assertArrayEquals(pcm, wav.copyOfRange(44, wav.size))
  }

  private fun ByteArray.readLittleEndianInt(offset: Int): Int {
    return (this[offset].toInt() and 0xff) or
      ((this[offset + 1].toInt() and 0xff) shl 8) or
      ((this[offset + 2].toInt() and 0xff) shl 16) or
      ((this[offset + 3].toInt() and 0xff) shl 24)
  }
}
