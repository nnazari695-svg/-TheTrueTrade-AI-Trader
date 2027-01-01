pluginManagement {
    includeBuild("vendor/freqdroid/buildSrc") {
        name = "freqdroid-build-logic"
    }
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://git.codeskraps.com/codeskraps/MavenRepo/raw/main") }
    }
}

rootProject.name = "TheTrueTrade"
include(":app")

// FreqDroid Android app shell, to be converted to an Android library for the single host APK.
include(":freqdroidApp")
project(":freqdroidApp").projectDir = file("vendor/freqdroid/app")

// FreqDroid feature and platform modules used by its Android client.
include(":domain")
project(":domain").projectDir = file("vendor/freqdroid/domain")
include(":feature")
project(":feature").projectDir = file("vendor/freqdroid/feature")
include(":feature:common")
project(":feature:common").projectDir = file("vendor/freqdroid/feature/common")
include(":feature:dashboard")
project(":feature:dashboard").projectDir = file("vendor/freqdroid/feature/dashboard")
include(":feature:bot")
project(":feature:bot").projectDir = file("vendor/freqdroid/feature/bot")
include(":feature:trade")
project(":feature:trade").projectDir = file("vendor/freqdroid/feature/trade")
include(":feature:backtest")
project(":feature:backtest").projectDir = file("vendor/freqdroid/feature/backtest")
include(":core")
project(":core").projectDir = file("vendor/freqdroid/core")
include(":core:local")
project(":core:local").projectDir = file("vendor/freqdroid/core/local")
include(":core:remote")
project(":core:remote").projectDir = file("vendor/freqdroid/core/remote")
include(":core:notifications")
project(":core:notifications").projectDir = file("vendor/freqdroid/core/notifications")
include(":core:analytics")
project(":core:analytics").projectDir = file("vendor/freqdroid/core/analytics")
