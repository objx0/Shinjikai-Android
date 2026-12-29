package com.shinjikai.dictionary

import androidx.compose.ui.text.style.TextDirection
import androidx.compose.material3.HorizontalDivider
import java.util.Locale
import java.util.Date
import java.text.SimpleDateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.shinjikai.dictionary.data.SearchItem
import com.shinjikai.dictionary.ui.ResultMode
import com.shinjikai.dictionary.ui.SearchUiState
import com.shinjikai.dictionary.ui.ShinjikaiViewModel
import kotlinx.coroutines.flow.Flow

/** Longest part of a search term repeated in the "no results" title. */
private const val MAX_ECHOED_TERM_LENGTH = 40

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
fun SearchScreenContent(
    appName: String,
    useOfflineMode: Boolean,
    hasOfflineDictionary: Boolean,
    searchFocusNonce: Int,
    viewModel: ShinjikaiViewModel,
    uiState: SearchUiState,
    searchResults: Flow<PagingData<SearchItem>>,
    onRetryBundledImport: () -> Unit,
    onOpenDetails: (SearchItem) -> Unit,
    onSpeakJapanese: (String) -> Unit = {}
) {
    val focusManager = LocalFocusManager.current
    val lazyResults = searchResults.collectAsLazyPagingItems()
    val searchTotalCount by viewModel.searchTotalCount.collectAsState()
    val resultsListState = rememberLazyListState()
    val searchFocusRequester = remember { FocusRequester() }
    var isSearchFieldReady by remember { mutableStateOf(false) }

    val refreshState = lazyResults.loadState.refresh
    val hasActiveSearch = uiState.resultMode != ResultMode.None
    val isRefreshing = hasActiveSearch && refreshState is LoadState.Loading
    val refreshError = (refreshState as? LoadState.Error)?.error?.message?.takeIf { hasActiveSearch }
    // Also while typing something not searchable yet ("f"), so the page is never empty.
    val showLanding = !hasActiveSearch
    val showNoResults =
        // The zero comes from the finished query, so the message can't flash while results load.
        hasActiveSearch && searchTotalCount == 0 && lazyResults.itemCount == 0 && !isRefreshing && refreshError == null
    val offlineDictionaryUnavailable = useOfflineMode && (
        uiState.isImportingOfflineData ||
            (uiState.isOfflineDictionaryStateLoaded && !hasOfflineDictionary)
        )
    val landingSuggestions = remember {
        listOf(
            "猫",
            "学校",
            "食べる",
            "電車",
            "友達",
            "水",
            "先生",
            "日本語",
            "かわいい",
            "勉強",
            "本",
            "旅行",
            "海"
        ).shuffled().take(7)
    }

    LaunchedEffect(searchFocusNonce, isSearchFieldReady) {
        if (searchFocusNonce > 0 && isSearchFieldReady) {
            searchFocusRequester.requestFocus()
        }
    }

    // Back to top only for a new search, not when the page is swiped back into view.
    val resultsKey = "${uiState.term}|${uiState.resultMode}|${uiState.activeCategoryId}|$useOfflineMode"
    var shownResultsKey by rememberSaveable { mutableStateOf(resultsKey) }
    LaunchedEffect(resultsKey) {
        if (shownResultsKey != resultsKey) {
            shownResultsKey = resultsKey
            resultsListState.scrollToItem(0)
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SearchBrandHeader(
                    title = appName,
                    subtitle = if (hasOfflineDictionary) {
                        stringResource(R.string.browse_count, uiState.offlineTermCount)
                    } else {
                        stringResource(R.string.browse_subtitle)
                    }
                )

                if (uiState.activeCategoryName == null) {
                    SearchTopDock(
                        term = uiState.term,
                        searchFocusNonce = searchFocusNonce,
                        onTermChange = viewModel::onSearchTermChange,
                        onRunSearch = {
                            focusManager.clearFocus()
                            viewModel.runSearch()
                        },
                        onClearTerm = { viewModel.runSearchForTerm("") },
                        focusRequester = searchFocusRequester,
                        onFieldReady = { isSearchFieldReady = true },
                        onFocusRequestHandled = viewModel::consumeSearchFocusRequest,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    CategorySearchBanner(
                        label = uiState.activeCategoryName,
                        onClear = { viewModel.clearCategorySearch() }
                    )
                }

                // While typing, the previous results stay until the new ones replace them.
                if (isRefreshing && lazyResults.itemCount == 0) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                refreshError?.let { message ->
                    Text(text = message, color = MaterialTheme.colorScheme.error)
                }

                // Once the words are in, a typed search goes first; the closing animation can be skipped.
                val showImport = offlineDictionaryUnavailable && !(uiState.isImportFinishing && hasActiveSearch)
                if (showImport) {
                    if (uiState.isImportingOfflineData) {
                        DictionaryImportList(
                            uiState = uiState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    } else {
                        OfflineDictionaryStateCard(
                            uiState = uiState,
                            onRetry = onRetryBundledImport,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        )
                        Box(modifier = Modifier.weight(1f))
                    }
                } else {
                    AnimatedContent(
                    targetState = useOfflineMode,
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        val forward = targetState != initialState
                        (
                            slideInHorizontally(
                                animationSpec = tween(durationMillis = 240),
                                initialOffsetX = { fullWidth -> if (forward) fullWidth / 10 else -fullWidth / 10 }
                            ) + fadeIn(animationSpec = tween(durationMillis = 220))
                        ).togetherWith(
                            slideOutHorizontally(
                                animationSpec = tween(durationMillis = 200),
                                targetOffsetX = { fullWidth -> if (forward) -fullWidth / 12 else fullWidth / 12 }
                            ) + fadeOut(animationSpec = tween(durationMillis = 160))
                        ).using(SizeTransform(clip = false))
                    },
                    label = "searchModeContent"
                ) {
                    when {
                        showLanding -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (!useOfflineMode) {
                                    LandingSuggestions(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        appName = appName,
                                        suggestions = landingSuggestions,
                                        onSuggestionClick = { suggestion ->
                                            viewModel.term = suggestion
                                            focusManager.clearFocus()
                                            viewModel.runSearchForTerm(suggestion)
                                        }
                                    )
                                }

                                val wordOfTheDay = uiState.wordOfTheDay
                                if (useOfflineMode && (wordOfTheDay != null || uiState.offlinePreviewItems.isNotEmpty())) {
                                    LazyColumn(
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(
                                            top = 4.dp,
                                            bottom = ShinjikaiUi.BottomBarClearance
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (wordOfTheDay != null) {
                                            item(key = "word-of-the-day", contentType = "word-of-the-day") {
                                                WordOfTheDayCard(
                                                    item = wordOfTheDay,
                                                    isBookmarked = uiState.isWordOfTheDayBookmarked,
                                                    onOpen = { onOpenDetails(wordOfTheDay) },
                                                    onSpeak = {
                                                        onSpeakJapanese(
                                                            wordOfTheDay.kana.ifBlank { wordOfTheDay.primaryWriting }
                                                        )
                                                    },
                                                    onToggleBookmark = { viewModel.toggleBookmark(wordOfTheDay) }
                                                )
                                            }
                                        }
                                        if (uiState.offlinePreviewItems.isNotEmpty()) {
                                            item(key = "landing-picks", contentType = "landing-picks") {
                                                LandingPicksCard(
                                                    items = uiState.offlinePreviewItems,
                                                    onShuffle = viewModel::shuffleLandingPicks,
                                                    onOpen = onOpenDetails
                                                )
                                            }
                                        }
                                    }
                                } else if (useOfflineMode) {
                                    if (uiState.isLandingLoaded) {
                                        ShinjikaiEmptyState(
                                            title = stringResource(R.string.browse_empty),
                                            iconRes = R.drawable.ic_nav_browse
                                        )
                                    } else {
                                        LandingPlaceholder()
                                    }
                                }
                            }
                        }

                        showNoResults -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    top = 4.dp,
                                    bottom = ShinjikaiUi.BottomBarClearance
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "no-results") {
                                    val hasLatinLetters = uiState.term.any { it in 'a'..'z' || it in 'A'..'Z' }
                                    ShinjikaiEmptyState(
                                        title = stringResource(
                                            R.string.search_no_results_for,
                                            uiState.term.trim().take(MAX_ECHOED_TERM_LENGTH)
                                        ),
                                        message = stringResource(
                                            if (hasLatinLetters) {
                                                R.string.search_no_results_romaji_tip
                                            } else {
                                                R.string.search_no_results_tip
                                            }
                                        ),
                                        iconRes = R.drawable.ic_nav_search
                                    )
                                }
                                if (uiState.offlinePreviewItems.isNotEmpty()) {
                                    item(key = "no-results-picks") {
                                        LandingPicksCard(
                                            items = uiState.offlinePreviewItems,
                                            onShuffle = viewModel::shuffleLandingPicks,
                                            onOpen = onOpenDetails
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                state = resultsListState,
                                contentPadding = PaddingValues(
                                    top = 4.dp,
                                    bottom = ShinjikaiUi.BottomBarClearance
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (lazyResults.itemCount > 0) {
                                    item(key = "results-label") {
                                        SearchResultsHeader(
                                            count = searchTotalCount ?: lazyResults.itemCount
                                        )
                                    }
                                }
                                items(
                                    count = lazyResults.itemCount,
                                    key = { index -> lazyResults[index]?.id ?: "result-$index" },
                                    contentType = { "dictionary-entry" }
                                ) { index ->
                                    val item = lazyResults[index] ?: return@items
                                    DictionaryEntryCard(
                                        item = item,
                                        onClick = {
                                            viewModel.rememberOpenedSearch()
                                            onOpenDetails(item)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth(),
                                        previewMaxLines = if (uiState.activeCategoryId != null) 1 else 2,
                                        highlighted = index == 0 &&
                                            uiState.activeCategoryId == null &&
                                            uiState.term.isNotBlank()
                                    )
                                }

                                if (lazyResults.loadState.append is LoadState.Loading) {
                                    item(key = "append-loading") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator()
                                        }
                                    }
                                }

                                (lazyResults.loadState.append as? LoadState.Error)?.let { appendError ->
                                    item(key = "append-error") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            TextButton(onClick = { lazyResults.retry() }) {
                                                Text(appendError.error.message ?: stringResource(R.string.detail_retry))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }

        }
    }
}

@Composable
private fun OfflineDictionaryStateCard(
    uiState: SearchUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val title = if (uiState.isImportingOfflineData) {
        stringResource(R.string.offline_dictionary_indexing_title)
    } else {
        stringResource(R.string.offline_dictionary_missing_title)
    }
    val message = uiState.offlineImportStatus
        ?: uiState.offlineImportPhase
        ?: if (uiState.isImportingOfflineData) {
            stringResource(R.string.offline_dictionary_indexing_message)
        } else {
            stringResource(R.string.offline_dictionary_missing_message)
        }

    ShinjikaiCard(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (uiState.offlineImportError) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            }
        )
        Text(
            text = message,
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.76f),
            textAlign = TextAlign.Right
        )
        if (uiState.isImportingOfflineData) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
            )
        } else {
            Button(
                onClick = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
            ) {
                Text(stringResource(R.string.offline_dictionary_retry))
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
private fun SearchTopDock(
    term: String,
    searchFocusNonce: Int,
    onTermChange: (String) -> Unit,
    onRunSearch: () -> Unit,
    onClearTerm: () -> Unit,
    focusRequester: FocusRequester,
    onFieldReady: () -> Unit,
    onFocusRequestHandled: () -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(searchFocusNonce) {
        if (searchFocusNonce > 0) {
            focusRequester.requestFocus()
            keyboardController?.show()
            onFocusRequestHandled()
        }
    }

    val colors = MaterialTheme.colorScheme
    val clearLabel = stringResource(R.string.nav_clear)
    BasicTextField(
        value = term,
        onValueChange = onTermChange,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onGloballyPositioned { onFieldReady() },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = colors.onSurface,
            fontSize = 15.sp
        ),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onRunSearch() }),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(colors.surface, ShinjikaiUi.PillShape)
                    .border(1.dp, colors.outlineVariant, ShinjikaiUi.PillShape)
                    .padding(start = 18.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_nav_search),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp)
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (term.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
                if (term.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceVariant)
                            .clickable(role = Role.Button, onClick = onClearTerm)
                            .semantics { contentDescription = clearLabel },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings_close),
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun SearchBrandHeader(
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 8.dp, end = 4.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = stringResource(R.string.app_name_kanji),
            modifier = Modifier.clearAndSetSemantics { },
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Default),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
        )
    }
}

@Composable
private fun SearchSectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 2.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SearchResultsHeader(count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SearchSectionLabel(text = stringResource(R.string.search_results_title))
        Spacer(modifier = Modifier.weight(1f))
        AnimatedContent(
            targetState = count,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "searchResultsCount"
        ) { value ->
            Text(
                text = arabicPluralStringResource(R.plurals.search_results_count, value),
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun LandingSuggestions(
    modifier: Modifier = Modifier,
    appName: String,
    suggestions: List<String>,
    title: String = stringResource(R.string.search_try_japanese_words),
    onSuggestionClick: (String) -> Unit
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = appName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                textAlign = TextAlign.Center
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                suggestions.forEach { suggestion ->
                    ShinjikaiChip(
                        text = suggestion,
                        onClick = { onSuggestionClick(suggestion) },
                        selected = false
                    )
                }
            }
        }
    }
}

/** Quiet stand-in with the shape of the landing cards, shown for the moment their words take to load. */
@Composable
private fun LandingPlaceholder() {
    val colors = MaterialTheme.colorScheme
    val bar: @Composable (Float, Int) -> Unit = { widthFraction, height ->
        Box(
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .height(height.dp)
                .background(colors.surfaceContainerHigh, ShinjikaiUi.PillShape)
        )
    }
    Column(
        modifier = Modifier
            .padding(top = 4.dp)
            .clearAndSetSemantics { },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = ShinjikaiUi.SectionShape,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                bar(0.25f, 14)
                bar(0.4f, 38)
                bar(0.8f, 16)
                bar(0.3f, 14)
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = ShinjikaiUi.SectionShape,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                repeat(3) {
                    bar(0.35f, 20)
                    bar(0.7f, 14)
                }
            }
        }
    }
}

/** Big landing card: one common word that stays the same for the whole day. */
@Composable
internal fun WordOfTheDayCard(
    item: SearchItem,
    isBookmarked: Boolean,
    onOpen: () -> Unit,
    onSpeak: () -> Unit,
    onToggleBookmark: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val headword = item.primaryWriting.ifBlank { item.kana }
    val mark = remember(headword) { kanjiWatermarkChar(headword) }
    val dateLabel = remember {
        SimpleDateFormat("d MMMM", Locale.forLanguageTag("ar-u-nu-latn")).format(Date())
    }
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = ShinjikaiUi.SectionShape,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            mark?.let { KanjiWatermark(mark = it, fontSize = 120.sp) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Label and date stay together on the right; the left corner belongs to the kanji.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.search_word_of_day),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary
                    )
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                HeadwordFuriganaText(
                    text = headword,
                    reading = item.kana,
                    parts = item.writings.firstOrNull()?.parts,
                    modifier = Modifier.fillMaxWidth(),
                    // The theme's Arabic font has very tall lines, which leaves a gap around Japanese text.
                    baseStyle = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = FontFamily.Default,
                        fontSize = 38.sp,
                        lineHeight = 46.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    rubyStyle = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = FontFamily.Default,
                        fontSize = 14.sp
                    ),
                    rubyColor = colors.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    autoFit = true
                )
                if (item.meaningSummary.isNotBlank()) {
                    Text(
                        text = forceRtlText(formatOfflineSearchPreview(item.meaningSummary)),
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
                        color = colors.onSurface.copy(alpha = 0.86f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CommonnessInline(difficulty = item.difficulty)
                    Spacer(modifier = Modifier.weight(1f))
                    ShinjikaiHeaderAction(
                        iconRes = if (isBookmarked) R.drawable.ic_nav_bookmarks_filled else R.drawable.ic_nav_bookmarks,
                        contentDescription = stringResource(
                            if (isBookmarked) R.string.detail_saved else R.string.detail_save
                        ),
                        onClick = onToggleBookmark
                    )
                    ShinjikaiHeaderAction(
                        iconRes = R.drawable.ic_detail_speaker,
                        contentDescription = stringResource(R.string.detail_pronounce),
                        onClick = onSpeak,
                        emphasized = true
                    )
                }
            }
        }
    }
}

/** Height of [LandingPicksHeader]: the 44dp button plus the space above it. */
internal val LandingPicksHeaderHeight = 50.dp

@Composable
internal fun LandingPicksHeader(onShuffle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shuffleLabel = stringResource(R.string.search_shuffle_words_a11y)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = WordRowInset, end = 6.dp, top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.search_more_words),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurfaceVariant
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onShuffle)
                .semantics { contentDescription = shuffleLabel },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_browse_shuffle),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun LandingPicksCard(
    items: List<SearchItem>,
    onShuffle: () -> Unit,
    onOpen: (SearchItem) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = ShinjikaiUi.SectionShape,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(bottom = 4.dp)) {
            LandingPicksHeader(onShuffle = onShuffle)
            items.forEachIndexed { index, item ->
                DictionaryWordRow(item = item, onClick = { onOpen(item) })
                if (index < items.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = WordRowInset),
                        color = colors.outlineVariant
                    )
                }
            }
        }
    }
}
