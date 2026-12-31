package com.shinjikai.dictionary

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.shinjikai.dictionary.data.browseSortKey
import com.shinjikai.dictionary.data.browseKanaOf
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.shinjikai.dictionary.data.SearchItem
import com.shinjikai.dictionary.ui.ShinjikaiViewModel
import kotlinx.coroutines.flow.Flow

/** Gojūon rows; the browse list is sorted by reading, so every kana here is a valid jump target. */
private val KanaRows = listOf(
    "あいうえお", "かきくけこ", "さしすせそ", "たちつてと", "なにぬねの",
    "はひふへほ", "まみむめも", "やゆよ", "らりるれろ", "わをん"
)
private val FirstKana = KanaRows.first().first()

private const val ENTRY_CONTENT_TYPE = "dictionary-entry"
private const val KANA_STRIP_KEY = "browse-kana"
/** Position of the kana strip: right after the page header. */
private const val KANA_STRIP_INDEX = 1
private val WordListRadius = 28.dp

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
fun BrowseScreenContent(
    viewModel: ShinjikaiViewModel,
    browseFlow: Flow<PagingData<SearchItem>>,
    totalEntries: Int,
    onOpenDetails: (SearchItem) -> Unit,
    onOpenShuffle: () -> Unit
) {
    val entries = browseFlow.collectAsLazyPagingItems()
    val refreshState = entries.loadState.refresh
    val startKana by viewModel.browseStartKana.collectAsState()
    val listState = rememberLazyListState()
    var jumpNonce by remember { mutableIntStateOf(0) }

    val showLoading = refreshState is LoadState.Loading && entries.itemCount == 0
    val showEmpty = refreshState is LoadState.NotLoading && entries.itemCount == 0
    val refreshError = refreshState as? LoadState.Error
    val firstEntryIndex = KANA_STRIP_INDEX + 1 + listOf(showLoading, showEmpty, refreshError != null).count { it }

    // The strip follows the first word below it. A tapped kana wins until the list is dragged,
    // so the old position doesn't flash while the new words load.
    val visibleKana by remember(entries, firstEntryIndex) {
        derivedStateOf {
            val visible = listState.layoutInfo.visibleItemsInfo
            val stripBottom = visible.firstOrNull { it.key == KANA_STRIP_KEY }?.let { it.offset + it.size } ?: 0
            visible.firstOrNull { it.contentType == ENTRY_CONTENT_TYPE && it.offset + it.size > stripBottom }
                ?.let { it.index - firstEntryIndex }
                ?.takeIf { it in 0 until entries.itemCount }
                ?.let(entries::peek)
                ?.let { browseKanaOf(browseSortKey(it.kana, it.primaryWriting)) }
        }
    }
    var tappedKana by remember { mutableStateOf<Char?>(null) }
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isDragged) {
        if (isDragged) tappedKana = null
    }
    val selectedKana = tappedKana ?: visibleKana ?: startKana ?: FirstKana

    LaunchedEffect(jumpNonce) {
        // With the header still showing, the list already starts right below the strip.
        if (jumpNonce > 0 && listState.firstVisibleItemIndex >= KANA_STRIP_INDEX) {
            listState.scrollToItem(KANA_STRIP_INDEX)
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            state = listState,
            contentPadding = PaddingValues(bottom = ShinjikaiUi.BottomBarClearance)
        ) {
            item(key = "browse-header") {
                ShinjikaiTabHeader(
                    title = stringResource(R.string.browse_title),
                    subtitle = stringResource(R.string.browse_count, totalEntries),
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    actions = { RandomEntryButton(onClick = onOpenShuffle) }
                )
            }

            stickyHeader(key = KANA_STRIP_KEY) {
                KanaJumpStrip(
                    selected = selectedKana,
                    onSelect = { kana ->
                        tappedKana = kana
                        viewModel.setBrowseStartKana(kana.takeIf { it != FirstKana })
                        jumpNonce++
                    },
                    // The top gap keeps the strip off the status bar while it is pinned.
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
                )
            }

            if (showLoading) {
                item(key = "browse-loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            if (showEmpty) {
                item(key = "browse-empty") {
                    ShinjikaiEmptyState(
                        title = stringResource(R.string.browse_empty),
                        iconRes = R.drawable.ic_nav_browse,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            refreshError?.let { error ->
                item(key = "browse-refresh-error") {
                    TextButton(
                        onClick = { entries.retry() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(error.error.message ?: stringResource(R.string.detail_retry))
                    }
                }
            }

            items(
                count = entries.itemCount,
                key = { index -> entries.peek(index)?.id ?: "browse-$index" },
                contentType = { ENTRY_CONTENT_TYPE }
            ) { index ->
                val item = entries[index] ?: return@items
                DictionaryWordRow(
                    item = item,
                    onClick = { onOpenDetails(item) },
                    modifier = Modifier.wordListSegment(
                        isLast = index == entries.itemCount - 1,
                        cardTop = { listState.wordCardTopIn(firstEntryIndex + index) }
                    )
                )
            }

            if (entries.loadState.append is LoadState.Loading) {
                item(key = "browse-append-loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            (entries.loadState.append as? LoadState.Error)?.let { appendError ->
                item(key = "browse-append-error") {
                    TextButton(
                        onClick = { entries.retry() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(appendError.error.message ?: stringResource(R.string.detail_retry))
                    }
                }
            }
        }
    }
}

/**
 * Where the word card starts, measured from the top of the row at [itemIndex]: the bottom of the
 * kana strip. Negative once the row is below that edge.
 */
private fun LazyListState.wordCardTopIn(itemIndex: Int): Float {
    val visible = layoutInfo.visibleItemsInfo
    val row = visible.firstOrNull { it.index == itemIndex } ?: return Float.NEGATIVE_INFINITY
    val strip = visible.firstOrNull { it.key == KANA_STRIP_KEY } ?: return Float.NEGATIVE_INFINITY
    return (strip.offset + strip.size - row.offset).toFloat()
}

/**
 * One row's slice of a single outlined card. The list is far too long to be one item, so each row
 * draws its part. The card's round top stays put under the kana strip and the rows scroll out
 * beneath it, so nothing shows behind the strip. [cardTop] is read while drawing: scrolling only
 * redraws the rows.
 */
@Composable
private fun Modifier.wordListSegment(isLast: Boolean, cardTop: () -> Float): Modifier {
    val fill = MaterialTheme.colorScheme.surface
    val line = MaterialTheme.colorScheme.outlineVariant
    return drawWithCache {
        val radius = WordListRadius.toPx()
        val inset = WordRowInset.toPx()
        // Half of the stroke falls outside the clip, which leaves a 1dp edge.
        val stroke = 2.dp.toPx()
        val bottom = if (isLast) size.height else size.height + 2 * radius
        val card = Path()
        onDrawWithContent {
            val top = cardTop().coerceAtLeast(-2 * radius)
            // Scrolled out completely.
            if (top >= size.height) return@onDrawWithContent
            card.reset()
            card.addRoundRect(RoundRect(0f, top, size.width, bottom, CornerRadius(radius)))
            clipRect {
                clipPath(card) {
                    drawRect(fill)
                    if (!isLast) {
                        drawLine(
                            color = line,
                            start = Offset(inset, size.height),
                            end = Offset(size.width - inset, size.height),
                            strokeWidth = stroke
                        )
                    }
                    this@onDrawWithContent.drawContent()
                    drawPath(card, color = line, style = Stroke(width = stroke))
                }
            }
        }
    }
}

@Composable
private fun RandomEntryButton(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.browse_random)
    Row(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(ShinjikaiUi.PillShape)
            .background(colors.surface)
            .border(1.dp, colors.outlineVariant, ShinjikaiUi.PillShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_browse_shuffle),
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = stringResource(R.string.browse_random_short),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
    }
}

/** Two-step kana index: the ten gojūon rows, then the kana of the selected row. */
@Composable
private fun KanaJumpStrip(
    selected: Char,
    onSelect: (Char) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val selectedRow = KanaRows.firstOrNull { selected in it } ?: KanaRows.last()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ShinjikaiUi.SectionShape,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cellWidth = maxOf(maxWidth / KanaRows.size, with(LocalDensity.current) { 20.sp.toDp() })
                Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup()) {
                    KanaRows.forEach { row ->
                        KanaCell(
                            kana = row.first(),
                            isSelected = row == selectedRow,
                            selectedFill = colors.primary,
                            selectedText = colors.onPrimary,
                            onClick = { onSelect(row.first()) },
                            modifier = Modifier.widthIn(min = cellWidth)
                        )
                    }
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 10.dp),
                color = colors.outlineVariant
            )
            Row(modifier = Modifier.fillMaxWidth().selectableGroup()) {
                selectedRow.forEach { kana ->
                    KanaCell(
                        kana = kana,
                        isSelected = kana == selected,
                        selectedFill = colors.primaryContainer,
                        selectedText = colors.onPrimaryContainer,
                        onClick = { onSelect(kana) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun KanaCell(
    kana: Char,
    isSelected: Boolean,
    selectedFill: Color,
    selectedText: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.browse_jump_row_a11y, kana.toString())
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(ShinjikaiUi.PillShape)
            .background(if (isSelected) selectedFill else Color.Transparent)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = kana.toString(),
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = FontFamily.Default,
                fontSize = 16.sp
            ),
            fontWeight = FontWeight.Bold,
            color = if (isSelected) selectedText else MaterialTheme.colorScheme.onSurface
        )
    }
}
