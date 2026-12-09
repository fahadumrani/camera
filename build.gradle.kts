plugins {
    id("com.android.application") version "9.0.1" apply false
    // AGP 9 has built-in Kotlin support: the org.jetbrains.kotlin.android
    // plugin must NOT be declared or applied (AGP 9 fails the build if it is).
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
}
