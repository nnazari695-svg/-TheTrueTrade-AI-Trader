package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import kotlinx.coroutines.delay

/**
 * An open sheet, passed from a screen to the SwiftUI shell. The screen keeps updating it while
 * it's open, and as these are snapshot states, the sheet's own Compose root ([NativeSheetContent])
 * recomposes with every change.
 */
class NativeSheet internal constructor(val size: SheetSize) {
    internal var title by mutableStateOf("")
    internal var dismissible by mutableStateOf(true)
    internal var action by mutableStateOf<SheetAction?>(null)
    internal var content by mutableStateOf<@Composable () -> Unit>({})
    internal var onDismiss: () -> Unit = {}

    /** False once the screen has closed the sheet itself, so it isn't told about it as well. */
    internal var open = true

    /** The user closed it. The screen normally takes it out of the composition then. */
    internal var closedByUser by mutableStateOf(false)

    /** Swift: the title bar's text button was tapped. */
    fun runAction() {
        action?.takeIf { it.enabled }?.onClick?.invoke()
    }

    /** Swift: the user closed the sheet. */
    fun dismissed() {
        if (!open) return
        open = false
        closedByUser = true
        onDismiss()
    }
}

/** What a [NativeSheet]'s native title bar shows. */
data class SheetHeader(val title: String, val actionLabel: String?, val actionEnabled: Boolean, val dismissible: Boolean)

/** The SwiftUI shell's side of [PlatformSheet]. */
interface SheetPresenter {
    fun present(sheet: NativeSheet)
    fun close(sheet: NativeSheet)
}

/** The shell's sheets; null outside a route's content, where a sheet is Material's. */
val LocalSheetPresenter = staticCompositionLocalOf<SheetPresenter?> { null }

/** How long a screen has to take a closed sheet away before it's shown again; the closing animation is over by then. */
private const val KEPT_SHEET_DELAY_MS = 500L

@Composable
actual fun PlatformSheet(
    title: String,
    onDismiss: () -> Unit,
    size: SheetSize,
    dismissible: Boolean,
    action: SheetAction?,
    centerTitle: Boolean,
    content: @Composable () -> Unit
) {
    val presenter = LocalSheetPresenter.current
        ?: return MaterialSheet(title, onDismiss, size, dismissible, action, centerTitle, content)
    var attempt by remember { mutableIntStateOf(0) }
    val sheet = remember(size, attempt) { NativeSheet(size) }
    // Closed as its call was starting, before the native sheet knew it couldn't be: the screen keeps
    // it, so it's shown again, for the call's result or error to land in.
    if (sheet.closedByUser) LaunchedEffect(sheet) {
        delay(KEPT_SHEET_DELAY_MS)
        attempt++
    }
    SideEffect {
        sheet.title = title
        sheet.dismissible = dismissible
        sheet.action = action
        sheet.content = content
        sheet.onDismiss = onDismiss
    }
    DisposableEffect(presenter, sheet) {
        presenter.present(sheet)
        onDispose {
            sheet.open = false
            presenter.close(sheet)
        }
    }
}

/**
 * What's inside a SwiftUI `.sheet`: the content a screen gave [PlatformSheet], on no background, so
 * the sheet's own shows. [onHeader] gets what the native title bar shows, [onHeight] the content's height
 * in points for [SheetSize.Content]. SwiftUI doesn't recognise Compose lists, so drags on them go
 * through [SheetScroll].
 */
@Composable
fun NativeSheetContent(
    sheet: NativeSheet,
    isExpanded: () -> Boolean,
    onStepUp: () -> Unit,
    onStepDown: () -> Unit,
    onHeader: (SheetHeader) -> Unit,
    onHeight: (Double) -> Unit
) {
    val header = SheetHeader(sheet.title, sheet.action?.label, sheet.action?.enabled == true, sheet.dismissible)
    LaunchedEffect(header) { onHeader(header) }
    val density = LocalDensity.current
    val sheetScroll = remember(density) {
        SheetScroll(with(density) { 40.dp.toPx() }, isExpanded, onStepUp) { if (sheet.dismissible) onStepDown() }
    }
    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        // A list's bounce would take the drags meant for SheetScroll.
        LocalOverscrollFactory provides null,
        // The sheet's end is behind the home indicator (SheetView in ContentView.swift).
        LocalBottomBarPadding provides WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    ) {
        Box(Modifier.fillMaxSize().nestedScroll(sheetScroll)) {
            if (sheet.size == SheetSize.Content) {
                Box(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .onSizeChanged { onHeight(with(density) { it.height.toDp() }.value.toDouble()) }
                ) { sheet.content() }
            } else {
                sheet.content()
            }
        }
    }
}

/**
 * Turns drags on a list into steps of the sheet around it: up unless [isExpanded], and down (half
 * height, then closed) when the drag starts with the list at its top. One step per drag, and the
 * rest of that drag is used up so the list doesn't scroll as well.
 */
internal class SheetScroll(
    private val stepDistance: Float,
    private val isExpanded: () -> Boolean,
    private val onStepUp: () -> Unit,
    private val onStepDown: () -> Unit
) : NestedScrollConnection {
    private var stepped = false
    private var listMoved = false
    private var pulledDown = 0f

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (!stepped && !listMoved && available.y < 0 && !isExpanded()) {
            stepped = true
            onStepUp()
        }
        return if (stepped) available else Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || stepped) return Offset.Zero
        if (consumed.y != 0f) listMoved = true
        if (!listMoved) pulledDown += available.y
        if (pulledDown > stepDistance) {
            stepped = true
            onStepDown()
        }
        return Offset.Zero
    }

    /** The end of every drag. */
    override suspend fun onPreFling(available: Velocity): Velocity {
        val usedUp = stepped
        stepped = false
        listMoved = false
        pulledDown = 0f
        return if (usedUp) available else Velocity.Zero
    }
}
