// The root version catalog, so buildSrc's own dependencies (the Gradle plugins) use its versions.
dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}
