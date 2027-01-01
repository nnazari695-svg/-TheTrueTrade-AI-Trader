package com.codeskraps.freqdroid.feature.bot.settings

import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry

actual fun plainTextClipEntry(text: String): ClipEntry = ClipEntry(ClipData.newPlainText("FreqDroid", text))
