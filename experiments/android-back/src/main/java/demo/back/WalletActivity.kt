// Compare navigation and session ownership on one screen.
package demo.back

import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback

class WalletActivity : ComponentActivity() {
  lateinit var mode: Mode
    private set
  lateinit var session: Session
    private set
  private lateinit var status: TextView
  private val refresh = Runnable { render() }
  private val rootBack = object : OnBackPressedCallback(false) {
    override fun handleOnBackPressed() {
      when (backAction(session.active, isTaskRoot, isInMultiWindowMode) { moveTaskToBack(false) }) {
        BackAction.MOVED -> Unit
        BackAction.FINISH -> finish()
        BackAction.DELEGATE -> {
          // Delegate once without removing the lifecycle callback.
          isEnabled = false
          try {
            onBackPressedDispatcher.onBackPressed()
          } finally {
            render()
          }
        }
      }
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Store only the selected experiment mode across process restarts.
    val prefs = getSharedPreferences("experiment", MODE_PRIVATE)
    val selected = savedInstanceState?.getString("mode") ?: intent.getStringExtra("mode")
      ?: prefs.getString("mode", null)
    mode = Mode.entries.firstOrNull { it.name == selected } ?: Mode.BASELINE
    prefs.edit().putString("mode", mode.name).apply()
    session = if (mode.processOwner) { (application as WalletApp).session } else { Session() }
    onBackPressedDispatcher.addCallback(this, rootBack)
    buildScreen()
    addOnMultiWindowModeChangedListener { render() }
  }

  private fun buildScreen() {
    status = TextView(this).apply {
      id = R.id.status
      textSize = 20f
    }
    setContentView(LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      addView(status)
      addView(button(R.id.start, R.string.start_session, session::start))
      addView(button(R.id.lock, R.string.lock_session, session::lock))
    })
  }

  private fun button(viewId: Int, label: Int, action: () -> Unit) = Button(this).apply {
    id = viewId
    setText(label)
    setOnClickListener { action(); render() }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    outState.putString("mode", mode.name)
    super.onSaveInstanceState(outState)
  }

  override fun onResume() {
    super.onResume()
    render()
  }

  override fun onStop() {
    status.removeCallbacks(refresh)
    super.onStop()
  }

  override fun onDestroy() {
    if (!mode.processOwner) { session.lock() }
    super.onDestroy()
  }

  private fun render() {
    status.removeCallbacks(refresh)
    val active = session.active
    status.text = if (active) {
      getString(R.string.status_active, mode.name, session.ids.size, session.deadline)
    } else {
      getString(R.string.status_locked, mode.name)
    }
    rootBack.isEnabled = mode.customBack && active && isTaskRoot && !isInMultiWindowMode
    if (active && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
      status.postDelayed(refresh, session.remaining.coerceAtLeast(1))
    }
  }
}
