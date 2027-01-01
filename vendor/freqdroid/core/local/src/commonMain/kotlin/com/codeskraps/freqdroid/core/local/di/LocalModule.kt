package com.codeskraps.freqdroid.core.local.di

import app.cash.sqldelight.db.SqlDriver
import com.codeskraps.freqdroid.core.local.datasource.BotLocalDataSourceImpl
import com.codeskraps.freqdroid.core.local.datasource.BotStatsCacheLocalDataSourceImpl
import com.codeskraps.freqdroid.core.local.datasource.NotificationLocalDataSourceImpl
import com.codeskraps.freqdroid.core.local.datasource.PlotConfigLocalDataSourceImpl
import com.codeskraps.freqdroid.core.local.datasource.SettingsLocalDataSourceImpl
import com.codeskraps.freqdroid.core.local.datasource.TradeLocalDataSourceImpl
import com.codeskraps.freqdroid.core.local.driver.DatabaseDriverFactory
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.core.local.secure.BotCredentials
import com.codeskraps.freqdroid.core.local.secure.LegacyCredentialMigrator
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.NotificationLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.PlotConfigLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import org.koin.dsl.module

/** Needs a `DatabaseDriverFactory` and a `SecureStore` from the platform module. */
val localModule = module {
    single { get<DatabaseDriverFactory>().createDriver() }
    single {
        val driver = get<SqlDriver>()
        FreqDroidDatabase(driver).also { db ->
            // Before anything reads a bot: plaintext passwords from older versions
            // move into the SecureStore.
            LegacyCredentialMigrator(db, driver, get()).migrate()
        }
    }
    single { BotCredentials(get()) }
    single<TradeLocalDataSource> { TradeLocalDataSourceImpl(get()) }
    single<BotLocalDataSource> { BotLocalDataSourceImpl(get(), get()) }
    single<BotStatsCacheLocalDataSource> { BotStatsCacheLocalDataSourceImpl(get()) }
    single<SettingsLocalDataSource> { SettingsLocalDataSourceImpl(get(), get()) }
    single<PlotConfigLocalDataSource> { PlotConfigLocalDataSourceImpl(get()) }
    single<NotificationLocalDataSource> { NotificationLocalDataSourceImpl(get()) }
}
