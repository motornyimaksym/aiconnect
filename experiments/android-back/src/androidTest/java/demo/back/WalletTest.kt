// Check Back and ownership separately using real Activity transitions.
package demo.back

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.regex.Pattern

class WalletTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val context = instrumentation.targetContext

    private fun launch(baseline: Boolean = false): ActivityScenario<WalletActivity> {
        val handover = Intent(context, WalletActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("backlab://open"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("baseline", baseline)
        return ActivityScenario.launch(handover)
    }

    private fun label(pattern: String) = checkNotNull(
        device.wait(Until.findObject(By.text(Pattern.compile(pattern, Pattern.CASE_INSENSITIVE))), 5000)
    ) { "Missing UI label: $pattern" }

    private fun connect(): String {
        label("Lock").click()
        label(".*locked")
        label("Start synthetic session").click()
        return label(".*connected until .*").text
    }

    private fun reopen() {
        context.startActivity(context.packageManager.getLaunchIntentForPackage(context.packageName)!!)
        label("Start synthetic session")
    }

    @Test fun activityOwnerLosesSessionOnRecreation() {
        launch(baseline = true).use {
            connect()
            it.recreate()
            label("Activity · locked")
        }
    }

    @Test fun processOwnerPreservesDeadlineUntilExplicitLock() {
        launch().use {
            val before = connect()
            it.recreate()
            assertEquals(before, label("Process · connected until .*").text)
            label("Lock").click()
            it.recreate()
            label("Process · locked")
        }
    }

    private fun backAfterHandover(): String {
        val before = connect()
        assertTrue(device.pressHome())
        assertTrue(device.wait(Until.gone(By.pkg(context.packageName)), 5000))
        reopen()
        assertEquals(before, label(".*connected until .*").text)
        assertTrue(device.pressBack())
        assertTrue(device.wait(Until.gone(By.pkg(context.packageName)), 5000))
        device.waitForIdle()
        return before
    }

    // The older controls in the full study stopped the Activity instead.
    @SdkSuppress(minSdkVersion = 34)
    @Test fun platformBackFinishesExternalRootOnRecentAosp() {
        launch(baseline = true).use { scenario ->
            backAfterHandover()
            assertEquals(Lifecycle.State.DESTROYED, scenario.state)
        }
    }

    @Test fun backAfterHandoverKeepsTaskAndDeadline() {
        launch().use { scenario ->
            val before = backAfterHandover()
            assertEquals(Lifecycle.State.CREATED, scenario.state)
            reopen()
            assertEquals(before, label("Process · connected until .*").text)
            label("Lock").click()
        }
    }
}
