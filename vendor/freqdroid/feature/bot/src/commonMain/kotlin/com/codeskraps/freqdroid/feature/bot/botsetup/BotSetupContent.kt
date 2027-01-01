package com.codeskraps.freqdroid.feature.bot.botsetup


import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import com.codeskraps.freqdroid.feature.common.navigation.LocalRouteCanPop
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidLogo
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.feature.common.ui.BOT_PALETTE
import com.codeskraps.freqdroid.feature.common.util.getPlatform
import com.codeskraps.freqdroid.feature.common.ui.ColorSwatches
/**
 * Adding a bot ([botId] null) or editing one's connection, with the demo bot on offer when adding.
 * Takes the bot's id, not the [com.codeskraps.freqdroid.domain.model.Bot]: Android saves the
 * navigator's routes in the activity's state, so every field has to be java-serializable, and
 * the bot's password has no place there. On first run this is the only screen: saving leaves
 * `pop()` with nothing to pop, and the app switches to the main screen when it sees the new bot.
 */
@Composable
fun BotSetupContent(botId: Long?) {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<BotSetupViewModel>()
    val state by viewModel.state.collectAsState()
    val blocksHttpBots = remember { getPlatform().blocksHttpBots }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(botId) {
        if (botId != null) viewModel.loadBot(botId) else viewModel.suggestColor()
    }

    LaunchedEffect(state.isSaved) {
        if (state.isSaved) navigator.pop()
    }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.snackbarMessageShown()
        }
    }

    val isEditing = botId != null

    ProvideChrome(ScreenChrome(title = if (isEditing) "Edit Bot" else "Add Bot"))

    // First run (nothing to go back to): the app introduces itself, its logo above the form, or on
    // a wide screen (the web app's visitors) with the demo bot on the left of it.
    val welcome = !isEditing && !LocalRouteCanPop.current
    val demoEnabled = !state.isLoading && !state.isTesting

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.padding(bottom = LocalBottomBarPadding.current)) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            if (welcome && maxWidth >= WelcomeTwoColumnMinWidth) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = WelcomeMaxWidth)
                        .fillMaxHeight()
                        .padding(horizontal = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WelcomePanel(
                        demoEnabled = demoEnabled,
                        onTryDemo = viewModel::addDemoBot,
                        modifier = Modifier.weight(1f)
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Connect your bot",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                        )
                        SetupForm(state, viewModel, isEditing, blocksHttpBots)
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                        .padding(bottom = LocalBottomBarPadding.current),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // The page scrolls across its whole width; only what's on it is kept narrow.
                    Column(
                        modifier = Modifier.widthIn(max = FormMaxWidth).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (welcome) {
                            WelcomeHeader()
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                        SetupForm(state, viewModel, isEditing, blocksHttpBots)
                        if (!isEditing) {
                            Spacer(modifier = Modifier.height(32.dp))
                            DemoBotOffer(enabled = demoEnabled, onClick = viewModel::addDemoBot)
                        }
                    }
                }
            }
        }
    }
}

/** Below this, the first run's welcome is the form with the demo bot under it. */
private val WelcomeTwoColumnMinWidth = 760.dp

/** The welcome's two columns at their widest, centred. */
private val WelcomeMaxWidth = 1040.dp

/** The form on its own (Add Bot, Edit Bot, the narrow welcome) at its widest, centred: about a column of the welcome. */
private val FormMaxWidth = 480.dp

/** The bot's name, address, login and colour, and Test Connection and Save. */
@Composable
private fun SetupForm(state: BotSetupState, viewModel: BotSetupViewModel, isEditing: Boolean, blocksHttpBots: Boolean) {
        OutlinedTextField(
            value = state.name,
            onValueChange = viewModel::onNameChange,
            label = { Text("Bot Name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = state.apiUrl,
            onValueChange = viewModel::onApiUrlChange,
            label = { Text("API URL") },
            placeholder = { Text("https://mybot.example.com:8080") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Next
            ),
            modifier = Modifier.fillMaxWidth()
        )

        if (blocksHttpBots && isPlainHttp(state.apiUrl)) {
            Spacer(modifier = Modifier.height(8.dp))
            MixedContentWarning()
        } else if (state.showCleartextWarning) {
            Spacer(modifier = Modifier.height(8.dp))
            CleartextWarning()
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = state.username,
            onValueChange = viewModel::onUsernameChange,
            label = { Text("Username") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = state.password,
            onValueChange = viewModel::onPasswordChange,
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(16.dp))

        // The bot's colour (its badge on Pairs, its dot on Bots): Default first.
        ColorSwatches(
            palette = BOT_PALETTE,
            selected = state.color,
            onPick = viewModel::onColorChange,
            defaultColor = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(24.dp))

        if (state.detectedKind == BotKind.BACKTEST) {
            BacktestServerNote()
            Spacer(modifier = Modifier.height(12.dp))
        }

        state.error?.let { error ->
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            )
        }

        OutlinedButton(
            onClick = viewModel::testConnection,
            enabled = !state.isLoading && !state.isTesting,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.isTesting) {
                CircularProgressIndicator(
                    modifier = Modifier.height(20.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Text("Test Connection")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = viewModel::saveBot,
            enabled = !state.isLoading && !state.isTesting,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.isLoading) {
                CircularProgressIndicator()
            } else {
                Text(if (isEditing) "Update Bot" else "Save Bot")
            }
        }
}

/**
 * The first run's left column on a wide screen: what FreqDroid is, and the demo bot for a visitor
 * without a FreqTrade bot (the web app on freqdroid.com/app).
 */
@Composable
private fun WelcomePanel(demoEnabled: Boolean, onTryDemo: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
        FreqDroidLogo(size = 96.dp)
        Spacer(modifier = Modifier.height(20.dp))
        Text("FreqDroid", style = MaterialTheme.typography.displaySmall)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = APP_DESCRIPTION,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(32.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("No FreqTrade bot at hand?", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = DEMO_BOT_TEXT,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onTryDemo, enabled = demoEnabled) {
                    Text("Try the demo bot")
                }
            }
        }
    }
}

/**
 * The first run's top on a narrow screen (a phone, the web app on one): the logo, the name and
 * what FreqDroid is, centred above the form.
 */
@Composable
private fun WelcomeHeader() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FreqDroidLogo(size = 64.dp)
        Spacer(modifier = Modifier.height(12.dp))
        Text("FreqDroid", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = APP_DESCRIPTION,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

private const val APP_DESCRIPTION = "A client for your FreqTrade bots: balance, open and closed trades, charts, " +
    "stats and controls, for every bot in one place. On Android, iPhone and the web."

private const val DEMO_BOT_TEXT = "The demo bot is simulated inside the app: made-up prices and trades, with " +
    "every screen and action working. Nothing is sent anywhere. Delete it from Bots when you're done."

/** For trying the app without a FreqTrade bot of your own. */
@Composable
private fun DemoBotOffer(enabled: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalDivider()
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "No FreqTrade bot at hand?",
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = DEMO_BOT_TEXT,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        FilledTonalButton(onClick = onClick, enabled = enabled) {
            Text("Try the demo bot")
        }
    }
}

private fun isPlainHttp(url: String): Boolean = url.trim().startsWith("http://", ignoreCase = true)

/** Web, page served over https://: the browser won't let it call an http:// bot at all. */
@Composable
private fun MixedContentWarning() {
    WarningBox(
        "This page was opened over https://, so your browser won't let it reach an http:// bot. " +
            "Put the bot behind https:// (a reverse proxy), or run FreqDroid's web app on your " +
            "own network: see freqdroid.com/web."
    )
}

@Composable
private fun CleartextWarning() {
    WarningBox(
        "Unencrypted connection to a public address. Your password and every " +
            "trading command (start, stop, force exit…) travel over the internet in plain " +
            "text. Use https:// (for example behind a reverse proxy) or a VPN."
    )
}

/** The connection test found FreqTrade's webserver mode: where the server will show. */
@Composable
private fun BacktestServerNote() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Default.Science, contentDescription = null)
            Text(
                text = "This is a backtest server: FreqTrade running in webserver mode, which doesn't trade. " +
                    "It gets its own Backtest tab, apart from your bots.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun WarningBox(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Default.Warning, contentDescription = null)
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
