// Keep the two experiment controls independent. No credentials or network traffic.
package demo.back

import android.app.Application
import android.os.SystemClock
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

enum class Mode(val processOwner: Boolean, val customBack: Boolean) {
  BASELINE(false, false), NAVIGATION(false, true), OWNERSHIP(true, false), COMBINED(true, true),
}

class WalletApp : Application() {
  val session = Session()
}

// Main-thread only. Every access checks elapsed time, even after a suspended process resumes.
class Session(private val now: () -> Long = SystemClock::elapsedRealtime) {
  private var expires = 0L
  private var sites = emptySet<String>()
  val remaining get() = (expires - now()).coerceAtLeast(0)
  val active get() = remaining > 0
  val deadline get() = if (active) expires else 0L
  val ids get() = if (active) sites else emptySet()

  fun start() {
    if (!active) {
      expires = now() + 30.minutes.inWholeMilliseconds
      sites = emptySet()
    }
    sites = sites + UUID.randomUUID().toString()
  }

  fun lock() {
    sites = emptySet()
    expires = 0
  }
}

enum class BackAction { MOVED, FINISH, DELEGATE }

fun backAction(active: Boolean, root: Boolean, multiWindow: Boolean, move: () -> Boolean) = when {
  !active || !root || multiWindow -> BackAction.DELEGATE
  move() -> BackAction.MOVED
  else -> BackAction.FINISH
}
