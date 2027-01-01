package com.codeskraps.freqdroid.core.local.driver

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase

class IosDatabaseDriverFactory : DatabaseDriverFactory {
    override fun createDriver(): SqlDriver {
        return NativeSqliteDriver(FreqDroidDatabase.Schema, "freqdroid.db")
    }
}
