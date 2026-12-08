buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // Android Gradle Plugin comes from Google's Maven; skipped when only the plan engine is built (CORE_ONLY=1).
        if (System.getenv("CORE_ONLY") == null) classpath("com.android.tools.build:gradle:8.11.1")
    }
}

plugins {
    kotlin("jvm") version "2.0.21" apply false
    kotlin("android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}
