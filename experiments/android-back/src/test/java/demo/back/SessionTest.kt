// Assert policy independently of the Activity and the emulator clock.
package demo.back

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTest {
  @Test fun secondSiteCannotExtendTheOriginalThirtyMinutes() {
    var time = 100L
    val session = Session { time }
    session.start()
    val first = session.ids.single()
    time += 1_799_999
    session.start()
    assertEquals(2, session.ids.size)
    assertTrue(first in session.ids)
    assertEquals(1L, session.remaining)
    time++
    assertTrue(session.ids.isEmpty())
    assertEquals(0L, session.deadline)
    session.start()
    assertEquals(1, session.ids.size)
    session.lock()
    assertTrue(session.ids.isEmpty())
  }

  @Test fun backOnlyMovesAnActiveSingleWindowRoot() {
    fun unexpected(): Boolean = error("Back should have been delegated")
    assertEquals(BackAction.DELEGATE, backAction(false, true, false, ::unexpected))
    assertEquals(BackAction.DELEGATE, backAction(true, false, false, ::unexpected))
    assertEquals(BackAction.DELEGATE, backAction(true, true, true, ::unexpected))
    assertEquals(BackAction.FINISH, backAction(true, true, false) { false })
    assertEquals(BackAction.MOVED, backAction(true, true, false) { true })
  }
}
