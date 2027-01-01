plugins {
    `kotlin-dsl`
}

repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
}

// On this classpath, the convention plugins (src/main/kotlin/freqdroid.*.gradle.kts) apply these
// plugins by id. Modules then apply them by id too, without a version (the root build.gradle.kts
// no longer declares them).
dependencies {
    implementation(libs.gradlePlugin.android)
    implementation(libs.gradlePlugin.kotlin)
    implementation(libs.gradlePlugin.composeCompiler)
    implementation(libs.gradlePlugin.compose)
}
