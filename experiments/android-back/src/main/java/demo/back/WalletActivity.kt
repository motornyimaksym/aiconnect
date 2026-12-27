// Compare an Activity-owned synthetic session with a process-owned session.
package demo.back

import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback

class WalletActivity : ComponentActivity() {
    private class Session {
        var deadline = 0L
        val active get() = SystemClock.elapsedRealtime() < deadline
    }

    private companion object {
        // Memory only. A new process starts locked.
        val processSession = Session()
    }

    private val baseline by lazy { intent.getBooleanExtra("baseline", false) }
    private val session by lazy { if (baseline) Session() else processSession }
    private lateinit var status: TextView
    private val refresh = Runnable { render() }

    private val rootBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            // Recheck expiry because the process may have been suspended.
            if (!session.active || !isTaskRoot || isInMultiWindowMode) {
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                return
            }
            if (!moveTaskToBack(false)) finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, rootBack)
        status = TextView(this).apply { textSize = 20f }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(status)
            addView(Button(context).apply {
                text = "Start synthetic session"
                setOnClickListener {
                    if (!session.active) session.deadline = SystemClock.elapsedRealtime() + 1_800_000L
                    render()
                }
            })
            addView(Button(context).apply {
                text = "Lock"
                setOnClickListener {
                    session.deadline = 0
                    render()
                }
            })
        })
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onPause() {
        status.removeCallbacks(refresh)
        super.onPause()
    }

    private fun render() {
        status.removeCallbacks(refresh)
        val remaining = session.deadline - SystemClock.elapsedRealtime()
        val mode = if (baseline) "Activity" else "Process"
        status.text = if (remaining > 0) "$mode · connected until ${session.deadline}" else "$mode · locked"
        rootBack.isEnabled = !baseline && remaining > 0
        if (remaining > 0) status.postDelayed(refresh, remaining)
    }
}
