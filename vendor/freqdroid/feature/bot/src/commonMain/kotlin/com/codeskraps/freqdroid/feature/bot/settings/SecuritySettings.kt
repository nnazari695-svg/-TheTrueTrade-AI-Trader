package com.codeskraps.freqdroid.feature.bot.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.lock.AppLock
import com.codeskraps.freqdroid.feature.common.lock.ChoosePinDialog
import com.codeskraps.freqdroid.feature.common.lock.ConfirmPinDialog
import com.codeskraps.freqdroid.feature.common.lock.LockAfter
import kotlinx.coroutines.launch
import org.koin.compose.getKoin

/** Which PIN dialog Settings → Security has open. */
private enum class PinStep { CHOOSE, CONFIRM_OFF, CONFIRM_CHANGE, CHOOSE_NEW }

/**
 * Settings → Security: App lock with FreqDroid's PIN, the Face ID or fingerprint shortcut where
 * the device has one, and Lock after. Turning it off and changing the PIN ask for the PIN first.
 * Nothing without an [AppLock] bound.
 */
@Composable
internal fun SecuritySettings(header: @Composable () -> Unit) {
    val koin = getKoin()
    val lock = remember { koin.getOrNull<AppLock>() } ?: return
    val enabled by lock.enabled.collectAsState()
    val lockAfter by lock.lockAfter.collectAsState()
    val deviceUnlock by lock.deviceUnlock.collectAsState()
    var step by remember { mutableStateOf<PinStep?>(null) }
    val scope = rememberCoroutineScope()
    // Read on every composition: a fingerprint set up in the device's settings shows on return.
    val deviceName = lock.deviceAuthName()

    header()
    SwitchRow(
        title = "App lock",
        subtitle = if (lock.onPhone) {
            "Ask for a PIN to open FreqDroid."
        } else {
            // The web and desktop: what it does, and doesn't.
            "Ask for a PIN to open FreqDroid. It hides the app from people at this computer; " +
                "it doesn't encrypt what's saved here."
        },
        checked = enabled,
        onChange = { on -> step = if (on) PinStep.CHOOSE else PinStep.CONFIRM_OFF },
    )
    if (enabled) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { step = PinStep.CONFIRM_CHANGE }
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text("Change PIN", style = MaterialTheme.typography.bodyMedium)
        }
        if (deviceName != null) {
            SwitchRow(
                title = "Unlock with $deviceName",
                subtitle = "The PIN still works, and opens FreqDroid if this doesn't.",
                checked = deviceUnlock,
                onChange = lock::setDeviceUnlock,
            )
        }
        Text(
            text = "Lock after",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp)
        )
        Text(
            text = "How long FreqDroid can be away before it asks again",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)
        ) {
            LockAfter.entries.forEachIndexed { index, after ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = LockAfter.entries.size),
                    selected = lockAfter == after,
                    onClick = { lock.setLockAfter(after) },
                    label = { Text(after.label, maxLines = 1) }
                )
            }
        }
    }

    when (step) {
        PinStep.CHOOSE, PinStep.CHOOSE_NEW -> ChoosePinDialog(
            title = if (step == PinStep.CHOOSE) "Choose a PIN" else "Choose a new PIN",
            onChosen = { pin -> scope.launch { lock.setPin(pin); step = null } },
            onDismiss = { step = null },
        )
        PinStep.CONFIRM_OFF -> ConfirmPinDialog(
            lock = lock,
            title = "Turn off App lock",
            onConfirmed = { lock.turnOff(); step = null },
            onDismiss = { step = null },
        )
        PinStep.CONFIRM_CHANGE -> ConfirmPinDialog(
            lock = lock,
            title = "Enter your current PIN",
            onConfirmed = { step = PinStep.CHOOSE_NEW },
            onDismiss = { step = null },
        )
        null -> Unit
    }
}

@Composable
internal fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
