package com.codeskraps.freqdroid.feature.common.ui

sealed class BotControlAction {
    abstract val botId: Long
    abstract val botName: String

    data class StartTrading(override val botId: Long, override val botName: String) : BotControlAction()
    data class StopTrading(override val botId: Long, override val botName: String) : BotControlAction()
    /** [fromStopped]: the bot is stopped, so pausing starts it without new entries. */
    data class Pause(
        override val botId: Long,
        override val botName: String,
        val fromStopped: Boolean = false
    ) : BotControlAction()
    data class ReloadConfig(override val botId: Long, override val botName: String) : BotControlAction()
    data class ForceExitAll(override val botId: Long, override val botName: String) : BotControlAction()
}

fun botControlConfirmContent(action: BotControlAction): ConfirmContent = when (action) {
    is BotControlAction.StartTrading -> ConfirmContent(
        title = "Start Trading",
        message = "Start the bot trading on ${action.botName}?",
        confirmLabel = "Start"
    )
    is BotControlAction.StopTrading -> ConfirmContent(
        title = "Stop Trading",
        message = "Stop the bot from trading on ${action.botName}? Open trades will exit according to their exit rules.",
        confirmLabel = "Stop",
        destructive = true
    )
    is BotControlAction.Pause -> ConfirmContent(
        title = "Pause Trading",
        message = if (action.fromStopped) {
            "Start ${action.botName} without new entries? Open trades are handled; Start Trading allows entries again."
        } else {
            "Stop new entries on ${action.botName}? Open trades are still handled; Start Trading resumes entries."
        },
        confirmLabel = "Pause"
    )
    is BotControlAction.ReloadConfig -> ConfirmContent(
        title = "Reload Config",
        message = "Reload configuration on ${action.botName} without restarting.",
        confirmLabel = "Reload"
    )
    is BotControlAction.ForceExitAll -> ConfirmContent(
        title = "Force Exit All",
        message = "Force exit ALL open trades on ${action.botName} immediately using market orders. This cannot be undone.",
        confirmLabel = "Exit all",
        destructive = true
    )
}
