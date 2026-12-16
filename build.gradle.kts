// Plugins del proyecto. Las versiones van fijas a propósito:
// son una combinación probada (AGP 8.5.2 + Kotlin 2.0.20).
// No cambiar una sola sin cambiar las demás.
plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.20" apply false
    id("com.google.devtools.ksp") version "2.0.20-1.0.25" apply false
}
