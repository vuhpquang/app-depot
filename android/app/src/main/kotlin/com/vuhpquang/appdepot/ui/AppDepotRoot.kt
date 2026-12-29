package com.vuhpquang.appdepot.ui

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vuhpquang.appdepot.ui.theme.DepotTokens
import kotlinx.coroutines.flow.Flow

private const val HOME = "home"
private const val APP = "app/{slug}"
private const val HISTORY = "history"
private const val SETTINGS = "settings"

/** Keyboard shortcuts, sent by the activity (a hardware keyboard, a book cover, DeX). */
enum class Shortcut { Search, Refresh, DeviceApps, AllApps, Settings, Escape }

/**
 * The screens and how they share the window ([WindowLayout]). One [NavHost] serves every width and never
 * moves in the tree, so resizing, rotating or splitting the screen keeps the open page, its scroll position
 * and the back stack:
 *  - under 840 dp it fills the window and "home" is the list;
 *  - from 840 dp the list has its own pane on the left, and "home" is the app at the top of that list.
 */
@Composable
fun AppDepotRoot(vm: AppDepotViewModel, shortcuts: Flow<Shortcut>) {
    val density = LocalDensity.current
    val windowWidth = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val layout = windowLayout(windowWidth.value)
    val panes = layout == WindowLayout.Panes
    val listWidth = if (panes) listPaneWidth(windowWidth.value).dp else 0.dp

    val nav = rememberNavController()
    val pane = rememberHomePane(vm)
    val ui by vm.home.collectAsStateWithLifecycle()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    // What the detail pane shows until an app is chosen. Kept once picked: an app that updates leaves the
    // top of the list, and the page being read must not change with it.
    var first by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(panes, ui.planned, ui.products) {
        if (panes && ui.planned && first?.let(ui::product) == null) first = firstShown(stageSplit(ui.sections, showStage = true))
    }
    val shown = when (route) {
        HOME -> first
        APP -> entry?.arguments?.getString("slug")
        else -> null
    }
    val selected = if (panes) shown?.let(ui::product)?.product?.key else null

    // State objects, not values: the graph below is built once and must not be rebuilt by a resize.
    val inPanes = rememberUpdatedState(panes)
    val roomy = rememberUpdatedState(layout != WindowLayout.Compact)
    val firstApp = rememberUpdatedState(first)
    val openApp = remember(nav) {
        { slug: String ->
            vm.feature(Features.APP_DETAIL)
            if (inPanes.value) nav.navigate("app/$slug") { popUpTo(HOME) } else nav.navigate("app/$slug")
        }
    }
    val openHistory = remember(nav) { { vm.feature(Features.HISTORY); nav.openPage(HISTORY) } }
    val openSettings = remember(nav) { { vm.feature(Features.SETTINGS); nav.openPage(SETTINGS) } }

    CompositionLocalProvider(LocalIsTablet provides rememberIsTablet()) {
        Row(Modifier.fillMaxSize()) {
            if (panes) {
                Box(
                    Modifier.width(listWidth).fillMaxHeight().focusGroup()
                        .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.End)),
                ) {
                    CompositionLocalProvider(LocalPaneWidth provides listWidth) {
                        HomeScreen(vm, pane, openApp, openSettings, openHistory, selectedKey = selected, inPane = true, roomy = true)
                    }
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            val detail = if (panes) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier
            Box(Modifier.weight(1f).fillMaxHeight().focusGroup().then(detail)) {
                CompositionLocalProvider(LocalPaneWidth provides windowWidth - listWidth) {
                    NavHost(
                        nav, startDestination = HOME,
                        // Beside the list the page changes in place, quickly; a full-window page keeps its own fade.
                        enterTransition = { fadeIn(tween(if (inPanes.value) DepotTokens.PaneFadeMs else DepotTokens.PageFadeMs)) },
                        exitTransition = { fadeOut(tween(if (inPanes.value) DepotTokens.PaneFadeMs else DepotTokens.PageFadeMs)) },
                    ) {
                        composable(HOME) {
                            if (inPanes.value) {
                                firstApp.value?.let { AppDetailScreen(vm, it, onBack = null) }
                            } else {
                                HomeScreen(vm, pane, openApp, openSettings, openHistory, roomy = roomy.value)
                            }
                        }
                        composable(APP, arguments = listOf(navArgument("slug") { type = NavType.StringType })) { e ->
                            val back = { nav.popBackStack(); Unit }
                            AppDetailScreen(vm, e.arguments?.getString("slug").orEmpty(), onBack = if (inPanes.value) null else back)
                        }
                        composable(HISTORY) { HistoryScreen(vm, onBack = { nav.popBackStack() }) }
                        composable(SETTINGS) { SettingsScreen(vm, onBack = { nav.popBackStack() }) }
                    }
                }
            }
        }
    }

    // List and app are both on screen, so choosing an app is not a step to go back from: Back closes the
    // search, then leaves App Depot. (Composed after the NavHost, so it is asked first.)
    val activity = LocalActivity.current
    BackHandler(enabled = panes && route == APP) {
        if (pane.searching) pane.closeSearch() else activity?.moveTaskToBack(true)
    }

    LaunchedEffect(shortcuts) {
        shortcuts.collect { key ->
            when (key) {
                Shortcut.Search -> {
                    if (!inPanes.value) nav.popBackStack(HOME, inclusive = false)
                    pane.openSearch()
                }
                Shortcut.Refresh -> vm.refresh()
                Shortcut.DeviceApps -> vm.setFilter(PlatformFilter.Device)
                Shortcut.AllApps -> vm.setFilter(PlatformFilter.All)
                Shortcut.Settings -> openSettings()
                Shortcut.Escape -> {
                    val top = nav.currentDestination?.route
                    when {
                        pane.searching && (inPanes.value || top == HOME) -> pane.closeSearch()
                        top == HISTORY || top == SETTINGS || (top == APP && !inPanes.value) -> nav.popBackStack()
                    }
                }
            }
        }
    }
}

/** Settings or History: one replaces the other instead of piling up beside the list. */
private fun NavHostController.openPage(route: String) {
    val top = currentDestination?.route
    if (top == route) return
    navigate(route) { if (top == HISTORY || top == SETTINGS) popUpTo(top) { inclusive = true } }
}

/** Follows the display App Depot is on (the inner screen of a foldable, a monitor), not the window. */
@Composable
private fun rememberIsTablet(): Boolean {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(configuration) {
        val metrics = context.getSystemService(WindowManager::class.java).maximumWindowMetrics
        isTablet(metrics.bounds.width() / metrics.density, metrics.bounds.height() / metrics.density)
    }
}
