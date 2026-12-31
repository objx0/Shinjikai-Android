package com.shinjikai.dictionary

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.shinjikai.dictionary.ui.Screen
import kotlin.math.roundToInt

private class PrimaryNavItem(
    @DrawableRes val iconRes: Int,
    @DrawableRes val selectedIconRes: Int,
    @StringRes val labelRes: Int
)

private fun navItemFor(screen: Screen): PrimaryNavItem = when (screen) {
    Screen.Browse -> PrimaryNavItem(R.drawable.ic_nav_browse, R.drawable.ic_nav_browse_filled, R.string.nav_browse)
    Screen.History -> PrimaryNavItem(R.drawable.ic_nav_history, R.drawable.ic_nav_history_filled, R.string.history_title)
    Screen.Bookmarks -> PrimaryNavItem(R.drawable.ic_nav_bookmarks, R.drawable.ic_nav_bookmarks_filled, R.string.nav_bookmarks)
    Screen.Settings -> PrimaryNavItem(R.drawable.ic_nav_settings, R.drawable.ic_nav_settings_filled, R.string.nav_settings)
    else -> PrimaryNavItem(R.drawable.ic_nav_search, R.drawable.ic_nav_search_filled, R.string.nav_search)
}

private val NavItemHeight = 48.dp
private val NavIconSize = 24.dp
private val NavLabelGap = 8.dp
private val NavPaddingClosed = 12.dp
private val NavPaddingOpen = 16.dp
private val NavRowPadding = 8.dp

/**
 * Floating pill navigation (M3 Expressive floating-toolbar style).
 * The active tab opens into an icon + label pill; the rest stay icon-only.
 * Drawn as an overlay: screens keep [ShinjikaiUi.BottomBarClearance] as bottom content padding.
 *
 * @param selectionOf how open the item at an index is, 0..1. Read during layout and drawing only, so
 * following a swipe never recomposes the bar.
 */
@Composable
fun PrimaryBottomBar(
    tabs: List<Screen>,
    currentScreen: Screen,
    selectionOf: (Int) -> Float,
    onTabClick: (Screen) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = ShinjikaiUi.BottomBarMargin),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = colors.surfaceContainerHigh,
            contentColor = colors.onSurfaceVariant,
            tonalElevation = 3.dp,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .height(ShinjikaiUi.BottomBarHeight)
        ) {
            BoxWithConstraints(contentAlignment = Alignment.Center) {
                // What one open label may take once every icon has its place.
                val closedItem = NavIconSize + NavPaddingClosed * 2
                val openItemChrome = NavIconSize + NavPaddingOpen * 2 + NavLabelGap
                val maxLabelWidth = (maxWidth - NavRowPadding * 2 - closedItem * (tabs.size - 1) - openItemChrome)
                    .coerceAtLeast(0.dp)
                // On compact screens keep every icon reachable. Don't show a
                // clipped label or an ellipsis by itself at large font scales.
                val showLabel = maxLabelWidth >= with(LocalDensity.current) {
                    (MaterialTheme.typography.labelLarge.fontSize * 3).toDp()
                }
                val slotWidth = (maxWidth - NavRowPadding * 2) / tabs.size
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup()
                        .padding(horizontal = NavRowPadding),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEachIndexed { index, screen ->
                        FloatingNavItem(
                            item = navItemFor(screen),
                            selected = screen == currentScreen,
                            openFraction = { selectionOf(index) },
                            maxLabelWidth = if (showLabel) maxLabelWidth else 0.dp,
                            closedWidth = minOf(slotWidth, closedItem),
                            onClick = { onTabClick(screen) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingNavItem(
    item: PrimaryNavItem,
    selected: Boolean,
    openFraction: () -> Float,
    maxLabelWidth: Dp,
    closedWidth: Dp,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val pillColor = colors.secondaryContainer
    val label = stringResource(item.labelRes)

    Layout(
        modifier = Modifier
            .clip(CircleShape)
            .drawBehind { drawRect(pillColor, alpha = openFraction()) }
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .semantics { contentDescription = label },
        content = {
            Box(modifier = Modifier.size(NavIconSize)) {
                Icon(
                    painter = painterResource(item.iconRes),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - openFraction() }
                )
                Icon(
                    painter = painterResource(item.selectedIconRes),
                    contentDescription = null,
                    tint = colors.onSecondaryContainer,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = openFraction() }
                )
            }
            Text(
                text = label,
                color = colors.onSecondaryContainer,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clearAndSetSemantics { }
                    // The word shows up once the pill has room for it.
                    .graphicsLayer { alpha = ((openFraction() - 0.35f) / 0.65f).coerceIn(0f, 1f) }
            )
        }
    ) { measurables, _ ->
        val open = openFraction()
        val icon = measurables[0].measure(Constraints())
        val text = measurables[1].measure(Constraints(maxWidth = maxLabelWidth.roundToPx()))
        val closedPadding = (closedWidth.toPx() - icon.width) / 2
        val expansion = if (maxLabelWidth > 0.dp) open else 0f
        val padding = closedPadding + (NavPaddingOpen.toPx() - closedPadding) * expansion
        val gap = NavLabelGap.toPx()
        val width = (padding * 2 + icon.width + (gap + text.width) * expansion).roundToInt()
        val height = NavItemHeight.roundToPx()
        layout(width, height) {
            icon.placeRelative(padding.roundToInt(), (height - icon.height) / 2)
            if (expansion > 0f) text.placeRelative((padding + icon.width + gap).roundToInt(), (height - text.height) / 2)
        }
    }
}
