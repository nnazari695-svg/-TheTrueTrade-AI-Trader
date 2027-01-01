package com.codeskraps.freqdroid.feature.common.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidLogo
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.getKoin

/**
 * [content] behind App lock's screen while [AppLock] is locked (Android, the web, desktop).
 * iPhone puts [AppLockOverlay] above its native bars instead (`ContentView.swift`). Without an
 * [AppLock] bound this is just [content].
 */
@Composable
fun AppLockGate(content: @Composable () -> Unit) {
    val koin = getKoin()
    val lock = remember { koin.getOrNull<AppLock>() }
    if (lock == null) {
        content()
        return
    }
    val locked by lock.locked.collectAsState()
    val choosing by lock.choosingNewPin.collectAsState()
    Box(Modifier.fillMaxSize()) {
        // Out of reach of screen readers too while locked; kept composed so nothing is lost.
        Box(if (locked) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()) {
            content()
        }
        if (locked || choosing) AppLockOverlay(lock)
    }
}

/**
 * What covers the app: the lock screen, or "Choose a new PIN" after a forgotten one. With
 * [askOnResume] it asks for the Face ID or fingerprint shortcut as the app comes back.
 */
@Composable
fun AppLockOverlay(lock: AppLock, askOnResume: Boolean = true) {
    val choosing by lock.choosingNewPin.collectAsState()
    val scope = rememberCoroutineScope()
    // A Surface takes the touches, so nothing behind it can be tapped.
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (choosing) {
            ChoosePinContent(
                title = "Choose a new PIN",
                onChosen = { pin -> scope.launch { lock.setPin(pin) } },
                onCancel = lock::keepOldPin,
                cancelLabel = "Keep the old PIN",
            )
        } else {
            LockScreen(lock, askOnResume)
        }
    }
}

/**
 * The PIN pad, and the Face ID or fingerprint shortcut when it's on: asked at once when the
 * screen shows and again each time the app comes back with it showing; after a cancel only its
 * key asks, so a cancelled prompt doesn't come straight back.
 */
@Composable
private fun LockScreen(lock: AppLock, askOnResume: Boolean) {
    val scope = rememberCoroutineScope()
    val offersDevice = remember { lock.offersDeviceUnlock() }
    val deviceName = remember { lock.deviceAuthName() }
    var confirmReset by remember { mutableStateOf(false) }

    if (offersDevice && askOnResume) {
        val lifecycleOwner = LocalLifecycleOwner.current
        var asked by remember { mutableStateOf(false) }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    // Not the stop the prompt causes: Android's PIN screen is another app's.
                    Lifecycle.Event.ON_STOP -> if (!lock.authenticating.value) asked = false
                    Lifecycle.Event.ON_RESUME -> if (!asked) {
                        asked = true
                        scope.launch { lock.unlockWithDevice() }
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    PinScreen(
        title = "Enter your PIN",
        check = lock::unlockWithPin,
        initialWaitUntil = lock.waitUntil(),
        leftKey = if (offersDevice && deviceName != null) {
            { DeviceKey(deviceName) { scope.launch { lock.unlockWithDevice() } } }
        } else null,
        below = {
            TextButton(onClick = {
                if (lock.hasDeviceAuth()) scope.launch { lock.recoverWithDevice() } else confirmReset = true
            }) { Text("Forgot PIN?") }
        },
    )

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Forgot your PIN?") },
            text = {
                Text(
                    "There's no other way to check it here. FreqDroid can turn App lock off and remove " +
                        "the bots saved here; you'd add them again. Your bots themselves aren't touched."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    scope.launch { lock.resetAndUnlock() }
                }) { Text("Remove bots", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

/**
 * A screen or dialog that takes a PIN and [check]s it once six digits are in: "Wrong PIN" with
 * the tries left, or a countdown while the app makes you wait.
 */
@Composable
private fun PinScreen(
    title: String,
    check: suspend (String) -> PinCheck,
    initialWaitUntil: Long,
    leftKey: (@Composable () -> Unit)? = null,
    below: @Composable () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var entered by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var waitUntil by remember { mutableLongStateOf(initialWaitUntil) }
    var now by remember { mutableLongStateOf(currentTimeMillis()) }
    LaunchedEffect(waitUntil) {
        while (currentTimeMillis() < waitUntil) {
            now = currentTimeMillis()
            delay(250)
        }
        now = currentTimeMillis()
    }
    val waiting = waitUntil > now

    PinLayout(
        title = title,
        message = if (waiting) "Too many tries. Try again in ${formatWait(waitUntil - now)}." else message,
        entered = entered,
        enabled = !checking && !waiting,
        onDigit = { digit ->
            entered = entered.plusDigit(digit)
            if (entered.length == AppLock.PIN_LENGTH) {
                val pin = entered
                checking = true
                scope.launch {
                    when (val result = check(pin)) {
                        PinCheck.Correct -> message = null
                        is PinCheck.Wrong -> message = "Wrong PIN. " + when (result.triesBeforeWait) {
                            1 -> "1 more try before a wait."
                            else -> "${result.triesBeforeWait} more tries before a wait."
                        }
                        is PinCheck.Wait -> {
                            message = null
                            waitUntil = result.untilMs
                        }
                    }
                    entered = ""
                    checking = false
                }
            }
        },
        onDelete = { entered = entered.dropLast(1) },
        leftKey = leftKey,
        below = below,
    )
}

/**
 * Choosing a PIN: six digits, then the same again. [onChosen] gets it once both match; they
 * don't, it starts over.
 */
@Composable
internal fun ChoosePinContent(
    title: String,
    onChosen: (String) -> Unit,
    onCancel: () -> Unit,
    cancelLabel: String = "Cancel",
) {
    var first by remember { mutableStateOf<String?>(null) }
    var entered by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    PinLayout(
        title = if (first == null) title else "Enter it again",
        message = message ?: if (first == null) "${AppLock.PIN_LENGTH} digits, to open FreqDroid" else null,
        entered = entered,
        enabled = !done,
        onDigit = { digit ->
            entered = entered.plusDigit(digit)
            if (entered.length == AppLock.PIN_LENGTH) {
                val chosen = first
                when {
                    chosen == null -> {
                        first = entered
                        message = null
                    }
                    chosen == entered -> {
                        done = true
                        onChosen(entered)
                    }
                    else -> {
                        first = null
                        message = "The PINs didn't match. Choose one again."
                    }
                }
                entered = ""
            }
        },
        onDelete = { entered = entered.dropLast(1) },
        below = { TextButton(onClick = onCancel) { Text(cancelLabel) } },
    )
}

@Composable
private fun PinLayout(
    title: String,
    message: String?,
    entered: String,
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    leftKey: (@Composable () -> Unit)? = null,
    below: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .pinKeys(enabled, onDigit, onDelete)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        FreqDroidLogo(size = 56.dp)
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
            message?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (it.startsWith("Wrong") || it.startsWith("Too many") || it.startsWith("The PINs")) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        PinPad(entered = entered, onDigit = onDigit, onDelete = onDelete, enabled = enabled, leftKey = leftKey)
        Spacer(Modifier.height(16.dp))
        below()
    }
}

@Composable
private fun DeviceKey(name: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            if (name.contains("Face")) Icons.Default.Face else Icons.Default.Fingerprint,
            contentDescription = "Use $name"
        )
    }
}

/** Settings: choosing the PIN that turns App lock on, or a new one. */
@Composable
fun ChoosePinDialog(title: String, onChosen: (String) -> Unit, onDismiss: () -> Unit) {
    PinDialog(onDismiss) {
        ChoosePinContent(title = title, onChosen = onChosen, onCancel = onDismiss)
    }
}

/**
 * Settings: the current PIN, or the shortcut, before App lock is turned off or the PIN changed.
 * [onConfirmed] once it's given.
 */
@Composable
fun ConfirmPinDialog(lock: AppLock, title: String, onConfirmed: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val deviceName = remember { lock.deviceAuthName() }
    PinDialog(onDismiss) {
        PinScreen(
            title = title,
            check = { pin -> lock.confirm(pin).also { if (it == PinCheck.Correct) onConfirmed() } },
            initialWaitUntil = lock.waitUntil(),
            leftKey = deviceName?.let { name ->
                {
                    DeviceKey(name) {
                        scope.launch { if (lock.confirmWithDevice(title)) onConfirmed() }
                    }
                }
            },
            below = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PinDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.padding(16.dp).widthIn(max = 420.dp)
        ) {
            Box(Modifier.heightIn(max = 720.dp)) { content() }
        }
    }
}

/** "0:25", "12:00". */
internal fun formatWait(ms: Long): String {
    val seconds = ((ms + 999) / 1000).coerceAtLeast(0)
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
