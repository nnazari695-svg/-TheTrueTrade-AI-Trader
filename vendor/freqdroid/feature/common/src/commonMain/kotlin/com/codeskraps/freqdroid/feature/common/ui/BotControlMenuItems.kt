package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.feature.common.navigation.ChromeMenuItem

/**
 * The bot controls of a Bot screen's ⋮ menu: start, stop and pause trading (each disabled when
 * the bot is already in that state; all enabled while the state is unknown), the config, reload
 * and Force Exit All. [onAction] asks for confirmation ([BotControlActionHandler]).
 *
 * FreqTrade's states are `running`, `paused`, `stopped` and `reload_config`. Pause works from
 * running and from stopped (the bot starts without new entries); Start resumes a paused bot.
 */
fun botControlMenuItems(
    botId: Long,
    botName: String,
    botState: String,
    onAction: (BotControlAction) -> Unit,
    onShowConfig: (() -> Unit)? = null
): List<ChromeMenuItem> {
    // "running" = trading; "paused" = no new entries; "stopped" = not trading; "" = unknown (enable all)
    val isRunning = botState == "running"
    val isPaused = botState == "paused"
    val isStopped = botState == "stopped"
    return listOfNotNull(
        ChromeMenuItem(
            label = "Start Trading",
            enabled = !isRunning,
            onClick = { onAction(BotControlAction.StartTrading(botId, botName)) }
        ),
        ChromeMenuItem(
            label = "Stop Trading",
            enabled = !isStopped,
            onClick = { onAction(BotControlAction.StopTrading(botId, botName)) }
        ),
        ChromeMenuItem(
            label = "Pause",
            enabled = !isPaused,
            onClick = { onAction(BotControlAction.Pause(botId, botName, fromStopped = isStopped)) }
        ),
        onShowConfig?.let { ChromeMenuItem(label = "Show Config", onClick = it) },
        ChromeMenuItem(
            label = "Reload Config",
            onClick = { onAction(BotControlAction.ReloadConfig(botId, botName)) }
        ),
        ChromeMenuItem(
            label = "Force Exit All",
            destructive = true,
            onClick = { onAction(BotControlAction.ForceExitAll(botId, botName)) }
        )
    )
}
