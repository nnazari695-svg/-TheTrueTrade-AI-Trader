package com.codeskraps.freqdroid.feature.bot.settings

import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.ntfy.FcmRegistrationState
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.util.AppLinks
import com.codeskraps.freqdroid.feature.common.util.getPlatform
import kotlinx.coroutines.launch

private val POLL_INTERVALS = listOf(15, 30, 60, 120, 600)

private fun intervalLabel(minutes: Int): String = when {
    minutes < 60 -> "${minutes}m"
    minutes % 60 == 0 -> "${minutes / 60}h"
    else -> "${minutes / 60}h ${minutes % 60}m"
}

/** Settings → Notification Server: the ntfy URL and topic, or the push relay, with the delivery mode. Saving goes back. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NtfySettingsContent() {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<NtfySettingsViewModel>()
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    val isIos = remember { getPlatform().isIos }
    val requestNotificationPermission = rememberNotificationPermissionRequester()

    LaunchedEffect(state.isSaved) {
        if (state.isSaved) {
            navigator.pop()
            viewModel.savedHandled()
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.snackbarShown()
        }
    }

    ProvideChrome(ScreenChrome(title = "Notification Server"))

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.padding(bottom = LocalBottomBarPadding.current)) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp)
                .padding(bottom = LocalBottomBarPadding.current),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val isFcm = state.deliveryMode == NtfyDeliveryMode.FCM_RELAY

            // ---- Transport (ntfy vs push relay: FCM on Android, APNs on iPhone) ----
            Text(
                text = "Transport",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    selected = !isFcm,
                    onClick = {
                        if (isFcm) {
                            viewModel.onDeliveryModeChange(NtfyDeliveryMode.FOREGROUND_SERVICE)
                        }
                    },
                    label = { Text("ntfy") }
                )
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    selected = isFcm,
                    onClick = {
                        if (!isFcm) {
                            viewModel.onDeliveryModeChange(NtfyDeliveryMode.FCM_RELAY)
                        }
                    },
                    label = { Text(if (isIos) "Push" else "FCM") }
                )
            }
            // The selected transport's page on freqdroid.com: the FreqTrade config to paste.
            val uriHandler = LocalUriHandler.current
            TextButton(
                onClick = {
                    uriHandler.openUri(if (isFcm) AppLinks.NOTIFICATIONS_PUSH else AppLinks.NOTIFICATIONS_NTFY)
                },
                contentPadding = PaddingValues(0.dp)
            ) {
                Text(
                    when {
                        !isFcm -> "ntfy setup guide"
                        isIos -> "Push setup guide"
                        else -> "FCM setup guide"
                    }
                )
            }

            if (!isFcm) {
                // ---- ntfy section ----
                OutlinedTextField(
                    value = state.url,
                    onValueChange = viewModel::onUrlChange,
                    label = { Text("ntfy server URL") },
                    placeholder = { Text("https://ntfy.example.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = state.username,
                    onValueChange = viewModel::onUsernameChange,
                    label = { Text("Username (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = state.password,
                    onValueChange = viewModel::onPasswordChange,
                    label = { Text("Password (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // Live/Scheduled (Android only — iOS forces WorkManager)
                Text(
                    text = "Delivery",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!isIos) {
                    val ntfyModes = listOf(
                        NtfyDeliveryMode.FOREGROUND_SERVICE,
                        NtfyDeliveryMode.WORK_MANAGER
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ntfyModes.forEachIndexed { index, mode ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = ntfyModes.size
                                ),
                                selected = state.deliveryMode == mode,
                                onClick = { viewModel.onDeliveryModeChange(mode) },
                                label = {
                                    Text(
                                        when (mode) {
                                            NtfyDeliveryMode.FOREGROUND_SERVICE -> "Live"
                                            NtfyDeliveryMode.WORK_MANAGER -> "Scheduled"
                                            NtfyDeliveryMode.FCM_RELAY -> "FCM" // unreachable
                                        }
                                    )
                                }
                            )
                        }
                    }
                }

                if (!isIos && state.deliveryMode == NtfyDeliveryMode.FOREGROUND_SERVICE) {
                    Text(
                        text = "Keeps a persistent connection in a foreground service. Notifications arrive instantly but a status bar icon is always shown.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (isIos || state.deliveryMode == NtfyDeliveryMode.WORK_MANAGER) {
                    val description = if (isIos) {
                        "iOS wakes the app periodically to fetch new messages. The OS chooses when to honour the request — the actual interval may differ from what you select."
                    } else {
                        "Wakes up periodically to fetch new messages. Easier on battery — choose how often to check (up to 10 h, within ntfy's 12 h message cache)."
                    }
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Check interval",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        POLL_INTERVALS.forEach { minutes ->
                            SelectorChip(
                                text = intervalLabel(minutes),
                                selected = state.pollIntervalMinutes == minutes,
                                onClick = { viewModel.onPollIntervalChange(minutes) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        requestNotificationPermission()
                        viewModel.save()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save") }

                OutlinedButton(
                    onClick = viewModel::test,
                    enabled = !state.isTesting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Test")
                    }
                }
            } else {
                // ---- FCM section ----
                Text(
                    text = if (isIos) {
                        "Apple's push service delivers notifications via push.freqdroid.com, even when FreqDroid is closed — no polling. They're encrypted for this iPhone; only FreqDroid can read them. Tap Register & Save below; then paste the webhook URL into your FreqTrade config."
                    } else {
                        "Firebase Cloud Messaging delivers notifications via push.freqdroid.com — no foreground service or polling. Tap Register & Save below; then paste the webhook URL into your FreqTrade strategy webhook config."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val fcm = state.fcmState
                val statusText = when (fcm) {
                    FcmRegistrationState.Idle -> "Not registered"
                    FcmRegistrationState.Verifying -> "Checking…"
                    FcmRegistrationState.Registering -> "Registering…"
                    is FcmRegistrationState.Registered -> "Registered"
                    is FcmRegistrationState.Failed -> "Failed"
                }
                val statusColor = when (fcm) {
                    is FcmRegistrationState.Registered -> MaterialTheme.colorScheme.primary
                    is FcmRegistrationState.Failed -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Text(
                    text = "Status",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor
                )
                if (fcm is FcmRegistrationState.Failed) {
                    Text(
                        text = fcm.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                val webhookUrl = viewModel.fcmWebhookUrl()
                if (webhookUrl != null) {
                    Text(
                        text = "Webhook URL",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SelectionContainer {
                        Text(
                            text = webhookUrl,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    MaterialTheme.shapes.small
                                )
                                .padding(8.dp)
                        )
                    }
                    val clipboard = LocalClipboard.current
                    val clipboardScope = rememberCoroutineScope()
                    OutlinedButton(
                        onClick = { clipboardScope.launch { clipboard.setClipEntry(plainTextClipEntry(webhookUrl)) } },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Copy URL") }
                }

                Spacer(modifier = Modifier.height(4.dp))

                when (fcm) {
                    FcmRegistrationState.Verifying,
                    FcmRegistrationState.Registering -> {
                        Button(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    }
                    is FcmRegistrationState.Registered -> {
                        Button(
                            onClick = viewModel::unregisterFcm,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Unregister") }
                        Text(
                            text = "Unregister to invalidate the URL above. To get a new URL, register again afterwards.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        Button(
                            onClick = {
                                requestNotificationPermission()
                                viewModel.registerAndSave()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Register & Save") }
                    }
                }
            }
        }
    }
}
