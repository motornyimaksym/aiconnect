package app.tensorpass.lifecyclepoc

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Bounded ring of diagnostic lines, observable through [version] so the UI and the
 * instrumentation tests can react to new events without polling.
 *
 * Pure JVM: uses [java.lang.System.currentTimeMillis] instead of android.os so unit tests
 * can exercise the real class. Every line is also mirrored to logcat under the app's tag
 * by the caller-provided sink.
 */
class DiagnosticLog(private val maxEntries: Int = 200) {

    private val lock = Any()
    private val entries = ArrayDeque<String>()

    private val _version = MutableStateFlow(0L)

    /** Increments on every logged line; collect it to re-read [snapshot]. */
    val version = _version.asStateFlow()

    fun log(category: String, message: String) {
        val line = "${java.lang.System.currentTimeMillis()} $category $message"
        synchronized(lock) {
            entries.addLast(line)
            while (entries.size > maxEntries) {
                entries.removeFirst()
            }
        }
        _version.value += 1
        android.util.Log.i(TAG, "[$category] $message")
    }

    /** All retained lines, oldest first. */
    fun snapshot(): List<String> = synchronized(lock) { entries.toList() }

    fun clear() {
        synchronized(lock) { entries.clear() }
        _version.value += 1
    }

    /** True when any retained line contains [needle]; used by tests and scripts. */
    fun contains(needle: String): Boolean = synchronized(lock) { entries.any { it.contains(needle) } }

    private companion object {
        const val TAG = "TP-LifecyclePOC"
    }
}
