package app.tensorpass.lifecyclepoc

/** Independent ownership and root Back axes for issue #1463. */
enum class PocMode {
    /** Activity-owned runtime and platform Back. */
    BROKEN_OWNERSHIP,

    /** Activity-owned runtime and custom root Back. */
    NAVIGATION_FIX,

    /** Application-owned runtime and platform Back. */
    OWNERSHIP_FIX,

    /** Application-owned runtime and custom root Back. */
    COMBINED;

    val ownsSessionsInActivity: Boolean
        get() = this == BROKEN_OWNERSHIP || this == NAVIGATION_FIX

    val movesTaskToBackOnRootBack: Boolean
        get() = this == NAVIGATION_FIX || this == COMBINED

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_AUTO_LOCK_SECONDS = "autoLockSeconds"
        const val META_DATA_MODE = "poc.mode"
        const val PREFS_NAME = "poc_prefs"
        const val KEY_MODE = "mode"

        fun fromName(name: String?): PocMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: BROKEN_OWNERSHIP
    }
}
