package com.vuhpquang.appdepot.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.vuhpquang.appdepot.R
import com.vuhpquang.appdepot.core.ANDROID
import com.vuhpquang.appdepot.ui.ButtonPlace
import com.vuhpquang.appdepot.ui.CardAction
import com.vuhpquang.appdepot.ui.CardActivity
import com.vuhpquang.appdepot.ui.CardModel
import com.vuhpquang.appdepot.ui.GroupPosition
import com.vuhpquang.appdepot.ui.MenuAction
import com.vuhpquang.appdepot.ui.ProductRow
import com.vuhpquang.appdepot.ui.buttonPlace
import com.vuhpquang.appdepot.ui.productMenuActions
import com.vuhpquang.appdepot.ui.theme.DepotTokens
import com.vuhpquang.appdepot.ui.widestWord

/** List card, one link of a connected group ([position] picks its corners). */
@Composable
fun AppCard(
    item: ProductRow,
    showPlatforms: Boolean,
    position: GroupPosition,
    fit: CardFit,
    onClick: () -> Unit,
    onAction: (CardAction) -> Unit,
    onAllowInstalls: () -> Unit,
    onCancel: () -> Unit,
    onMenu: (MenuAction) -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
) {
    val app = item.app
    ConnectedSurface(position, modifier, onClick = onClick, selected = selected) {
        Column(
            Modifier.padding(DepotTokens.SpaceMd).animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(DepotTokens.SpaceSm),
        ) {
            CardTop(
                nameAndButton = if (item.isLocal) fit.here else fit.elsewhere,
                icon = { AppIcon(app.name, app.iconUrl) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(DepotTokens.SpaceXs / 2)) {
                        Text(app.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            app.tagline,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                button = {
                    if (item.isLocal) {
                        ActionButton(item.model.action, onAction, onTint = selected == true)
                    } else {
                        // An icon, not a labelled button: the row is narrow and the name must stay readable.
                        IconButton({ onMenu(MenuAction.OpenOnWeb) }) {
                            Icon(Icons.Outlined.Public, stringResource(R.string.action_open_web), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
                menu = { AppMenu(productMenuActions(item), onMenu) },
                status = { StatusLine(item.model, onTint = selected == true) },
            )
            if (showPlatforms) PlatformBadges(item.product.platforms(ANDROID), ANDROID)
            CardFooter(item.model, onAllowInstalls, onCancel)
        }
    }
}

/** What the cards of one list need so that no name and no button label is cut, in the user's font. */
@Immutable
data class CardFit(
    /** A name and the button beside it ([ButtonPlace.Beside]), in px: this phone's apps. */
    val here: Int,
    /** The same for the apps of other platforms, in their own section, with the smaller web icon. */
    val elsewhere: Int,
    /** The narrowest gallery tile: with a large font there are fewer, wider ones. */
    val tile: Dp,
)

/**
 * [CardFit] for the apps of [products]. It counts every button an app may get, not the one it has now, so nothing
 * moves while one installs. [withUpdate]: cards with Update are in the list too, not on the stage.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberCardFit(products: List<ProductRow>, withUpdate: Boolean): CardFit {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val nameStyle = MaterialTheme.typography.titleMedium
    val labelStyle = MaterialTheme.typography.labelLarge
    val (here, elsewhere) = products.partition { it.isLocal }.let { (a, b) -> a.map { it.app.name } to b.map { it.app.name } }
    val labels = listOfNotNull(
        stringResource(R.string.action_install), stringResource(R.string.action_open),
        if (withUpdate) stringResource(R.string.action_update) else null,
    )
    val web = stringResource(R.string.action_web_page)
    return remember(measurer, nameStyle, labelStyle, here, elsewhere, labels, web) {
        with(density) {
            val name = { s: String -> measurer.measure(s, nameStyle).size.width }
            val label = { s: String -> measurer.measure(s, labelStyle).size.width }
            // The buttons' own padding, the same on both sides.
            val sides = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight).calculateLeftPadding(LayoutDirection.Ltr).roundToPx() * 2
            val button = labels.maxOf(label) + sides
            val webButton = label(web) + sides + (DepotTokens.IconSmall + DepotTokens.SpaceSm).roundToPx()
            val tile = maxOf(widestWord(here + elsewhere, name), button, if (elsewhere.isEmpty()) 0 else webButton)
            CardFit(
                here = widestWord(here, name) + button,
                elsewhere = widestWord(elsewhere, name) + DepotTokens.TouchMin.roundToPx(),
                tile = maxOf(DepotTokens.GridCellMin, tile.toDp() + DepotTokens.SpaceMd * 2),
            )
        }
    }
}

/**
 * Icon, name and tagline, button and menu on one line, the state and version under it. When the button would cut a name
 * it moves below the text, which then has the whole width ([buttonPlace]). One layout for all three places, so the button
 * keeps its state when the font or the window changes.
 */
@Composable
private fun CardTop(
    nameAndButton: Int,
    icon: @Composable () -> Unit,
    text: @Composable () -> Unit,
    button: @Composable () -> Unit,
    menu: @Composable () -> Unit,
    status: @Composable () -> Unit,
) = Layout(listOf(icon, text, button, menu, status)) { (icons, texts, buttons, menus, statuses), constraints ->
    val gap = DepotTokens.SpaceMd.roundToPx()
    val buttonGap = DepotTokens.SpaceXs.roundToPx()
    val lineGap = DepotTokens.SpaceSm.roundToPx()
    val width = constraints.maxWidth
    val loose = Constraints(maxWidth = width)
    val iconBox = icons.first().measure(loose)
    val menuBox = menus.first().measure(loose)
    val buttonBox = buttons.firstOrNull()?.measure(loose)?.takeIf { it.width > 0 }
    val textRoom = width - iconBox.width - menuBox.width - gap * 2
    val place = buttonPlace(
        room = textRoom - buttonGap, need = nameAndButton, line = width,
        status = statuses.firstOrNull()?.minIntrinsicWidth(Constraints.Infinity) ?: 0, button = buttonBox?.width ?: 0, gap = gap,
    )
    val beside = buttonBox?.takeIf { place == ButtonPlace.Beside }
    val below = buttonBox?.takeIf { place != ButtonPlace.Beside }

    val textWidth = (textRoom - (beside?.let { it.width + buttonGap } ?: 0)).coerceAtLeast(0)
    val textBox = texts.first().measure(Constraints.fixedWidth(textWidth))
    val statusRoom = if (place == ButtonPlace.StatusLine && below != null) width - gap - below.width else width
    val statusBox = statuses.firstOrNull()?.measure(Constraints(maxWidth = statusRoom))

    val top = maxOf(iconBox.height, textBox.height, menuBox.height, beside?.height ?: 0)
    val lower = if (statusBox == null && below == null) 0 else lineGap + when (place) {
        ButtonPlace.Under -> (statusBox?.let { it.height + lineGap } ?: 0) + (below?.height ?: 0)
        else -> maxOf(statusBox?.height ?: 0, below?.height ?: 0)
    }
    layout(width, top + lower) {
        fun centred(height: Int) = (top - height) / 2
        iconBox.placeRelative(0, centred(iconBox.height))
        textBox.placeRelative(iconBox.width + gap, centred(textBox.height))
        beside?.placeRelative(width - menuBox.width - buttonGap - beside.width, centred(beside.height))
        menuBox.placeRelative(width - menuBox.width, centred(menuBox.height))
        val second = top + lineGap
        if (place == ButtonPlace.StatusLine && below != null) {
            val height = maxOf(statusBox?.height ?: 0, below.height)
            statusBox?.placeRelative(0, second + (height - statusBox.height) / 2)
            below.placeRelative(width - below.width, second + (height - below.height) / 2)
        } else {
            statusBox?.placeRelative(0, second)
            below?.placeRelative(width - below.width, top + lower - below.height)
        }
    }
}

/** Gallery tile: big icon, name, status chip and one action button. */
@Composable
fun AppGridCard(
    item: ProductRow,
    showPlatforms: Boolean,
    onClick: () -> Unit,
    onAction: (CardAction) -> Unit,
    onAllowInstalls: () -> Unit,
    onCancel: () -> Unit,
    onMenu: (MenuAction) -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
) {
    val source = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.extraLarge
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().cardState(selected).focusRing(source, shape),
        shape = shape,
        color = cardColor(selected),
        interactionSource = source,
    ) {
        Box {
            Column(
                Modifier.fillMaxWidth().padding(DepotTokens.SpaceMd),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(DepotTokens.SpaceSm),
            ) {
                AppIcon(item.app.name, item.app.iconUrl, size = DepotTokens.IconGrid)
                Text(
                    item.app.name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                )
                val m = item.model
                if (showPlatforms) PlatformBadges(item.product.platforms(ANDROID), ANDROID)
                when {
                    m.chip != null -> StatusChip(m.chip, onTint = selected == true)
                    m.latest != null -> Text(
                        stringResource(R.string.latest_only, m.latest),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> Spacer(Modifier.height(DepotTokens.SpaceMd))
                }
                CardFooter(m, onAllowInstalls, onCancel, Modifier.fillMaxWidth(), errorAlign = TextAlign.Center)
                when {
                    m.activity != null || m.needsPermission -> Unit
                    !item.isLocal -> WebButton(Modifier.fillMaxWidth(), onTint = selected == true) { onMenu(MenuAction.OpenOnWeb) }
                    // Also under an error: that is how the user tries again.
                    m.action != null -> ActionButton(m.action, onAction, Modifier.fillMaxWidth(), fill = true, onTint = selected == true)
                    else -> Spacer(Modifier.height(DepotTokens.TouchMin))
                }
            }
            AppMenu(productMenuActions(item), onMenu, Modifier.align(Alignment.TopEnd))
        }
    }
}

/** The card's "⋮" menu: Open / Uninstall / Share link / Release page, as they apply. */
@Composable
fun AppMenu(actions: List<MenuAction>, onMenu: (MenuAction) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton({ open = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.action_more)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = MaterialTheme.shapes.large) {
            actions.forEach { a ->
                val (label, icon) = when (a) {
                    MenuAction.Open -> R.string.action_open to Icons.Outlined.PlayCircle
                    MenuAction.Uninstall -> R.string.action_uninstall to Icons.Outlined.Delete
                    MenuAction.Share -> R.string.action_share to Icons.Outlined.Share
                    MenuAction.ReleasePage -> R.string.action_release_page to Icons.AutoMirrored.Outlined.OpenInNew
                    MenuAction.OpenOnWeb -> R.string.action_open_web to Icons.Outlined.Public
                    MenuAction.ShareWebLink -> R.string.action_share_web to Icons.Outlined.Share
                }
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = { Icon(icon, contentDescription = null) },
                    onClick = { open = false; onMenu(a) },
                )
            }
        }
    }
}

/**
 * Install / Update / Open as an Expressive button: the corners morph while pressed, and a change of
 * action cross-fades. [size] (e.g. "57 MB") is appended to Install / Update: "Update · 57 MB".
 * [onTint]: on a selected card, whose fill is the tonal button's own and hides a thin outline.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ActionButton(
    action: CardAction?,
    onAction: (CardAction) -> Unit,
    modifier: Modifier = Modifier,
    size: String? = null,
    fill: Boolean = false,
    onTint: Boolean = false,
) {
    val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    AnimatedContent(
        targetState = action,
        transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
        modifier = modifier,
        label = "action",
    ) { a ->
        val m = (if (fill) Modifier.fillMaxWidth() else Modifier).heightIn(min = DepotTokens.TouchMin)
        @Composable fun label(res: Int) = stringResource(res).let { if (size != null) stringResource(R.string.action_with_size, it, size) else it }
        when (a) {
            CardAction.Update -> Button({ onAction(a) }, modifier = m, shapes = ButtonDefaults.shapes()) { Text(label(R.string.action_update), maxLines = 1) }
            CardAction.Install -> FilledTonalButton(
                { onAction(a) }, modifier = m, shapes = ButtonDefaults.shapes(),
                colors = if (onTint) ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surface) else ButtonDefaults.filledTonalButtonColors(),
            ) { Text(label(R.string.action_install), maxLines = 1) }
            CardAction.Open -> OutlinedButton({ onAction(a) }, modifier = m, shapes = ButtonDefaults.shapes(), border = buttonOutline(onTint)) { Text(stringResource(R.string.action_open), maxLines = 1) }
            null -> Unit
        }
    }
}

/** For an app with no build for this phone: its page on vuhpquang.com. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WebButton(modifier: Modifier = Modifier, onTint: Boolean = false, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier = modifier.heightIn(min = DepotTokens.TouchMin), shapes = ButtonDefaults.shapes(), border = buttonOutline(onTint)) {
        Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(DepotTokens.IconSmall))
        Text(stringResource(R.string.action_web_page), modifier = Modifier.padding(start = DepotTokens.SpaceSm), maxLines = 1)
    }
}

@Composable
private fun buttonOutline(onTint: Boolean): BorderStroke {
    val normal = ButtonDefaults.outlinedButtonBorder(enabled = true)
    return if (onTint) BorderStroke(normal.width, MaterialTheme.colorScheme.outline) else normal
}

/** "Installed X · Latest Y" plus the state chip, on two lines when one is too short. */
@Composable
fun StatusLine(model: CardModel, modifier: Modifier = Modifier, onTint: Boolean = false) {
    val versions = when {
        model.installed != null && model.latest != null && model.installed != model.latest ->
            stringResource(R.string.installed_latest, model.installed, model.latest)
        model.installed != null -> stringResource(R.string.installed_only, model.installed)
        model.latest != null -> stringResource(R.string.latest_only, model.latest)
        else -> null
    }
    if (versions == null && model.chip == null) return
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(DepotTokens.SpaceSm),
        verticalArrangement = Arrangement.spacedBy(DepotTokens.SpaceXs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        // Its whole label counts as its narrowest width, so a button beside it can't break the pill in two.
        model.chip?.let { StatusChip(it, Modifier.width(IntrinsicSize.Max), onTint = onTint) }
        if (versions != null) {
            Text(versions, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** What an install is doing, in words. */
@Composable
fun activityLabel(a: CardActivity): String = when (a) {
    CardActivity.Queued -> stringResource(R.string.progress_queued)
    is CardActivity.WaitingForOthers -> pluralStringResource(R.plurals.progress_waiting_for_others, a.count, a.count)
    is CardActivity.Downloading -> stringResource(R.string.progress_downloading, a.percent)
    is CardActivity.WaitingForNetwork -> stringResource(R.string.progress_no_network)
    CardActivity.Verifying -> stringResource(R.string.progress_verifying)
    CardActivity.Installing -> stringResource(R.string.progress_installing)
    CardActivity.WaitingForConfirm -> stringResource(R.string.progress_confirm)
}

/** Progress (wavy) with Cancel, the permission prompt or the last error. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CardFooter(
    model: CardModel, onAllowInstalls: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier, errorAlign: TextAlign = TextAlign.Start,
) {
    if (model.activity == null && !model.needsPermission && model.error == null) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(DepotTokens.SpaceSm)) {
        model.activity?.let { a ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DepotTokens.SpaceSm)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DepotTokens.SpaceSm)) {
                    Text(activityLabel(a), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DepotProgress(a)
                }
                if (model.canCancel) {
                    IconButton(onCancel) { Icon(Icons.Outlined.Close, stringResource(R.string.action_cancel)) }
                }
            }
        }
        if (model.needsPermission) {
            Text(stringResource(R.string.needs_permission), style = MaterialTheme.typography.bodySmall)
            FilledTonalButton(onAllowInstalls, modifier = Modifier.heightIn(min = DepotTokens.TouchMin), shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.action_allow_installs))
            }
        }
        model.error?.let {
            Text(it, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, textAlign = errorAlign)
        }
    }
}
