// Compare real Activity transitions with each navigation and session owner combination.
package demo.back

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import androidx.lifecycle.Lifecycle.State
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletTest {
  private val runner = InstrumentationRegistry.getInstrumentation()
  private val context = runner.targetContext
  private val device = UiDevice.getInstance(runner)
  private val app get() = context.applicationContext as WalletApp
  private val status = By.res(context.packageName, "status")
  private val timeout = 5_000L

  @After fun reset() {
    runner.runOnMainSync { app.session.lock() }
  }

  private fun launch(mode: Mode): ActivityScenario<WalletActivity> {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("backlab://open"))
      .addCategory(Intent.CATEGORY_BROWSABLE)
      .setPackage(context.packageName)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
      .putExtra("mode", mode.name)
    checkNotNull(intent.resolveActivity(context.packageManager)) { "Cannot resolve backlab://open" }
    return ActivityScenario.launch(intent)
  }

  private fun connect(scenario: ActivityScenario<WalletActivity>): WalletActivity {
    lateinit var original: WalletActivity
    scenario.onActivity { activity ->
      original = activity
      repeat(2) { activity.findViewById<View>(R.id.start).performClick() }
      assertEquals(2, activity.session.ids.size)
    }
    return original
  }

  // Tap the launcher itself. Sending MAIN from instrumentation changes the launch source.
  private fun openIcon() {
    device.pressHome()
    device.waitForIdle()
    assertTrue(device.wait(Until.gone(status), timeout))
    val icon = By.text(context.getString(R.string.app_name))
    if (!device.hasObject(icon)) {
      val x = device.displayWidth / 2
      device.swipe(x, device.displayHeight * 4 / 5, x, device.displayHeight / 5, 25)
    }
    checkNotNull(device.wait(Until.findObject(icon), timeout)) { "Place Back Lab on Home" }.click()
    assertTrue(device.wait(Until.hasObject(status), timeout))
    device.waitForIdle()
  }

  private fun back() {
    assertTrue(device.pressBack())
    assertTrue(device.wait(Until.gone(status), timeout))
    device.waitForIdle()
  }

  private fun checkBack(mode: Mode, custom: Boolean) {
    launch(mode).use { scenario ->
      val original = connect(scenario)
      val ids = original.session.ids
      val deadline = original.session.deadline
      val task = original.taskId
      val connected = device.findObject(status).text
      fun verify() = scenario.onActivity {
        assertSame(original, it)
        assertEquals(mode, it.mode)
        assertEquals(task, it.taskId)
        assertEquals(ids, it.session.ids)
        assertEquals(deadline, it.session.deadline)
      }
      openIcon()
      verify()
      back()
      if (custom || Build.VERSION.SDK_INT < 34) {
        assertEquals(State.CREATED, scenario.state)
        openIcon()
        verify()
      } else {
        assertEquals(State.DESTROYED, scenario.state)
        assertEquals(if (mode == Mode.OWNERSHIP) ids else emptySet(), original.session.ids)
        openIcon()
        val screen = device.findObject(status).text
        val locked = context.getString(R.string.status_locked, mode.name)
        assertEquals(if (mode == Mode.OWNERSHIP) connected else locked, screen)
      }
    }
  }

  @Test fun baselineBack() { checkBack(Mode.BASELINE, false) }
  @Test fun navigationBack() { checkBack(Mode.NAVIGATION, true) }
  @Test fun ownershipBack() { checkBack(Mode.OWNERSHIP, false) }
  @Test fun combinedBack() { checkBack(Mode.COMBINED, true) }

  @Test fun ownershipAcrossRecreation() {
    for (mode in Mode.entries) {
      launch(mode).use { scenario ->
        val original = connect(scenario)
        val ids = original.session.ids
        val deadline = original.session.deadline
        scenario.recreate()
        scenario.onActivity {
          assertEquals(mode, it.mode)
          assertEquals(if (mode.processOwner) ids else emptySet(), it.session.ids)
          assertEquals(if (mode.processOwner) deadline else 0L, it.session.deadline)
        }
      }
      reset()
    }
  }

  @Test fun explicitLockSurvivesRecreationAndRestoresPlatformBack() {
    launch(Mode.COMBINED).use { scenario ->
      connect(scenario)
      scenario.onActivity { it.findViewById<View>(R.id.lock).performClick() }
      scenario.recreate()
      scenario.onActivity { assertFalse(it.session.active) }
      back()
      assertEquals(if (Build.VERSION.SDK_INT >= 34) State.DESTROYED else State.CREATED, scenario.state)
    }
  }

  @Test fun launcherFirstControl() {
    launch(Mode.BASELINE).use { it.onActivity { activity -> activity.finishAndRemoveTask() } }
    openIcon()
    val start = By.res(context.packageName, "start")
    val locked = device.findObject(status).text
    device.findObject(start).click()
    device.waitForIdle()
    val before = device.findObject(status).text
    assertTrue(before != locked && before.startsWith(Mode.BASELINE.name))
    back()
    openIcon()
    assertEquals(before, device.findObject(status).text)
  }
}
