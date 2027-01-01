package com.codeskraps.freqdroid

import org.gradle.api.Project
import org.gradle.api.provider.Provider
import java.util.Properties

/**
 * GlitchTip crash reports (docs/crash-reporting.md), read by :core:analytics (which generates the
 * DSN into `CrashSettings`) and :app (R8 mapping upload, the no-DSN warning).
 */
object CrashReportingIds {
    /**
     * GlitchTip org and project slugs the app's reports, R8 mappings and dSYMs go to: project
     * FreqDroidApp (id 11), apart from the push relay's `freqdroid-push-relay` (id 6).
     */
    const val org = "hyprr"
    const val project = "freqdroidapp"

    /**
     * The `GLITCHTIP_DSN` environment variable, else `glitchtipDSN` in the root
     * `secrets.properties` (git-ignored, see `secrets.properties.example`); empty, which turns
     * reporting off, when neither is set. Not a real secret (it ships in the app), but kept out of
     * git as in Public Pool.
     */
    fun dsn(project: Project): Provider<String> {
        val secrets = project.rootProject.layout.projectDirectory.file("secrets.properties")
        val providers = project.providers
        return providers.environmentVariable("GLITCHTIP_DSN")
            .orElse(
                providers.fileContents(secrets).asText.map { text ->
                    Properties().apply { load(text.reader()) }.getProperty("glitchtipDSN").orEmpty().trim()
                }
            )
            .orElse("")
    }
}
