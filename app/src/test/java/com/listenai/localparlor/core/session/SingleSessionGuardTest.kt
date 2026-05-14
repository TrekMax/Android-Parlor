package com.listenai.localparlor.core.session

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SingleSessionGuardTest {
  @Test
  fun acquire_rejectsSecondOwnerUntilReleased() {
    val guard = SingleSessionGuard()

    assertTrue(guard.acquire("first"))
    assertFalse(guard.acquire("second"))

    guard.release("first")

    assertTrue(guard.acquire("second"))
  }

  @Test
  fun release_ignoresNonOwner() {
    val guard = SingleSessionGuard()

    assertTrue(guard.acquire("first"))
    guard.release("second")

    assertFalse(guard.acquire("third"))
  }
}
