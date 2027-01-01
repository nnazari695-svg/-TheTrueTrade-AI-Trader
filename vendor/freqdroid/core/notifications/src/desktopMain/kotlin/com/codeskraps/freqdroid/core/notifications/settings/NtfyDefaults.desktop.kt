package com.codeskraps.freqdroid.core.notifications.settings

import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode

// The live ntfy stream while the app runs (in the tray when its window is closed). The desktop
// has no push service for the relay, and no battery to spare by polling.
actual fun defaultNtfyDeliveryMode() = NtfyDeliveryMode.FOREGROUND_SERVICE
