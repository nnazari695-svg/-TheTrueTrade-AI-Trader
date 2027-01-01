package com.codeskraps.freqdroid.widget

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

/** Preference keys used in the Glance state definition. */
object BotWidgetPrefs {
    const val SELECTION_SUMMARY = "summary"
    const val SELECTION_BOT = "bot"

    val KEY_SELECTION_KIND = stringPreferencesKey("selection_kind")
    val KEY_SELECTION_BOT_ID = longPreferencesKey("selection_bot_id")
    val KEY_CONFIGURED = booleanPreferencesKey("configured")
}
