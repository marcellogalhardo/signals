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

rootProject.name = "signals"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":signals-core")
include(":signals-compose")
include(":signals-coroutines")
include(":benchmarks")
