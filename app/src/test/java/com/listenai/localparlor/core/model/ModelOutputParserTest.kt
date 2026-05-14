package com.listenai.localparlor.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelOutputParserTest {
  @Test
  fun extractTaggedValue_readsTranscriptAndReply() {
    val output = """
      <transcript>现在几点</transcript>
      <reply>现在是下午两点半。</reply>
    """.trimIndent()

    assertEquals("现在几点", ModelOutputParser.extractTaggedValue(output, "transcript"))
    assertEquals("现在是下午两点半。", ModelOutputParser.extractTaggedValue(output, "reply"))
  }

  @Test
  fun stripThinkBlocks_removesReasoningText() {
    val output = "<think>internal</think>你好"

    assertEquals("你好", ModelOutputParser.cleanReply(output))
  }

  @Test
  fun cleanReply_ignoresPartialReplyTag() {
    assertEquals("", ModelOutputParser.cleanReply("<reply"))
  }

  @Test
  fun cleanReply_unwrapsStreamingReplyBeforeCloseTag() {
    assertEquals("你好", ModelOutputParser.cleanReply("<reply>你好"))
  }

  @Test
  fun cleanReply_removesTrailingPartialReplyTag() {
    assertEquals("你好", ModelOutputParser.cleanReply("你好 <reply"))
  }
}
