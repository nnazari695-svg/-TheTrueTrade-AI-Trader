package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.navigation.PlatformSheet

/**
 * The app's bottom sheet ([PlatformSheet]) for anything that used to be a dialog: a centred [title]
 * and [message], then [content] (fields, buttons), which the sheet scrolls. While [isLoading] it can't be swiped or tapped
 * away, so a running call always lands in it.
 */
@Composable
fun ActionSheet(
    title: String,
    onDismiss: () -> Unit,
    message: String? = null,
    isLoading: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    PlatformSheet(title = title, onDismiss = onDismiss, dismissible = !isLoading, centerTitle = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            if (message != null) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(20.dp))
            } else {
                Spacer(Modifier.height(12.dp))
            }
            content()
        }
    }
}

/**
 * Asks before an action: [confirmLabel] runs [onConfirm] and turns into a spinner while
 * [isLoading]; a failed call shows [error] under it and the sheet stays open for a retry.
 * [destructive] paints the button in the error colour.
 */
@Composable
fun ConfirmSheet(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isLoading: Boolean = false,
    error: String? = null,
    destructive: Boolean = false
) {
    ActionSheet(title = title, message = message, onDismiss = onDismiss, isLoading = isLoading) {
        SheetButton(
            text = confirmLabel,
            onClick = onConfirm,
            isLoading = isLoading,
            destructive = destructive
        )
        SheetError(error)
    }
}

/** Shows what came back from an action, with an OK that closes it. */
@Composable
fun MessageSheet(
    title: String,
    message: String,
    onDismiss: () -> Unit
) {
    ActionSheet(title = title, message = message, onDismiss = onDismiss) {
        SheetButton(text = "OK", onClick = onDismiss)
    }
}

/** A sheet's full-width main button; a spinner replaces [text] while [isLoading]. */
@Composable
fun SheetButton(
    text: String,
    onClick: () -> Unit,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    destructive: Boolean = false
) {
    val container = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val onContainer = if (destructive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
    Button(
        onClick = { if (!isLoading) onClick() },
        enabled = enabled && !isLoading,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = onContainer,
            disabledContainerColor = container.copy(alpha = 0.3f),
            disabledContentColor = onContainer.copy(alpha = 0.6f)
        )
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = onContainer,
                strokeWidth = 2.dp
            )
        } else {
            Text(text, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The error of the sheet's last call, under its button. */
@Composable
fun SheetError(error: String?) {
    if (error == null) return
    Spacer(Modifier.height(8.dp))
    Text(
        text = error,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}
