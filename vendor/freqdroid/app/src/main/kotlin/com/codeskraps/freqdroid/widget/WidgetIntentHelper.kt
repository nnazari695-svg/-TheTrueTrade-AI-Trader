package com.codeskraps.freqdroid.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import com.codeskraps.freqdroid.MainActivity

/** Builds the intents a tap on a home-screen widget starts. */
object WidgetIntentHelper {

    const val EXTRA_WIDGET_NAV = "widget_nav"
    const val EXTRA_WIDGET_BOT_ID = "widget_bot_id"

    const val NAV_SUMMARY = "summary"
    const val NAV_BOT = "bot"

    fun buildSummaryIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_WIDGET_NAV, NAV_SUMMARY)
        }

    fun buildBotIntent(context: Context, botId: Long): Intent =
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_WIDGET_NAV, NAV_BOT)
            putExtra(EXTRA_WIDGET_BOT_ID, botId)
        }

    /** Picks what [appWidgetId] shows, in a task of its own so it closes back to the home screen. */
    fun buildConfigureIntent(context: Context, appWidgetId: Int): Intent =
        Intent(context, BotWidgetConfigureActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
}
