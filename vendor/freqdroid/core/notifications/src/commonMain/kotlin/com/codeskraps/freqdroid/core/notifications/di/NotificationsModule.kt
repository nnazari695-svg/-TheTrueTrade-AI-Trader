package com.codeskraps.freqdroid.core.notifications.di

import com.codeskraps.freqdroid.core.notifications.NtfyOrchestrator
import com.codeskraps.freqdroid.core.notifications.settings.NtfyTesterImpl
import com.codeskraps.freqdroid.core.notifications.settings.defaultNtfyDeliveryMode
import com.codeskraps.freqdroid.core.notifications.settings.shareGroupAllBots
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import com.codeskraps.freqdroid.domain.ntfy.NtfyTester
import com.codeskraps.freqdroid.domain.settings.SettingsRepository
import com.codeskraps.freqdroid.domain.settings.SettingsRepositoryImpl
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import org.koin.core.qualifier.named
import org.koin.dsl.module

val ntfyHttpClient = named("ntfy")

val notificationsModule = module {
    // Here because the platform default delivery mode and the iPhone extension's mirror of
    // "one group for all bots" live in this module; every platform loads it.
    single<SettingsRepository> { SettingsRepositoryImpl(get(), defaultNtfyDeliveryMode(), ::shareGroupAllBots) }
    single<NtfySettings> { get<SettingsRepository>() }
    single<NtfyTester> { NtfyTesterImpl(get(ntfyHttpClient)) }

    // Dedicated HttpClient for ntfy streaming.
    // HttpTimeout must be installed for the per-request INFINITE_TIMEOUT_MS override in
    // NtfyStream to take effect; without it the plugin block is silently ignored and the
    // default OkHttp socket timeout (10 s) kills long-lived SSE connections.
    single(ntfyHttpClient) {
        HttpClient {
            install(HttpTimeout)
        }
    }

    // NtfySubscriber is registered in each platform's platformModule() using ntfyHttpClient
    // NtfyOrchestrator starts immediately and lives for the app lifetime
    single(createdAtStart = true) { NtfyOrchestrator(get(), get(), get(), get()) }
}
