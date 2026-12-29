package com.vuhpquang.appdepot.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vuhpquang.appdepot.ui.theme.DepotTokens
import kotlin.math.max
import kotlin.math.min

/**
 * How the window is laid out. It follows the window's width alone, never the device model, so a phone,
 * a tablet, a split screen and a freely resized window all share one rule.
 */
enum class WindowLayout {
    /** Under 600 dp: the phone layout, one screen at a time. */
    Compact,
    /** 600 to 839 dp (a tablet upright, half a screen): one screen at a time, content kept to a readable width. */
    Medium,
    /** From 840 dp: the list and the chosen app side by side, as in App Depot for macOS. */
    Panes,
}

fun windowLayout(widthDp: Float): WindowLayout = when {
    widthDp < 600f -> WindowLayout.Compact
    widthDp < 840f -> WindowLayout.Medium
    else -> WindowLayout.Panes
}

/**
 * The list pane in [WindowLayout.Panes]: a phone's width, a little more when there is room. Narrower than
 * 400 dp cuts off "Personal Wiki" next to its Install button.
 */
fun listPaneWidth(widthDp: Float): Float = (widthDp * 0.38f).coerceIn(400f, 440f)

/** Space left and right of content that is at most [maxContentDp] wide; 0 while the pane is narrower than that. */
fun sideMargin(paneDp: Float, maxContentDp: Float): Float = max(0f, (paneDp - maxContentDp) / 2f)

/** Words only ("This tablet" or "This phone"): the whole display counts, so a split screen keeps its wording. */
fun isTablet(displayWidthDp: Float, displayHeightDp: Float): Boolean = min(displayWidthDp, displayHeightDp) >= 600f

/** The app the detail pane shows before one is chosen: the top of the list. */
fun firstShown(staged: StagedSections): String? =
    (staged.stage.firstOrNull() ?: staged.sections.local.firstOrNull() ?: staged.sections.other.firstOrNull())?.app?.slug

/** Width of the pane the current screen is drawn in. */
val LocalPaneWidth: ProvidableCompositionLocal<Dp> = compositionLocalOf { 0.dp }

/** True on a tablet-sized display: which wording to use, never which layout. */
val LocalIsTablet: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

/** Side margin of the current pane for content up to [max] wide. */
@Composable
fun paneMargin(max: Dp = DepotTokens.ContentMax): Dp = sideMargin(LocalPaneWidth.current.value, max.value).dp
