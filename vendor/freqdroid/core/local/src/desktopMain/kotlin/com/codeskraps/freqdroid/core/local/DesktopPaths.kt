package com.codeskraps.freqdroid.core.local

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

/**
 * Where the desktop app keeps its files, the folder each OS expects:
 * - macOS: `~/Library/Application Support/FreqDroid`
 * - Windows: `%APPDATA%\FreqDroid`
 * - Linux: `$XDG_DATA_HOME/freqdroid`, else `~/.local/share/freqdroid`
 *
 * The system property `freqdroid.dataDir` overrides it (tests, a second profile).
 */
object DesktopPaths {

    /** Created on first use, readable by the user only: it holds bot addresses and trades. */
    val appDataDir: File by lazy {
        resolve().apply {
            mkdirs()
            runCatching { Files.setPosixFilePermissions(toPath(), PosixFilePermissions.fromString("rwx------")) }
        }
    }

    private fun resolve(): File {
        System.getProperty("freqdroid.dataDir")?.takeIf { it.isNotBlank() }?.let { return File(it) }
        val home = System.getProperty("user.home")
        val os = System.getProperty("os.name").orEmpty().lowercase()
        return when {
            os.startsWith("mac") -> File(home, "Library/Application Support/FreqDroid")
            os.startsWith("windows") ->
                File(System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: "$home\\AppData\\Roaming", "FreqDroid")
            else -> File(System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "freqdroid")
        }
    }
}
