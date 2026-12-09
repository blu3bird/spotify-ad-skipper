// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    id("com.android.application") version "8.8.0" apply false
    id("org.jetbrains.kotlin.android") version "2.1.0" apply false
    id("com.diffplug.spotless") version "8.12.0"
}

spotless {
    kotlin {
        target("app/src/**/*.kt")
        ktlint()
    }
}
