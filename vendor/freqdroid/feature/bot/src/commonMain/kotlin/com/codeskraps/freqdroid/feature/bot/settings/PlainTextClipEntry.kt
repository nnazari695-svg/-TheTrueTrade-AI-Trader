package com.codeskraps.freqdroid.feature.bot.settings

import androidx.compose.ui.platform.ClipEntry

/** A plain-text [ClipEntry] for `LocalClipboard`; Compose has no common constructor for one. */
expect fun plainTextClipEntry(text: String): ClipEntry
