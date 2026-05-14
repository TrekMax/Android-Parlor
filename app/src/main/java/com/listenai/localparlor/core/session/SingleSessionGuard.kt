package com.listenai.localparlor.core.session

import java.util.concurrent.atomic.AtomicReference

class SingleSessionGuard {
  private val owner = AtomicReference<String?>(null)

  fun acquire(ownerId: String): Boolean {
    return owner.compareAndSet(null, ownerId) || owner.get() == ownerId
  }

  fun release(ownerId: String) {
    owner.compareAndSet(ownerId, null)
  }
}

object AppSessionGuard {
  val instance = SingleSessionGuard()
}
