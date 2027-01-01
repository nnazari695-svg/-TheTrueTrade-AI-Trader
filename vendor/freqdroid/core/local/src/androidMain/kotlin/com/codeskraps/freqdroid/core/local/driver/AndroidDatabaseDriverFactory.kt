package com.codeskraps.freqdroid.core.local.driver

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase

class AndroidDatabaseDriverFactory(private val context: Context) : DatabaseDriverFactory {
    override fun createDriver(): SqlDriver {
        return AndroidSqliteDriver(FreqDroidDatabase.Schema, context, "freqdroid.db")
    }
}
