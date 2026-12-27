// Versions pinned to the set that is proven to build on the investigation host:
// AGP 9.0.0 (built-in Kotlin support) + Kotlin 2.3.0 compose compiler + Gradle 9.3.0.
// With AGP 9.0 the standalone org.jetbrains.kotlin.android plugin must NOT be applied;
// Kotlin compilation is provided by AGP itself (see kotl.in/gradle/agp-built-in-kotlin).
plugins {
    id("com.android.application") version "9.0.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.0" apply false
}
