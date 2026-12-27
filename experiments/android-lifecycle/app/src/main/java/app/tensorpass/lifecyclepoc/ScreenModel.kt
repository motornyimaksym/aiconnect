package app.tensorpass.lifecyclepoc

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Screen-scoped state only (which screen is shown). Deliberately tiny: it owns no session
 * state, which is the layering fix B asks for. Survives configuration changes like any
 * ViewModel; the wallet runtime survives everything else.
 */
class ScreenModel : ViewModel() {

    private val _showSettings = MutableStateFlow(false)
    val showSettings = _showSettings.asStateFlow()

    fun openSettings() {
        _showSettings.value = true
    }

    fun closeSettings() {
        _showSettings.value = false
    }

    fun canNavigateBack(): Boolean = _showSettings.value
}
