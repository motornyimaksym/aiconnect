package app.tensorpass.externalclient

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Stands in for Chrome: launches the PoC wallet the way AI Connect does, through an
 * ACTION_VIEW handover intent, plus a launcher-style relaunch button for the reopen step.
 *
 * All launches are explicit-component NEW_TASK launches, which is what a browser handover
 * and a launcher-icon tap both produce at the task level (task reuse by component match).
 */
class ExternalClientActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        root.addView(
            TextView(this).apply {
                text = "External client\nSimulates the browser handover of AI Connect"
                textSize = 18f
            },
        )

        val modes = listOf("broken_ownership", "navigation_fix", "ownership_fix", "combined")
        val modeSelector = Spinner(this).apply {
            adapter = ArrayAdapter(this@ExternalClientActivity, android.R.layout.simple_spinner_dropdown_item, modes)
        }
        root.addView(modeSelector)

        root.addView(
            Button(this).apply {
                text = "Open wallet via ACTION_VIEW handover"
                setOnClickListener {
                    startActivity(
                        handoverIntent("ext-${System.currentTimeMillis()}").putExtra("mode", modeSelector.selectedItem as String),
                    )
                }
            },
        )

        root.addView(
            Button(this).apply {
                text = "Open wallet via implicit ACTION_VIEW (resolver)"
                setOnClickListener {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("lifecyclepoc://open?session=ext-implicit&url=https://site.example"),
                    )
                    intent.putExtra("mode", modeSelector.selectedItem as String)
                    intent.flags = intent.flags or Intent.FLAG_ACTIVITY_NEW_TASK
                    startActivity(intent)
                }
            },
        )

        root.addView(
            Button(this).apply {
                text = "Relaunch wallet via launcher-style MAIN intent"
                setOnClickListener {
                    val intent = Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(WALLET_COMPONENT)
                    intent.flags = intent.flags or Intent.FLAG_ACTIVITY_NEW_TASK
                    startActivity(intent)
                }
            },
        )

        setContentView(root)
    }

    private fun handoverIntent(sessionId: String): Intent {
        val uri = Uri.parse("lifecyclepoc://open?session=$sessionId&url=https://site.example")
        return Intent(Intent.ACTION_VIEW, uri).setComponent(WALLET_COMPONENT).apply {
            flags = flags or Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    private companion object {
        val WALLET_COMPONENT = ComponentName(
            "app.tensorpass.lifecyclepoc",
            "app.tensorpass.lifecyclepoc.MainActivity",
        )
    }
}
