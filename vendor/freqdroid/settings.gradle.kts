rootProject.name = "FreqDroid"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

// Downloads the JDK a build asks for and doesn't find (Temurin 21 for the desktop packages).
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        maven { url = uri("https://git.codeskraps.com/codeskraps/MavenRepo/raw/main") }
    }
}

include(":app")
include(":shared")
include(":domain")
include(":feature:common")
include(":feature:dashboard")
include(":feature:bot")
include(":feature:trade")
include(":feature:backtest")
include(":core:local")
include(":core:remote")
include(":core:notifications")
include(":core:analytics")
include(":webApp")
include(":desktopApp")
