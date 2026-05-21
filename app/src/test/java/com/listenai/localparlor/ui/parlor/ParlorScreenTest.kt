package com.listenai.localparlor.ui.parlor

import org.junit.Assert.assertEquals
import org.junit.Test

class ParlorScreenTest {
  @Test
  fun conversationTurnsNewestFirst_returnsLatestTurnAtTop() {
    val first = ConversationTurn(id = "first", transcript = "first")
    val second = ConversationTurn(id = "second", transcript = "second")
    val third = ConversationTurn(id = "third", transcript = "third")

    val ordered = conversationTurnsNewestFirst(listOf(first, second, third))

    assertEquals(listOf("third", "second", "first"), ordered.map { it.id })
  }
}
