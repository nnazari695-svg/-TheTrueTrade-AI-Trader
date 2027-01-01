package com.codeskraps.freqdroid.feature.bot.settings

import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.theme.Primary600
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.ui.HslColorPicker
import org.koin.compose.koinInject

/** Settings → Primary Colour. */
@Composable
fun ColourSettingsContent() {
    val uiPrefs: UiPrefs = koinInject()
    val primaryColor by uiPrefs.primaryColor.collectAsState()

    ProvideChrome(ScreenChrome(title = "Primary Colour"))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .padding(bottom = LocalBottomBarPadding.current),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HslColorPicker(
            color = primaryColor ?: Primary600,
            onColorChanged = { uiPrefs.setPrimaryColor(it) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        TextButton(onClick = { uiPrefs.setPrimaryColor(null) }) {
            Text("Reset to default")
        }
    }
}
