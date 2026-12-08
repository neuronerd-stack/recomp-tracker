pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "RecompTracker"
include(":core")
// The Android module needs Google's Maven; set CORE_ONLY=1 to build/test just the plan engine.
if (System.getenv("CORE_ONLY") == null) include(":app")
