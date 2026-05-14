package com.listenai.localparlor.core.audio

object WavEncoder {
  fun encodeMono16Bit(pcm: ByteArray, sampleRate: Int): ByteArray {
    val header = ByteArray(44)
    val channels = 1
    val bitsPerSample = 16
    val byteRate = sampleRate * channels * bitsPerSample / 8
    val blockAlign = channels * bitsPerSample / 8
    val riffChunkSize = pcm.size + 36

    header.writeAscii(0, "RIFF")
    header.writeLittleEndianInt(4, riffChunkSize)
    header.writeAscii(8, "WAVE")
    header.writeAscii(12, "fmt ")
    header.writeLittleEndianInt(16, 16)
    header.writeLittleEndianShort(20, 1)
    header.writeLittleEndianShort(22, channels.toShort())
    header.writeLittleEndianInt(24, sampleRate)
    header.writeLittleEndianInt(28, byteRate)
    header.writeLittleEndianShort(32, blockAlign.toShort())
    header.writeLittleEndianShort(34, bitsPerSample.toShort())
    header.writeAscii(36, "data")
    header.writeLittleEndianInt(40, pcm.size)

    return header + pcm
  }

  private fun ByteArray.writeAscii(offset: Int, value: String) {
    value.forEachIndexed { index, char -> this[offset + index] = char.code.toByte() }
  }

  private fun ByteArray.writeLittleEndianInt(offset: Int, value: Int) {
    this[offset] = (value and 0xff).toByte()
    this[offset + 1] = (value shr 8 and 0xff).toByte()
    this[offset + 2] = (value shr 16 and 0xff).toByte()
    this[offset + 3] = (value shr 24 and 0xff).toByte()
  }

  private fun ByteArray.writeLittleEndianShort(offset: Int, value: Short) {
    val intValue = value.toInt()
    this[offset] = (intValue and 0xff).toByte()
    this[offset + 1] = (intValue shr 8 and 0xff).toByte()
  }
}
