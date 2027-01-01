package com.codeskraps.freqdroid.feature.common.alerts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.BotAlert
import com.codeskraps.freqdroid.feature.common.ui.botColor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** An alert on screen: its words, what it opens, and its bot's colour ("#RRGGBB", null for the theme's). */
data class AlertToast(val id: Long, val alert: BotAlert, val message: AlertMessage, val botColor: String? = null)

/** The web app's pop-ups, bottom right, as FreqUI's (docs/alerts.md). */
class AlertToasts {
    private val _shown = MutableStateFlow<List<AlertToast>>(emptyList())
    val shown: StateFlow<List<AlertToast>> = _shown.asStateFlow()
    private var next = 0L

    fun show(alert: BotAlert, message: AlertMessage, botColor: String? = null) {
        _shown.update { (it + AlertToast(next++, alert, message, botColor)).takeLast(MAX_SHOWN) }
    }

    fun dismiss(id: Long) = _shown.update { list -> list.filterNot { it.id == id } }

    companion object {
        const val MAX_SHOWN = 4
        const val SHOWN_MS = 8_000L
    }
}

/**
 * Where an opened alert leads: the trade, or the bot. Bridges a click outside the navigation
 * (a pop-up, a desktop notification or the tray) into it; handled by AppNavigation.
 */
class AlertLinks {
    /** A bot's screen, or one of its trades. */
    data class Target(val botId: Long, val tradeId: Int? = null)

    private val _pending = MutableStateFlow<Target?>(null)
    val pending: StateFlow<Target?> = _pending.asStateFlow()

    fun open(alert: BotAlert) = open(alert.botId, alert.tradeId)
    fun open(botId: Long, tradeId: Int? = null) { _pending.value = Target(botId, tradeId) }
    fun consume() { _pending.value = null }
}

/**
 * [toasts] stacked in the bottom right corner over [content]. Each goes after [AlertToasts.SHOWN_MS],
 * shown by a bar in its bot's colour that shrinks along its bottom edge, as FreqUI's; the mouse
 * over one holds it.
 */
@Composable
fun AlertToastHost(toasts: AlertToasts, onOpen: (BotAlert) -> Unit, content: @Composable () -> Unit) {
    val shown by toasts.shown.collectAsState()
    Box(Modifier.fillMaxSize()) {
        content()
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) {
            shown.forEach { toast ->
                key(toast.id) {
                    val left = remember { Animatable(1f) }
                    val hover = remember { MutableInteractionSource() }
                    val hovered by hover.collectIsHoveredAsState()
                    // Hovering cancels the countdown where it is; leaving runs out what's left.
                    LaunchedEffect(hovered) {
                        if (hovered) return@LaunchedEffect
                        left.animateTo(0f, tween((left.value * AlertToasts.SHOWN_MS).toInt(), easing = LinearEasing))
                        toasts.dismiss(toast.id)
                    }
                    val appear = remember { MutableTransitionState(false).apply { targetState = true } }
                    AnimatedVisibility(visibleState = appear, enter = slideInHorizontally { it } + fadeIn(), exit = fadeOut()) {
                        ToastCard(
                            toast.message,
                            barColor = botColor(toast.botColor),
                            left = { left.value },
                            hover = hover,
                            onClick = { onOpen(toast.alert); toasts.dismiss(toast.id) },
                            onClose = { toasts.dismiss(toast.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToastCard(
    message: AlertMessage,
    barColor: Color,
    left: () -> Float,
    hover: MutableInteractionSource,
    onClick: () -> Unit,
    onClose: () -> Unit,
) {
    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier
            .widthIn(min = 240.dp, max = 360.dp)
            .hoverable(hover)
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                // Inside the card, so its rounded corners clip the bar. Read while drawing only:
                // the bar redraws, the card doesn't recompose.
                .drawWithContent {
                    drawContent()
                    val height = BAR_HEIGHT.toPx()
                    drawRect(barColor, topLeft = Offset(0f, size.height - height), size = Size(size.width * left(), height))
                }
                .padding(start = 16.dp, top = 8.dp, bottom = 12.dp),
        ) {
            Column(Modifier.weight(1f, fill = false).padding(top = 4.dp)) {
                Text(message.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                if (message.body.isNotBlank()) {
                    Text(
                        message.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** The countdown bar's thickness. */
private val BAR_HEIGHT = 3.dp
