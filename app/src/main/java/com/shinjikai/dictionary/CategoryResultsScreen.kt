package com.shinjikai.dictionary

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.shinjikai.dictionary.data.CategorySort
import com.shinjikai.dictionary.data.SearchItem
import kotlinx.coroutines.flow.Flow

private val CategoryCardRadius = 28.dp

/** Words that share a category, opened from a word's category chip. Back returns to that word. */
@Composable
fun CategoryResultsScreen(
    categoryName: String,
    totalCount: Int?,
    sort: CategorySort,
    onSortChange: (CategorySort) -> Unit,
    results: Flow<PagingData<SearchItem>>,
    onOpenDetails: (SearchItem) -> Unit,
    onGoBack: () -> Unit
) {
    val words = results.collectAsLazyPagingItems()
    val refresh = words.loadState.refresh
    val append = words.loadState.append

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp)
    ) {
        item(key = "category-header") {
            CategoryHeaderCard(
                categoryName = categoryName,
                totalCount = totalCount,
                sort = sort,
                onSortChange = onSortChange,
                onGoBack = onGoBack,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }

        if (refresh is LoadState.Loading && words.itemCount == 0) {
            item(key = "category-loading") { CategoryLoading(verticalPadding = 32.dp) }
        }

        if (refresh is LoadState.NotLoading && words.itemCount == 0) {
            item(key = "category-empty") {
                ShinjikaiEmptyState(
                    title = stringResource(R.string.category_empty),
                    iconRes = R.drawable.ic_nav_browse
                )
            }
        }

        (refresh as? LoadState.Error)?.let { error ->
            item(key = "category-error") {
                CategoryRetry(message = error.error.message, onRetry = { words.retry() })
            }
        }

        items(
            count = words.itemCount,
            key = { index -> words.peek(index)?.id ?: "category-$index" },
            contentType = { "category-word" }
        ) { index ->
            val item = words[index] ?: return@items
            CategoryWordRow(
                item = item,
                isFirst = index == 0,
                isLast = index == words.itemCount - 1 && append.endOfPaginationReached,
                onClick = { onOpenDetails(item) }
            )
        }

        if (append is LoadState.Loading) {
            item(key = "category-append") { CategoryLoading(verticalPadding = 12.dp) }
        }

        (append as? LoadState.Error)?.let { error ->
            item(key = "category-append-error") {
                CategoryRetry(message = error.error.message, onRetry = { words.retry() })
            }
        }
    }
}

@Composable
private fun CategoryLoading(verticalPadding: Dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = verticalPadding),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun CategoryRetry(message: String?, onRetry: () -> Unit) {
    TextButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
        Text(message ?: stringResource(R.string.detail_retry))
    }
}

@Composable
private fun CategoryHeaderCard(
    categoryName: String,
    totalCount: Int?,
    sort: CategorySort,
    onSortChange: (CategorySort) -> Unit,
    onGoBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CategoryCardRadius),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onGoBack) {
                    Icon(
                        painter = painterResource(R.drawable.ic_nav_back),
                        contentDescription = stringResource(R.string.nav_back),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = categoryName,
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp),
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    // Blank until counted, so the card doesn't change height.
                    Text(
                        text = totalCount?.let { arabicPluralStringResource(R.plurals.category_word_count, it) }.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(R.string.category_kanji),
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .clearAndSetSemantics { },
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Default),
                    fontWeight = FontWeight.Bold,
                    color = colors.primary.copy(alpha = 0.3f)
                )
            }
            Row(
                modifier = Modifier
                    .padding(start = 10.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CategorySortChip(
                    text = stringResource(R.string.category_sort_common),
                    selected = sort == CategorySort.Commonness,
                    onClick = { onSortChange(CategorySort.Commonness) }
                )
                CategorySortChip(
                    text = stringResource(R.string.category_sort_kana),
                    description = stringResource(R.string.category_sort_kana_a11y),
                    selected = sort == CategorySort.Kana,
                    onClick = { onSortChange(CategorySort.Kana) }
                )
            }
        }
    }
}

@Composable
private fun CategorySortChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    description: String? = null
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(ShinjikaiUi.PillShape)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .border(
                1.dp,
                if (selected) colors.primaryContainer else colors.outlineVariant,
                ShinjikaiUi.PillShape
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            modifier = if (description != null) {
                Modifier.clearAndSetSemantics { contentDescription = description }
            } else {
                Modifier
            },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * Paints one lazy row as a slice of a single tall card: the rounded rectangle runs past the row's
 * edges except on the first and last rows, so together the rows look like one bordered card.
 */
private fun Modifier.cardSlice(
    isFirst: Boolean,
    isLast: Boolean,
    fill: Color,
    outline: Color,
    divider: Color
): Modifier = drawBehind {
    val radius = CategoryCardRadius.toPx()
    val stroke = 1.dp.toPx()
    val top = if (isFirst) 0f else -2 * radius
    val bottom = if (isLast) size.height else size.height + 2 * radius
    clipRect {
        drawRoundRect(
            color = fill,
            topLeft = Offset(0f, top),
            size = Size(size.width, bottom - top),
            cornerRadius = CornerRadius(radius)
        )
        if (!isFirst) {
            val inset = 16.dp.toPx()
            drawLine(
                color = divider,
                start = Offset(inset, stroke / 2),
                end = Offset(size.width - inset, stroke / 2),
                strokeWidth = stroke
            )
        }
        drawRoundRect(
            color = outline,
            topLeft = Offset(stroke / 2, top + stroke / 2),
            size = Size(size.width - stroke, bottom - top - stroke),
            cornerRadius = CornerRadius(radius - stroke / 2),
            style = Stroke(width = stroke)
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun CategoryWordRow(
    item: SearchItem,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val headword = remember(item.primaryWriting, item.kana) {
        item.primaryWriting.ifBlank { item.kana }.trim()
    }
    val reading = remember(item.kana, headword) {
        item.kana.trim().takeIf { it.isNotBlank() && it != headword }
    }
    val preview = remember(item.meaningSummary) { formatOfflineSearchPreview(item.meaningSummary) }
    val level = item.difficulty.takeIf { it in 1..5 }
    val topRadius = if (isFirst) CategoryCardRadius else 0.dp
    val bottomRadius = if (isLast) CategoryCardRadius else 0.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cardSlice(
                isFirst = isFirst,
                isLast = isLast,
                fill = colors.surface,
                outline = colors.outlineVariant,
                divider = colors.outlineVariant.copy(alpha = 0.6f)
            )
            .clip(RoundedCornerShape(topRadius, topRadius, bottomRadius, bottomRadius))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // A reading too long to sit beside the word drops below it.
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = headword,
                    modifier = Modifier.align(Alignment.CenterVertically),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp),
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                if (reading != null) {
                    Text(
                        text = reading,
                        modifier = Modifier.align(Alignment.CenterVertically),
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                        color = colors.onSurfaceVariant
                    )
                }
            }
            if (level != null) {
                CategoryCommonnessDots(level = level)
            }
        }
        if (preview.isNotBlank()) {
            Text(
                text = forceRtlText(preview),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    textDirection = TextDirection.Rtl
                ),
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Right,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CategoryCommonnessDots(level: Int) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.commonness_a11y, stringResource(categoryLevelRes(level)), level, 5)
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        repeat(5) { index ->
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(
                        if (index < level) colors.primary else colors.outlineVariant,
                        CircleShape
                    )
            )
        }
    }
}

private fun categoryLevelRes(level: Int): Int = when (level) {
    5 -> R.string.commonness_level_5
    4 -> R.string.commonness_level_4
    3 -> R.string.commonness_level_3
    2 -> R.string.commonness_level_2
    else -> R.string.commonness_level_1
}
