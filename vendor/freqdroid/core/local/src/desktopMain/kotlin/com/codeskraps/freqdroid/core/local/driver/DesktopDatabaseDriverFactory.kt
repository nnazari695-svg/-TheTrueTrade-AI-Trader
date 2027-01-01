package com.codeskraps.freqdroid.core.local.driver

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.codeskraps.freqdroid.core.local.DesktopPaths
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import java.io.File
import java.util.Properties

/**
 * `freqdroid.db` in [DesktopPaths.appDataDir], through SQLite's JDBC driver. Given the schema, the
 * driver creates the tables on first run and migrates by `PRAGMA user_version` after, as Android's
 * and iOS's drivers do.
 */
class DesktopDatabaseDriverFactory(
    private val file: File = File(DesktopPaths.appDataDir, "freqdroid.db"),
) : DatabaseDriverFactory {
    override fun createDriver(): SqlDriver =
        JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}", Properties(), FreqDroidDatabase.Schema)
}
