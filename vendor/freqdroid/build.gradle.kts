plugins {
    // Loaded once here, not in each subproject's classloader. Kotlin, Android and Compose are on
    // buildSrc's classpath instead (the convention plugins), so modules apply those by id.
    alias(libs.plugins.kotlinxSerialization) apply false
    alias(libs.plugins.sqldelight) apply false
    alias(libs.plugins.googleServices) apply false
}