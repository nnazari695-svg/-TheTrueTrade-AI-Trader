package com.codeskraps.freqdroid.feature.common.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * App lock's PIN pad: a dot per digit typed, then the keys. [leftKey] fills the empty key left
 * of 0 (the Face ID shortcut). The keyboard is [pinKeys], on the whole screen around it.
 */
@Composable
internal fun PinPad(
    entered: String,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    enabled: Boolean = true,
    leftKey: (@Composable () -> Unit)? = null,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        PinDots(entered.length)
        Spacer(Modifier.size(32.dp))
        val rows = listOf("123", "456", "789")
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    row.forEach { digit -> DigitKey(digit, enabled) { onDigit(digit) } }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(KEY_SIZE), contentAlignment = Alignment.Center) { leftKey?.invoke() }
                DigitKey('0', enabled) { onDigit('0') }
                Box(Modifier.size(KEY_SIZE), contentAlignment = Alignment.Center) {
                    IconButton(onClick = onDelete, enabled = enabled && entered.isNotEmpty()) {
                        Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Delete")
                    }
                }
            }
        }
    }
}

/**
 * A computer's keyboard on a PIN screen: the digits (number row and keypad) and Backspace,
 * wherever the focus is on it, a button such as "Forgot PIN?" included. Takes the focus as it shows.
 */
@Composable
internal fun Modifier.pinKeys(enabled: Boolean, onDigit: (Char) -> Unit, onDelete: () -> Unit): Modifier {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    return this
        .focusRequester(focus)
        .focusable()
        .onKeyEvent { event ->
            if (!enabled || event.type != KeyEventType.KeyDown) return@onKeyEvent false
            val digit = DIGIT_KEYS[event.key]
            when {
                digit != null -> { onDigit(digit); true }
                event.key == Key.Backspace -> { onDelete(); true }
                else -> false
            }
        }
}

@Composable
private fun PinDots(count: Int) {
    val color = MaterialTheme.colorScheme.onSurface
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.semantics { contentDescription = "$count of ${AppLock.PIN_LENGTH} digits" }
    ) {
        repeat(AppLock.PIN_LENGTH) { i ->
            Box(
                Modifier
                    .size(14.dp)
                    .then(if (i < count) Modifier.background(color, CircleShape) else Modifier.border(1.5.dp, color, CircleShape))
            )
        }
    }
}

@Composable
private fun DigitKey(digit: Char, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(KEY_SIZE)) {
        Text(digit.toString(), fontSize = 28.sp)
    }
}

private val KEY_SIZE = 72.dp

// By key, not by character: the web's key events carry no character.
private val DIGIT_KEYS: Map<Key, Char> = mapOf(
    Key.Zero to '0', Key.One to '1', Key.Two to '2', Key.Three to '3', Key.Four to '4',
    Key.Five to '5', Key.Six to '6', Key.Seven to '7', Key.Eight to '8', Key.Nine to '9',
    Key.NumPad0 to '0', Key.NumPad1 to '1', Key.NumPad2 to '2', Key.NumPad3 to '3', Key.NumPad4 to '4',
    Key.NumPad5 to '5', Key.NumPad6 to '6', Key.NumPad7 to '7', Key.NumPad8 to '8', Key.NumPad9 to '9',
)

/** Adds [digit] to [current] up to a full PIN. */
internal fun String.plusDigit(digit: Char): String = if (length < AppLock.PIN_LENGTH) this + digit else this
