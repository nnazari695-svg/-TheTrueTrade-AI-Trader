package com.codeskraps.freqdroid.core.analytics.usage

import com.codeskraps.freqdroid.domain.analytics.UsageStats
import com.codeskraps.umamilib.Umami
import com.codeskraps.umamilib.create
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

actual fun analyticsModule(debug: Boolean): Module = module {
    single<UsageStats> { UmamiUsageStats(Umami.create(androidContext(), umamiConfig(debug), umamiLogger)) }
}
