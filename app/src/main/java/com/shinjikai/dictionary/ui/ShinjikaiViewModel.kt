package com.shinjikai.dictionary.ui

import com.shinjikai.dictionary.data.toBrowseSearchItem
import com.shinjikai.dictionary.data.buildOfflineSearchPreview
import com.shinjikai.dictionary.data.YomitanTermListRow
import java.util.TimeZone
import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.shinjikai.dictionary.R
import com.shinjikai.dictionary.data.AppDatabase
import com.shinjikai.dictionary.data.AppSettings
import com.shinjikai.dictionary.data.AppThemeMode
import com.shinjikai.dictionary.data.BookmarkItem
import com.shinjikai.dictionary.data.BookmarkRepository
import com.shinjikai.dictionary.data.BrowsePagingSource
import com.shinjikai.dictionary.data.browseStartKey
import com.shinjikai.dictionary.data.enableSource
import com.shinjikai.dictionary.data.liveSearchQuery
import com.shinjikai.dictionary.data.removeTermsForSource
import com.shinjikai.dictionary.data.BundledDictionaryInstaller
import com.shinjikai.dictionary.data.CategorySort
import com.shinjikai.dictionary.data.DictionaryUpdateResult
import com.shinjikai.dictionary.data.DictionaryUpdater
import com.shinjikai.dictionary.data.UpdateFeedUnavailableException
import com.shinjikai.dictionary.data.ImportPreviewEntry
import com.shinjikai.dictionary.data.DictionarySource
import com.shinjikai.dictionary.data.InstalledDictionaryRecord
import com.shinjikai.dictionary.data.InstalledDictionaryStore
import com.shinjikai.dictionary.data.LocalYomitanSource
import com.shinjikai.dictionary.data.OFFLINE_IMAGE_DIR_META_KEY
import com.shinjikai.dictionary.data.RecentSearchStore
import com.shinjikai.dictionary.data.RelatedWordItem
import com.shinjikai.dictionary.data.RawShinjikaiImporter
import com.shinjikai.dictionary.data.RecentSearchEntry
import com.shinjikai.dictionary.data.SearchItem
import com.shinjikai.dictionary.data.SearchPagingSource
import com.shinjikai.dictionary.data.SearchRequestSpec
import com.shinjikai.dictionary.data.SettingsStore
import com.shinjikai.dictionary.data.ShinjikaiRepository
import com.shinjikai.dictionary.data.WordDetailsResponse
import com.shinjikai.dictionary.data.Writing
import com.shinjikai.dictionary.data.YomitanMetaEntity
import com.shinjikai.dictionary.data.YomitanImporter
import com.shinjikai.dictionary.integration.BookmarkCsvExporter
import com.shinjikai.dictionary.data.detectOfflineArchiveKind
import com.shinjikai.dictionary.data.extractOfflineArchive
import com.shinjikai.dictionary.data.extractZipStream
import com.shinjikai.dictionary.data.findOfflineImportPayload
import com.shinjikai.dictionary.data.replaceStagedDirectoryAtomically
import com.shinjikai.dictionary.data.stageDirectoryCopy
import com.shinjikai.dictionary.data.stageDirectoryMergedCopy
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class ShinjikaiViewModel(app: Application) : AndroidViewModel(app) {
    private val context: Context
        get() = getApplication<Application>().applicationContext
    private val database = AppDatabase.getInstance(context)
    private val settingsStore = SettingsStore(context)
    private val installedDictionaryStore = InstalledDictionaryStore(context)
    private val recentSearchStore = RecentSearchStore(context)
    private val bookmarkRepository = BookmarkRepository(database.bookmarkDao(), database.yomitanDao())
    private val bundledDictionaryInstaller = BundledDictionaryInstaller(context, database)
    private val dictionaryUpdater = DictionaryUpdater(context, database)
    private var dictionaryUpdateJob: Job? = null
    private val searchSpec = MutableStateFlow<SearchRequestSpec?>(null)
    private val searchRefreshNonce = MutableStateFlow(0)
    private var detailsLoadJob: Job? = null
    private var dictionaryInstallJob: Job? = null
    private var dictionaryImagesJob: Job? = null
    private var isOfflineDataOperationActive = false
    private val detailPrefetches = mutableMapOf<Int, Deferred<Result<WordDetailsResponse>>>()
    private var categoriesPreloadJob: Job? = null
    private val bookmarkMutationMutex = Mutex()
    val settings: StateFlow<AppSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsStore.readCached())

    // Compose-observable mirror of [settings]; StateFlow.value reads are not tracked by Compose.
    private var observedSettings by mutableStateOf(settings.value)

    private var dictionarySource: DictionarySource = createDictionarySource()
        set(value) {
            field = value
            repository = ShinjikaiRepository(source = value)
            categoriesPreloadJob?.cancel()
            categoriesPreloadJob = null
            categoryNameById = emptyMap()
            invalidateSearchAndBrowsePaging()
        }

    private var repository: ShinjikaiRepository = ShinjikaiRepository(source = dictionarySource)

    private val _searchTotalCount = MutableStateFlow<Int?>(null)

    /** Total matches for the current search query (all pages), or null until the first page loads. */
    val searchTotalCount: StateFlow<Int?> = _searchTotalCount

    val searchResults: Flow<PagingData<SearchItem>> = combine(searchSpec, searchRefreshNonce) { spec, _ -> spec }
        .flatMapLatest { spec ->
            _searchTotalCount.value = null
            if (spec == null || spec.mode == ResultMode.None) {
                flowOf(PagingData.empty())
            } else {
                Pager(
                    config = PagingConfig(
                        pageSize = 30,
                        prefetchDistance = 15,
                        enablePlaceholders = false
                    ),
                    pagingSourceFactory = {
                        SearchPagingSource(repository = repository, spec = spec) { total ->
                            if (searchSpec.value == spec) _searchTotalCount.value = total
                        }
                    }
                ).flow
            }
        }
        .cachedIn(viewModelScope)

    private val categorySpec = MutableStateFlow<SearchRequestSpec?>(null)

    /** Name of the category shown on the category results screen. */
    var categoryScreenName by mutableStateOf<String?>(null)
        private set

    private val _categorySort = MutableStateFlow(CategorySort.Commonness)
    val categorySort: StateFlow<CategorySort> = _categorySort

    private val _categoryTotalCount = MutableStateFlow<Int?>(null)

    /** Words in the open category (all pages), or null until the first page loads. */
    val categoryTotalCount: StateFlow<Int?> = _categoryTotalCount

    /** Results for the category screen; kept apart from [searchResults] so the search tab is untouched. */
    val categoryResults: Flow<PagingData<SearchItem>> = combine(categorySpec, searchRefreshNonce) { spec, _ -> spec }
        .flatMapLatest { spec ->
            if (spec == null) {
                flowOf(PagingData.empty())
            } else {
                Pager(
                    config = PagingConfig(
                        pageSize = 30,
                        prefetchDistance = 15,
                        enablePlaceholders = false
                    ),
                    pagingSourceFactory = {
                        SearchPagingSource(repository = repository, spec = spec) { total ->
                            if (categorySpec.value?.categoryId == spec.categoryId) _categoryTotalCount.value = total
                        }
                    }
                ).flow
            }
        }
        .cachedIn(viewModelScope)

    fun openCategory(categoryId: Int, categoryName: String) {
        categoryScreenName = categoryName
        if (categorySpec.value?.categoryId != categoryId) _categoryTotalCount.value = null
        categorySpec.value = SearchRequestSpec(
            mode = ResultMode.Category,
            categoryId = categoryId,
            categoryName = categoryName,
            categorySort = _categorySort.value
        )
    }

    fun setCategorySort(sort: CategorySort) {
        _categorySort.value = sort
        categorySpec.value = categorySpec.value?.copy(categorySort = sort)
    }

    val bookmarkPagingFlow: Flow<PagingData<BookmarkItem>> =
        bookmarkRepository.pagedFlow().cachedIn(viewModelScope)

    private var bookmarkedIds by mutableStateOf<Set<Int>>(emptySet())

    private val browseStartKanaFlow = MutableStateFlow<Char?>(null)
    val browseStartKana: StateFlow<Char?> = browseStartKanaFlow

    /** Jump the browse list to the words starting with [kana]; null shows from the start. */
    fun setBrowseStartKana(kana: Char?) {
        browseStartKanaFlow.value = kana
    }

    val browsePagingFlow: Flow<PagingData<SearchItem>> = combine(searchRefreshNonce, browseStartKanaFlow) { _, start -> start }
        .flatMapLatest { startKana ->
            Pager(
                config = PagingConfig(
                    pageSize = 30,
                    initialLoadSize = 30,
                    prefetchDistance = 10,
                    enablePlaceholders = false
                ),
                pagingSourceFactory = { BrowsePagingSource(database.yomitanDao(), startKana?.let(::browseStartKey)) }
            ).flow
        }
        .cachedIn(viewModelScope)

    private val yomitanImporter = YomitanImporter(database)
    private val rawShinjikaiImporter = RawShinjikaiImporter(database)
    var searchFocusNonce by mutableStateOf(0)
        private set

    private data class OfflineImportResult(
        val importedCount: Int = 0,
        val installedImages: Boolean = false
    )

    var term by mutableStateOf("")
    var activeResultQuery by mutableStateOf("")
    var loadingDetails by mutableStateOf(false)
    var detailsError by mutableStateOf<String?>(null)
    var details by mutableStateOf<WordDetailsResponse?>(null)
    var selectedItem by mutableStateOf<SearchItem?>(null)
    private var detailsOpenedFromBookmarks by mutableStateOf(false)

    private var introDismissedThisSession by mutableStateOf(false)

    var activeCategoryId by mutableStateOf<Int?>(null)
    var activeCategoryName by mutableStateOf<String?>(null)
    var categoryNameById by mutableStateOf<Map<Int, String>>(emptyMap())

    val bookmarkedItems = mutableStateListOf<BookmarkItem>()

    var isBookmarkEditMode by mutableStateOf(false)
    var selectedBookmarkIds by mutableStateOf<Set<Int>>(emptySet())
    var pendingBookmarkDeletionIds by mutableStateOf<Set<Int>?>(null)

    val recentSearches = mutableStateListOf<RecentSearchEntry>().apply {
        addAll(recentSearchStore.readCached())
    }
    val offlinePreviewItems = mutableStateListOf<SearchItem>()
    private var isLandingLoaded by mutableStateOf(false)
    private var wordOfTheDay by mutableStateOf<SearchItem?>(null)
    private var featuredMinDifficulty = FEATURED_MIN_DIFFICULTY

    var isImportingOfflineData by mutableStateOf(false)
    var offlineImportError by mutableStateOf(false)
    var offlineImportProgress by mutableStateOf(0f)
    var offlineImportPhase by mutableStateOf<String?>(null)
    var offlineIndexedCount by mutableStateOf(0)
    var offlineImportPreview by mutableStateOf<ImportPreviewEntry?>(null)
    private var isImportFinishing by mutableStateOf(false)
    var offlineImportStatus by mutableStateOf<String?>(null)
    var offlineLastImportEpochMs by mutableStateOf<Long?>(null)
    var offlineTermCount by mutableStateOf(0)
    var isOfflineDictionaryStateLoaded by mutableStateOf(false)
        private set
    var offlineLastImportSource by mutableStateOf<String?>(null)
    var installedDictionaries by mutableStateOf(installedDictionaryStore.read())
    var dictionaryUpdateStatus by mutableStateOf(DictionaryUpdateStatus.Idle)
        private set
    var lastDictionaryUpdateCheckEpochMs by mutableStateOf<Long?>(null)
        private set
    private var lastDictionaryUpdate by mutableStateOf<DictionaryUpdateResult?>(null)

    /** Set when an update added or changed something; drives the "dictionary updated" dialog. */
    var dictionaryUpdateReport by mutableStateOf<DictionaryUpdateResult?>(null)
        private set
    val searchUiState: SearchUiState
        get() = SearchUiState(
            term = term,
            activeCategoryId = activeCategoryId,
            activeCategoryName = activeCategoryName,
            resultMode = searchSpec.value?.mode ?: ResultMode.None,
            recentSearches = recentSearches.toList(),
            offlinePreviewItems = offlinePreviewItems.toList(),
            isLandingLoaded = isLandingLoaded,
            isImportFinishing = isImportFinishing,
            wordOfTheDay = wordOfTheDay,
            isWordOfTheDayBookmarked = wordOfTheDay?.let { bookmarkedIds.contains(it.id) } == true,
            isImportingOfflineData = isImportingOfflineData,
            offlineImportError = offlineImportError,
            offlineImportStatus = offlineImportStatus,
            offlineImportPhase = offlineImportPhase,
            offlineImportProgress = offlineImportProgress,
            offlineIndexedCount = offlineIndexedCount,
            offlineImportPreview = offlineImportPreview,
            offlineTermCount = offlineTermCount,
            isOfflineDictionaryStateLoaded = isOfflineDictionaryStateLoaded
        )

    val detailUiState: DetailUiState
        get() = DetailUiState(
            loading = loadingDetails,
            error = detailsError,
            details = details,
            selectedItem = selectedItem,
            isBookmarked = selectedItem?.let { item ->
                bookmarkedIds.contains(item.id)
            } == true,
            categoryNameById = categoryNameById,
            isImportingOfflineData = isImportingOfflineData,
            offlineImportPhase = offlineImportPhase
        )

    val bookmarksUiState: BookmarksUiState
        get() = BookmarksUiState(
            items = bookmarkedItems.toList(),
            isEditMode = isBookmarkEditMode,
            selectedIds = selectedBookmarkIds,
            pendingDeletionIds = pendingBookmarkDeletionIds,
            useOfflineMode = observedSettings.useOfflineMode,
            activeCategoryId = activeCategoryId
        )

    val settingsUiState: SettingsUiState
        get() = SettingsUiState(
            settings = observedSettings,
            showIntroduction = !observedSettings.hasSeenIntroduction && !introDismissedThisSession,
            isImportingOfflineData = isImportingOfflineData,
            offlineImportError = offlineImportError,
            offlineImportProgress = offlineImportProgress,
            offlineImportPhase = offlineImportPhase,
            offlineImportStatus = offlineImportStatus,
            offlineLastImportEpochMs = offlineLastImportEpochMs,
            offlineTermCount = offlineTermCount,
            isOfflineDictionaryStateLoaded = isOfflineDictionaryStateLoaded,
            offlineLastImportSource = offlineLastImportSource,
            dictionaryUpdateStatus = dictionaryUpdateStatus,
            lastDictionaryUpdateCheckEpochMs = lastDictionaryUpdateCheckEpochMs,
            lastDictionaryUpdate = lastDictionaryUpdate,
            installedDictionaries = installedDictionaries.map { record ->
                InstalledDictionaryUiItem(
                    id = record.id,
                    name = record.name,
                    source = record.source,
                    fileName = record.fileName,
                    sourceKey = record.sourceKey,
                    enabled = record.enabled
                )
            }.let { records ->
                listOf(
                    InstalledDictionaryUiItem(
                        id = "bundled-1selxo-shinjikai-jsonl",
                        name = "Shinjikai",
                        source = context.getString(R.string.settings_bundled_dictionary_source),
                        sourceKey = BundledDictionaryInstaller.BUNDLED_SOURCE_LABEL,
                        isBuiltIn = true
                    )
                ) + records.filterNot { it.id == "bundled-1selxo-shinjikai-jsonl" }
            }
        )

    init {
        viewModelScope.launch { settings.collect { observedSettings = it } }
        installBundledDictionaryIfNeeded()
        viewModelScope.launch { settingsStore.ensureOfflineMode() }
        refreshOfflineTermCount(waitForBundledInstall = true)
        refreshOfflinePreview()
        scheduleAutomaticDictionaryUpdate()

        viewModelScope.launch {
            settings.collect {
                requestCategoriesPreload()
            }
        }

        viewModelScope.launch {
            bookmarkedItems.clear()
            bookmarkedItems.addAll(bookmarkRepository.getAll())
        }

        viewModelScope.launch {
            bookmarkRepository.observeBookmarkedIds().collect { ids ->
                bookmarkedIds = ids
            }
        }

        viewModelScope.launch {
            recentSearchStore.recentSearchesFlow.collect { stored ->
                if (recentSearches.toList() != stored) {
                    recentSearches.clear()
                    recentSearches.addAll(stored)
                }
            }
        }
    }

    fun focusSearchField() {
        searchFocusNonce += 1
    }

    /** Clears a handled request, so returning to the Search page later doesn't reopen the keyboard. */
    fun consumeSearchFocusRequest() {
        searchFocusNonce = 0
    }

    fun clearCategorySearch() {
        activeCategoryId = null
        activeCategoryName = null
        term = ""
        searchSpec.value = null
    }

    private var liveSearchJob: Job? = null

    /** Typing in the search field: results follow after a short pause, no submit needed. */
    fun onSearchTermChange(value: String) {
        if (value == term) return
        term = value
        liveSearchJob?.cancel()
        if (value.isBlank()) {
            clearSearchResults()
            return
        }
        liveSearchJob = viewModelScope.launch {
            delay(LIVE_SEARCH_DELAY_MS)
            val query = liveSearchQuery(value)
            if (query.isBlank()) {
                clearSearchResults()
            } else {
                // Not saved to history: half-typed words don't belong there.
                activeCategoryId = null
                activeCategoryName = null
                activeResultQuery = query
                searchSpec.value = SearchRequestSpec(mode = ResultMode.Search, query = query)
            }
        }
    }

    /** Drops the results but keeps what is typed in the field. */
    private fun clearSearchResults() {
        activeCategoryId = null
        activeCategoryName = null
        activeResultQuery = ""
        searchSpec.value = null
    }

    /** Opening a result counts as a finished search, so it goes to history. */
    fun rememberOpenedSearch() {
        if (searchSpec.value?.mode == ResultMode.Search) rememberRecentSearch(activeResultQuery)
    }

    fun runSearchForTerm(rawTerm: String) {
        liveSearchJob?.cancel()
        val query = rawTerm.trim()

        if (query.isBlank()) {
            if (
                term.isBlank() &&
                activeCategoryId == null &&
                activeCategoryName == null &&
                activeResultQuery.isBlank() &&
                searchSpec.value == null
            ) {
                return
            }
            activeCategoryId = null
            activeCategoryName = null
            activeResultQuery = ""
            term = ""
            searchSpec.value = null
            return
        }

        val nextSpec = SearchRequestSpec(
            mode = ResultMode.Search,
            query = query
        )
        if (
            activeCategoryId == null &&
            activeCategoryName == null &&
            activeResultQuery == query &&
            term == query &&
            searchSpec.value == nextSpec
        ) {
            // Results may come from typing alone; submitting is what saves them to history.
            rememberRecentSearch(query)
            return
        }

        activeCategoryId = null
        activeCategoryName = null
        activeResultQuery = query
        rememberRecentSearch(query)
        term = query
        searchSpec.value = nextSpec
    }

    fun runSearch() {
        runSearchForTerm(term)
    }

    fun runCategorySearch(categoryId: Int, categoryName: String) {
        val nextSpec = SearchRequestSpec(
            mode = ResultMode.Category,
            categoryId = categoryId,
            categoryName = categoryName
        )
        if (
            activeCategoryId == categoryId &&
            activeCategoryName == categoryName &&
            term == categoryName &&
            activeResultQuery == categoryName &&
            searchSpec.value == nextSpec
        ) {
            return
        }

        activeCategoryId = categoryId
        activeCategoryName = categoryName
        term = categoryName
        activeResultQuery = categoryName
        searchSpec.value = nextSpec
    }

    private fun openDetailsInternal(item: SearchItem) {
        detailsLoadJob?.cancel()
        detailsOpenedFromBookmarks = false
        selectedItem = item
        details = null
        detailsError = null
        loadingDetails = true

        detailsLoadJob = viewModelScope.launch {
            val result = takePrefetchedDetails(item.id)?.await()
                ?: repository.loadWordDetails(item.id)
            loadingDetails = false
            result.onSuccess { details = it }
                .onFailure { detailsError = it.message ?: context.getString(R.string.error_details_load) }
            requestCategoriesPreload()
        }
    }

    fun openDetails(item: SearchItem) {
        openDetailsInternal(item)
    }

    fun prefetchDetails(id: Int) {
        if (id == 0) return
        synchronized(detailPrefetches) {
            if (detailPrefetches[id]?.isActive == true) return
            detailPrefetches[id] = viewModelScope.async {
                repository.loadWordDetails(id)
            }
        }
    }

    fun openBookmarkedDetails(item: SearchItem) {
        detailsLoadJob?.cancel()
        detailsOpenedFromBookmarks = true
        selectedItem = item
        details = null
        detailsError = null
        loadingDetails = true
        detailsLoadJob = viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) {
                bookmarkRepository.getSavedDetails(item.id)
            }
            if (cached != null) {
                details = cached
            } else {
                // Older database migrations could leave bookmarks without detailsJson.
                // Recover from the installed local dictionary when possible.
                repository.loadWordDetails(item.id)
                    .onSuccess { details = it }
                    .onFailure {
                        detailsError = context.getString(R.string.error_bookmark_not_available_offline)
                    }
            }
            loadingDetails = false
        }
    }

    fun retryDetailsLoad() {
        val item = selectedItem ?: return
        if (detailsOpenedFromBookmarks) {
            detailsLoadJob?.cancel()
            details = null
            detailsError = null
            loadingDetails = true
            detailsLoadJob = viewModelScope.launch {
                val cached = withContext(Dispatchers.IO) {
                    bookmarkRepository.getSavedDetails(item.id)
                }
                if (cached != null) {
                    details = cached
                } else {
                    repository.loadWordDetails(item.id)
                        .onSuccess { details = it }
                        .onFailure {
                            detailsError = context.getString(R.string.error_bookmark_not_available_offline)
                        }
                }
                loadingDetails = false
            }
        } else {
            openDetailsInternal(item)
        }
    }

    fun openBookmarkedDetailsById(id: Int) {
        val bookmarkItem = bookmarkedItems.firstOrNull { it.id == id }?.item ?: SearchItem(id = id)
        openBookmarkedDetails(bookmarkItem)
    }

    fun openDetailsById(id: Int) {
        openDetails(SearchItem(id = id))
    }

    fun openOnlineGlossaryReference(id: Int) {
        if (id <= 0) return
        detailsLoadJob?.cancel()
        detailsOpenedFromBookmarks = false
        selectedItem = SearchItem(id = id)
        details = null
        detailsError = null
        loadingDetails = true

        detailsLoadJob = viewModelScope.launch {
            dictionaryInstallJob?.join()
            val result = takePrefetchedDetails(id)?.await()
                ?: repository.loadWordDetails(id)
            loadingDetails = false
            result.onSuccess { details = it }
                .onFailure { detailsError = it.message ?: context.getString(R.string.error_details_load) }
            requestCategoriesPreload()
        }
    }

    fun openDetailsByRelatedItem(relatedItem: RelatedWordItem) {
        if (relatedItem.wordId > 0) {
            openDetailsById(relatedItem.wordId)
        } else {
            val lookupTerm = relatedItem.text.ifBlank { relatedItem.kana }.trim()
            if (lookupTerm.isNotEmpty()) {
                term = lookupTerm
                runSearchForTerm(lookupTerm)
            }
        }
    }

    fun toggleBookmark(item: SearchItem) {
        viewModelScope.launch {
            bookmarkMutationMutex.withLock {
                val isBookmarked = bookmarkedIds.contains(item.id)
                if (isBookmarked) {
                    bookmarkRepository.deleteById(item.id)
                    bookmarkedIds = bookmarkedIds - item.id
                    bookmarkedItems.removeAll { it.id == item.id }
                } else {
                    val existingDetails = details?.takeIf { selectedItem?.id == item.id }
                    val detailsResult = existingDetails?.let { Result.success(it) }
                        ?: repository.loadWordDetails(item.id)

                    detailsResult.onSuccess { response ->
                        val existingCreatedAt = bookmarkedItems.firstOrNull { it.id == item.id }?.createdAt
                            ?: java.util.Date().time
                        val word = response.word
                        val summaryFromDetails = word.meanings
                            .asSequence()
                            .map { it.arabic.trim() }
                            .firstOrNull { it.isNotBlank() }
                            .orEmpty()

                        val normalizedItem = SearchItem(
                            id = item.id,
                            kana = word.kana,
                            writings = word.writings,
                            meaningSummary = item.meaningSummary.ifBlank { summaryFromDetails },
                            jlpt = word.jlpt,
                            difficulty = word.difficulty
                        )

                        bookmarkRepository.upsertWithDetails(normalizedItem, response)
                        bookmarkedIds = bookmarkedIds + normalizedItem.id
                        bookmarkedItems.removeAll { it.id == normalizedItem.id }
                        bookmarkedItems.add(
                            0,
                            BookmarkItem(item = normalizedItem, createdAt = existingCreatedAt)
                        )
                    }.onFailure { throwable ->
                        Toast.makeText(
                            context,
                            throwable.message ?: context.getString(R.string.error_bookmark_save),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    fun requestDeleteBookmarks(ids: Set<Int>) {
        pendingBookmarkDeletionIds = ids
    }

    fun updateBookmarkEditMode(enabled: Boolean) {
        isBookmarkEditMode = enabled
        if (!enabled) {
            selectedBookmarkIds = emptySet()
        }
    }

    fun toggleBookmarkSelection(id: Int) {
        selectedBookmarkIds = if (selectedBookmarkIds.contains(id)) {
            selectedBookmarkIds - id
        } else {
            selectedBookmarkIds + id
        }
    }

    fun pruneBookmarkSelection(validIds: Set<Int>) {
        selectedBookmarkIds = selectedBookmarkIds.intersect(validIds)
    }

    fun deleteBookmarks(ids: List<Int>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            bookmarkRepository.deleteByIds(ids)
            bookmarkedItems.removeAll { it.id in ids }
            pendingBookmarkDeletionIds = null
            selectedBookmarkIds = emptySet()
        }
    }

    fun suggestBookmarkExportFileName(): String = BookmarkCsvExporter.suggestedFileName()

    fun exportBookmarksToCsv(uri: Uri) {
        viewModelScope.launch {
            val exported = runCatching {
                val bookmarks = withContext(Dispatchers.IO) { bookmarkRepository.getAll() }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                        writer.write(BookmarkCsvExporter.toCsv(bookmarks))
                    } ?: error("Could not open export destination")
                }
                bookmarks.size
            }
            val message = exported.fold(
                onSuccess = { count -> context.getString(R.string.bookmarks_export_success, count) },
                onFailure = { context.getString(R.string.bookmarks_export_failure) }
            )
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    fun clearRecentSearches() {
        recentSearches.clear()
        viewModelScope.launch { recentSearchStore.save(emptyList()) }
    }

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setDarkMode(enabled) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setUseDynamicColor(enabled) }
    }

    // Shuffle session: a stack of random word cards opened from the browse tile.
    // Cards carry the browse-row data (headword, reading, summary, commonness) so the next card
    // shows instantly; history lets the user undo back, and the queue is filled ahead of time.
    private val shuffleHistory = mutableStateListOf<SearchItem>()
    private val shuffleQueue = mutableStateListOf<SearchItem>()
    private var shuffleRefillJob: Job? = null

    var shuffleIndex by mutableIntStateOf(-1)
        private set

    val shuffleCurrent: SearchItem?
        get() = shuffleHistory.getOrNull(shuffleIndex)

    /** The cards waiting behind the current one, nearest first. */
    val shuffleUpcoming: List<SearchItem>
        get() {
            val ahead = shuffleHistory.drop(shuffleIndex + 1) + shuffleQueue
            return ahead.take(SHUFFLE_VISIBLE_BEHIND)
        }

    val canShufflePrevious: Boolean
        get() = shuffleIndex > 0

    private var isShuffleFetching by mutableStateOf(false)

    /** True while the very first card (or a card the queue couldn't supply yet) is loading. */
    val isShuffleLoading: Boolean
        get() = isShuffleFetching && (shuffleCurrent == null || shuffleIndex == shuffleHistory.lastIndex && shuffleQueue.isEmpty())

    fun isBookmarked(id: Int): Boolean = id in bookmarkedIds

    fun startShuffleSession() {
        shuffleRefillJob?.cancel()
        shuffleQueue.clear()
        shuffleHistory.clear()
        shuffleIndex = -1
        refillShuffleQueue(advanceWhenReady = true)
    }

    /** Re-entry safety: e.g. after process death the screen is restored without a session. */
    fun ensureShuffleSession() {
        if (shuffleHistory.isEmpty() && shuffleRefillJob?.isActive != true) {
            startShuffleSession()
        }
    }

    fun shuffleNext() {
        if (shuffleIndex < shuffleHistory.lastIndex) {
            shuffleIndex += 1
        } else {
            val next = shuffleQueue.removeFirstOrNull()
            if (next == null) {
                refillShuffleQueue(advanceWhenReady = true)
                return
            }
            shuffleHistory.add(next)
            if (shuffleHistory.size > SHUFFLE_HISTORY_LIMIT) {
                shuffleHistory.removeAt(0)
            }
            shuffleIndex = shuffleHistory.lastIndex
        }
        if (shuffleQueue.size < SHUFFLE_QUEUE_LOW_WATER) {
            refillShuffleQueue(advanceWhenReady = false)
        }
    }

    fun shufflePrevious() {
        if (canShufflePrevious) shuffleIndex -= 1
    }

    private fun refillShuffleQueue(advanceWhenReady: Boolean) {
        if (shuffleRefillJob?.isActive == true && !advanceWhenReady) return
        shuffleRefillJob?.cancel()
        shuffleRefillJob = viewModelScope.launch {
            isShuffleFetching = true
            try {
                fillShuffleQueue(advanceWhenReady)
            } finally {
                // A cancelled job must not clear the flag of the job that replaced it.
                if (shuffleRefillJob === coroutineContext[Job]) isShuffleFetching = false
            }
        }
    }

    private suspend fun fillShuffleQueue(advanceWhenReady: Boolean) {
        val exclude = (shuffleHistory.asSequence() + shuffleQueue.asSequence()).map { it.id }.toSet()
        val items = loadUniqueRandomTerms(count = SHUFFLE_QUEUE_SIZE - shuffleQueue.size, exclude = exclude)
        val known = (shuffleHistory.asSequence() + shuffleQueue.asSequence()).map { it.id }.toSet()
        shuffleQueue.addAll(items.filterNot { it.id in known })
        if (advanceWhenReady) {
            val next = shuffleQueue.removeFirstOrNull() ?: return
            shuffleHistory.add(next)
            shuffleIndex = shuffleHistory.lastIndex
        }
    }

    private suspend fun loadUniqueRandomTerms(count: Int, exclude: Set<Int>): List<SearchItem> {
        if (count <= 0) return emptyList()
        return withContext(Dispatchers.IO) {
            val dao = database.yomitanDao()
            val picked = LinkedHashMap<Int, SearchItem>()
            var attempts = 0
            while (picked.size < count && attempts < count * 4) {
                attempts++
                val row = dao.loadRandomTerm() ?: break
                if (row.id !in exclude && row.id !in picked) {
                    picked[row.id] = row.toBrowseSearchItem()
                }
            }
            picked.values.toList()
        }
    }

    fun retryBundledDictionaryInstall() {
        installBundledDictionaryIfNeeded(force = true)
    }

    private fun installBundledDictionaryIfNeeded(force: Boolean = false) {
        if (!bundledDictionaryInstaller.hasBundledDictionary() || isOfflineDataOperationActive) return
        isOfflineDataOperationActive = true
        dictionaryInstallJob = viewModelScope.launch {
            var workStarted = false

            Log.i(TAG, "Starting bundled dictionary install. force=$force")
            val result = bundledDictionaryInstaller.installIfNeeded(
                force = force,
                onProgress = { phase, progress ->
                    if (!workStarted) {
                        withContext(Dispatchers.Main.immediate) {
                            workStarted = true
                            isImportingOfflineData = true
                            offlineImportError = false
                            offlineImportStatus = null
                            offlineImportProgress = 0f
                            offlineIndexedCount = 0
                            offlineImportPreview = null
                            isLandingLoaded = false
                        }
                    }
                    updateOfflineImportProgress(phase, progress)
                },
                onIndexing = { count, progress, preview ->
                    viewModelScope.launch(Dispatchers.Main) {
                        if (!isImportingOfflineData) return@launch
                        offlineIndexedCount = maxOf(offlineIndexedCount, count)
                        offlineImportProgress = maxOf(offlineImportProgress, progress.coerceIn(0f, 1f))
                        if (preview != null) offlineImportPreview = preview
                    }
                }
            )

            isOfflineDataOperationActive = false
            result.onSuccess { installResult ->
                offlineImportError = false
                if (installResult.dictionaryImported) {
                    offlineImportStatus = null
                    categoryNameById = emptyMap()
                    dictionarySource = createDictionarySource()
                    // Load the landing words first: the import list ends on them and turns into that page.
                    loadOfflineTermCount()
                    loadOfflinePreview()
                    offlineIndexedCount = installResult.importedCount
                    offlineImportProgress = 1f
                    isImportFinishing = true
                    delay(IMPORT_FINISH_MS)
                } else if (force) {
                    // At launch the count and the landing words are already being loaded.
                    refreshOfflineTermCount()
                    refreshOfflinePreview()
                }
                if (installResult.available) installBundledImagesInBackground()
            }.onFailure { throwable ->
                Log.e(TAG, "Bundled dictionary install failed", throwable)
                offlineImportError = true
                offlineImportStatus = throwable.toImportFailureMessage(
                    context.getString(R.string.offline_import_failure)
                )
            }
            if (workStarted) {
                isImportingOfflineData = false
                isImportFinishing = false
                offlineImportPhase = null
                offlineIndexedCount = 0
                offlineImportPreview = null
            }
        }
    }

    /** Pictures come after the words, so nobody waits for them. Imports and updates wait for this job. */
    private fun installBundledImagesInBackground() {
        if (dictionaryImagesJob?.isActive == true) return
        dictionaryImagesJob = viewModelScope.launch {
            bundledDictionaryInstaller.installImagesIfNeeded()
                .onSuccess { unpacked -> if (unpacked) Log.i(TAG, "Bundled pictures installed.") }
                // Not shown: the words work without pictures, and the next launch tries again.
                .onFailure { Log.w(TAG, "Bundled pictures could not be installed", it) }
        }
    }

    fun setAutoUpdateDictionary(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoUpdateDictionary(enabled) }
    }

    /** Manual "check now" from the installed dictionaries page. */
    fun checkForDictionaryUpdates() {
        runDictionaryUpdate(manual = true)
    }

    /** The last result is news only while its page is open; a running check keeps its status. */
    fun clearDictionaryUpdateStatus() {
        if (!dictionaryUpdateStatus.isRunning) dictionaryUpdateStatus = DictionaryUpdateStatus.Idle
    }

    fun dismissDictionaryUpdateReport() {
        dictionaryUpdateReport = null
    }

    private fun scheduleAutomaticDictionaryUpdate() {
        viewModelScope.launch {
            // The bundled dictionary always loads first; updates only layer on top of it.
            dictionaryInstallJob?.join()
            lastDictionaryUpdateCheckEpochMs = runCatching { dictionaryUpdater.lastCheckEpochMs() }.getOrNull()
            // Automatic checks are paused for now; users update from the built-in row's button.
            if (!AUTO_DICTIONARY_UPDATES_ENABLED || !settings.value.autoUpdateDictionary) return@launch
            if (runCatching { dictionaryUpdater.isAutoCheckDue() }.getOrDefault(false)) {
                runDictionaryUpdate(manual = false)
            }
        }
    }

    private fun runDictionaryUpdate(manual: Boolean) {
        if (dictionaryUpdateJob?.isActive == true) return
        if (isOfflineDataOperationActive || isImportingOfflineData) {
            if (manual) dictionaryUpdateStatus = DictionaryUpdateStatus.Failed
            return
        }
        isOfflineDataOperationActive = true
        dictionaryUpdateStatus = DictionaryUpdateStatus.Checking
        dictionaryUpdateJob = viewModelScope.launch {
            // Both write to the picture folder.
            dictionaryImagesJob?.join()
            val result = try {
                dictionaryUpdater.checkAndApply { phase ->
                    withContext(Dispatchers.Main) {
                        dictionaryUpdateStatus = when (phase) {
                            DictionaryUpdater.UpdatePhase.Checking -> DictionaryUpdateStatus.Checking
                            DictionaryUpdater.UpdatePhase.Downloading -> DictionaryUpdateStatus.Downloading
                            DictionaryUpdater.UpdatePhase.Applying,
                            DictionaryUpdater.UpdatePhase.Images -> DictionaryUpdateStatus.Applying
                        }
                    }
                }
            } finally {
                isOfflineDataOperationActive = false
            }
            lastDictionaryUpdateCheckEpochMs = runCatching { dictionaryUpdater.lastCheckEpochMs() }.getOrNull()
            result.onSuccess { update ->
                if (update.hasChanges) {
                    lastDictionaryUpdate = update
                    dictionaryUpdateStatus = DictionaryUpdateStatus.Updated
                    dictionaryUpdateReport = update
                    categoryNameById = emptyMap()
                    refreshOfflineTermCount()
                    refreshOfflinePreview()
                    dictionarySource = createDictionarySource()
                } else {
                    dictionaryUpdateStatus = DictionaryUpdateStatus.UpToDate
                }
            }.onFailure { throwable ->
                Log.w(TAG, "Dictionary update failed (manual=$manual)", throwable)
                // Automatic checks fail quietly (e.g. offline); the manual button shows the error.
                dictionaryUpdateStatus = when {
                    !manual -> DictionaryUpdateStatus.Idle
                    throwable is UpdateFeedUnavailableException -> DictionaryUpdateStatus.Unavailable
                    else -> DictionaryUpdateStatus.Failed
                }
            }
        }
    }

    fun setSelectedAnkiDeckName(name: String) {
        viewModelScope.launch { settingsStore.setSelectedAnkiDeckName(name) }
    }

    fun dismissIntroduction() {
        if (settings.value.hasSeenIntroduction || introDismissedThisSession) return
        introDismissedThisSession = true
        viewModelScope.launch {
            runCatching { settingsStore.setHasSeenIntroduction(true) }
                .onFailure { introDismissedThisSession = false }
        }
    }

    fun dismissIntroductionAndOpenSettings() {
        dismissIntroduction()
    }

    fun showIntroductionAgain() {
        introDismissedThisSession = false
        viewModelScope.launch { settingsStore.setHasSeenIntroduction(false) }
    }

    fun refreshOfflineTermCount(waitForBundledInstall: Boolean = false) {
        viewModelScope.launch {
            if (waitForBundledInstall) dictionaryInstallJob?.join()
            loadOfflineTermCount()
        }
    }

    private suspend fun loadOfflineTermCount() {
        val snapshot = runCatching {
            withContext(Dispatchers.IO) {
                val dao = database.yomitanDao()
                val count = dao.countTerms()
                val epoch = dao.getMetaValue("last_import_epoch_ms")?.toLongOrNull()
                val source = dao.getMetaValue("last_import_source")
                Triple(count, epoch, source)
            }
        }
        snapshot.onSuccess { values ->
            offlineTermCount = values.first
            offlineLastImportEpochMs = values.second
            offlineLastImportSource = values.third
        }
        isOfflineDictionaryStateLoaded = true
    }

    /**
     * Search landing: one "word of the day" (same for the whole local day) plus a few
     * random common words. Falls back to every term when no difficulty data exists.
     */
    fun refreshOfflinePreview() {
        viewModelScope.launch { loadOfflinePreview() }
    }

    private suspend fun loadOfflinePreview() {
        val (featured, picks) = withContext<Pair<SearchItem?, List<SearchItem>>>(Dispatchers.IO) {
            val dao = database.yomitanDao()
            var minDifficulty = FEATURED_MIN_DIFFICULTY
            var count = dao.countFeaturedTerms(minDifficulty)
            if (count == 0) {
                minDifficulty = 0
                count = dao.countFeaturedTerms(minDifficulty)
            }
            featuredMinDifficulty = minDifficulty
            if (count == 0) return@withContext null to emptyList()
            val now = System.currentTimeMillis()
            val localDay = (now + TimeZone.getDefault().getOffset(now)) / DAY_MILLIS
            val offset = Math.floorMod(localDay * WORD_OF_DAY_STRIDE, count.toLong()).toInt()
            val featured = dao.loadFeaturedTermAt(minDifficulty, offset)?.toLandingItem()?.let { item ->
                // Full writings carry the per-kanji readings used for furigana.
                val writings = repository.loadWordDetails(item.id).getOrNull()?.word?.writings
                    ?.filter { it.text.isNotBlank() }
                if (writings.isNullOrEmpty()) item else item.copy(writings = writings)
            }
            val picks = dao.loadRandomFeaturedTerms(minDifficulty, featured?.id ?: -1, LANDING_PICK_COUNT)
                .map { it.toLandingItem() }
            featured to picks
        }
        wordOfTheDay = featured
        offlinePreviewItems.clear()
        offlinePreviewItems.addAll(picks)
        // An import that is still running would only find an empty dictionary.
        isLandingLoaded = picks.isNotEmpty() || !isImportingOfflineData
    }

    /** Swaps the landing suggestions for another random set; the word of the day stays. */
    fun shuffleLandingPicks() {
        viewModelScope.launch {
            val picks = withContext(Dispatchers.IO) {
                database.yomitanDao()
                    .loadRandomFeaturedTerms(featuredMinDifficulty, wordOfTheDay?.id ?: -1, LANDING_PICK_COUNT)
                    .map { it.toLandingItem() }
            }
            if (picks.isNotEmpty()) {
                offlinePreviewItems.clear()
                offlinePreviewItems.addAll(picks)
            }
        }
    }

    private fun YomitanTermListRow.toLandingItem() = SearchItem(
        id = id,
        kana = reading,
        writings = listOf(Writing(text = expression)),
        meaningSummary = buildOfflineSearchPreview(glossary),
        difficulty = difficulty
    )

    fun importOfflineDictionaryFromUri(uri: Uri) {
        if (isOfflineDataOperationActive) return
        val archiveName = resolvePickedArchiveName(uri)?.trim().orEmpty()
        if (!archiveName.endsWith(".zip", ignoreCase = true)) {
            offlineImportError = true
            offlineImportStatus = context.getString(R.string.offline_import_invalid_zip)
            return
        }
        isOfflineDataOperationActive = true
        viewModelScope.launch {
            isImportingOfflineData = true
            offlineImportError = false
            offlineImportStatus = null
            offlineImportProgress = 0f
            offlineImportPhase = context.getString(R.string.offline_import_phase_prepare)
            // Both write to the picture folder.
            dictionaryImagesJob?.join()

            val result = runCatching {
                val imported = importFromPickedArchive(uri)
                offlineImportProgress = 1f
                imported
            }

            isImportingOfflineData = false
            isOfflineDataOperationActive = false
            offlineImportPhase = null
            result.onSuccess { importResult ->
                offlineImportError = false
                offlineImportStatus = if (importResult.importedCount > 0 || importResult.installedImages) {
                    null
                } else {
                    context.getString(R.string.offline_import_failure)
                }
                categoryNameById = emptyMap()
                refreshOfflineTermCount()
                registerInstalledDictionary(uri)
                refreshOfflinePreview()
                // Any PagingSource that loaded during the import may have cached an
                // empty first page. Recreate it now that the new source is committed.
                dictionarySource = createDictionarySource()
                if (settings.value.useOfflineMode) {
                    viewModelScope.launch { ensureCategoriesPreloadedIfNeeded() }
                }
            }.onFailure { throwable ->
                offlineImportError = true
                offlineImportStatus = throwable.toImportFailureMessage(
                    context.getString(R.string.offline_import_failure)
                )
            }
        }
    }

    fun setDictionaryEnabled(dictionaryId: String, enabled: Boolean) {
        if (dictionaryId == BundledDictionaryInstaller.BUNDLED_SOURCE_LABEL) return
        val item = installedDictionaries.firstOrNull { it.id == dictionaryId } ?: return
        val sourceKey = item.sourceKey ?: sourceKeyForPickedArchive(item.fileName.orEmpty())
        installedDictionaryStore.setEnabled(dictionaryId, enabled)
        installedDictionaries = installedDictionaryStore.read()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                database.yomitanDao().enableSource(sourceKey, enabled)
            }
            invalidateSearchAndBrowsePaging()
        }
    }

    fun deleteDictionary(dictionaryId: String) {
        val item = installedDictionaries.firstOrNull { it.id == dictionaryId } ?: return
        val sourceKey = item.sourceKey ?: sourceKeyForPickedArchive(item.fileName.orEmpty())
        installedDictionaryStore.remove(dictionaryId)
        installedDictionaries = installedDictionaryStore.read()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val dao = database.yomitanDao()
                dao.deleteCategoryRefsForSource(sourceKey)
                dao.deleteTermsFtsForSource(sourceKey)
                dao.removeTermsForSource(sourceKey)
            }
            invalidateSearchAndBrowsePaging()
            refreshOfflineTermCount()
        }
    }

    private fun registerInstalledDictionary(uri: Uri) {
        val fileName = resolvePickedArchiveName(uri)?.trim().orEmpty().ifBlank { "Imported Yomitan dictionary" }
        val id = "yomitan-" + fileName.lowercase().hashCode().toUInt().toString(16)
        val record = InstalledDictionaryRecord(
            id = id,
            name = fileName.substringBeforeLast('.').ifBlank { fileName },
            source = "Yomitan ZIP",
            fileName = fileName,
            sourceKey = sourceKeyForPickedArchive(fileName)
        )
        installedDictionaryStore.add(record)
        installedDictionaries = installedDictionaryStore.read()
    }

    private fun requestCategoriesPreload() {
        if (categoryNameById.isNotEmpty()) return
        if (categoriesPreloadJob?.isActive == true) return
        categoriesPreloadJob = viewModelScope.launch {
            repository.loadCategories().onSuccess { response ->
                categoryNameById = response.categories
                    .associate { it.id to it.name.trim() }
                    .filterValues { it.isNotEmpty() }
            }
        }
    }

    private suspend fun ensureCategoriesPreloadedIfNeeded() {
        requestCategoriesPreload()
        categoriesPreloadJob?.join()
    }

    private suspend fun importFromPickedZip(uri: Uri): OfflineImportResult {
        return withContext(Dispatchers.IO) {
            val targetDir = File(context.cacheDir, "picked-import/extracted")
            try {
                if (targetDir.exists()) {
                    targetDir.deleteRecursively()
                }
                targetDir.mkdirs()

                updateOfflineImportProgress(
                    context.getString(R.string.offline_import_phase_index),
                    0.15f
                )
                context.contentResolver.openInputStream(uri)?.use { input ->
                    extractZipStream(input.buffered(), targetDir)
                } ?: error("Unable to read selected zip.")

                expandNestedOfflineArchives(targetDir)
                processPickedImport(targetDir, pickedSourceLabel(uri, PICKED_ZIP_SHINJIKAI_SOURCE))
            } finally {
                if (targetDir.exists()) {
                    targetDir.deleteRecursively()
                }
            }
        }
    }

    private suspend fun importFromPickedArchive(uri: Uri): OfflineImportResult {
        return importFromPickedZip(uri)
    }

    private suspend fun processPickedImport(targetDir: File, sourceLabel: String): OfflineImportResult {
        val payload = findOfflineImportPayload(targetDir)
        val jsonlFile = payload.jsonlFile
        val extractedImagesDir = payload.extractedImagesDir
        val yomitanDirectory = payload.yomitanDirectory

        require(jsonlFile != null || extractedImagesDir != null || yomitanDirectory != null) {
            "Selected archive does not contain dictionary text, Yomitan term banks, or yomitan_images."
        }

        val imageTargetDir = File(context.filesDir, "offline/yomitan_images")
        val stagedImages = if (extractedImagesDir != null) {
            updateOfflineImportProgress(
                context.getString(R.string.offline_import_phase_images),
                0.2f
            )
            stageDirectoryMergedCopy(extractedImagesDir, imageTargetDir)
        } else {
            null
        }

        try {
            val importedCount = if (jsonlFile != null) {
                updateOfflineImportProgress(
                    context.getString(R.string.offline_import_phase_index),
                    0.35f
                )
                rawShinjikaiImporter.importFromJsonLines(
                    jsonlFile = jsonlFile,
                    sourceLabel = sourceLabel
                ).getOrThrow()
            } else if (yomitanDirectory != null) {
                updateOfflineImportProgress(
                    context.getString(R.string.offline_import_phase_index),
                    0.35f
                )
                yomitanImporter.importFromDirectory(
                    directory = yomitanDirectory,
                    sourceLabel = sourceLabel
                ).getOrThrow()
            } else {
                0
            }

            if (stagedImages != null) {
                replaceStagedDirectoryAtomically(stagedImages, imageTargetDir)
                database.yomitanDao().upsertMeta(
                    YomitanMetaEntity(
                        key = OFFLINE_IMAGE_DIR_META_KEY,
                        value = imageTargetDir.absolutePath.replace('\\', '/')
                    )
                )
            }

            return OfflineImportResult(
                importedCount = importedCount,
                installedImages = stagedImages != null
            )
        } finally {
            if (stagedImages?.exists() == true) {
                stagedImages.deleteRecursively()
            }
        }
    }

    private suspend fun updateOfflineImportProgress(
        phase: String,
        progress: Float
    ) {
        withContext(Dispatchers.Main.immediate) {
            offlineImportPhase = phase
            offlineImportProgress = maxOf(offlineImportProgress, progress.coerceIn(0f, 1f))
        }
    }

    private fun resolvePickedArchiveName(uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.lastPathSegment
        }
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && cursor.moveToFirst()) {
                    cursor.getString(nameIndex)
                } else {
                    null
                }
            }
    }

    private fun pickedSourceLabel(uri: Uri, baseLabel: String): String {
        val name = resolvePickedArchiveName(uri).orEmpty().lowercase()
        val suffix = name.ifBlank { uri.toString().lowercase() }.hashCode().toUInt().toString(16)
        return "$baseLabel-$suffix"
    }

    private fun sourceKeyForPickedArchive(fileName: String): String {
        val base = if (fileName.lowercase().endsWith(".tar.xz") || fileName.lowercase().endsWith(".txz")) {
            PICKED_TXZ_SHINJIKAI_SOURCE
        } else {
            PICKED_ZIP_SHINJIKAI_SOURCE
        }
        val suffix = fileName.lowercase().hashCode().toUInt().toString(16)
        return "$base-$suffix"
    }

    private fun expandNestedOfflineArchives(rootDir: File) {
        val expandedArchives = linkedSetOf<String>()
        var passCount = 0
        while (passCount < MAX_NESTED_ARCHIVE_PASSES) {
            var expandedThisPass = false
            passCount += 1

            val archives = rootDir.walkTopDown()
                .filter { file ->
                    file.isFile &&
                        generateSequence(file.parentFile) { it.parentFile }
                            .none { it.name == NESTED_ARCHIVE_DIR_NAME } &&
                        detectOfflineArchiveKind(file.name) != null
                }
                .sortedBy { it.absolutePath.length }
                .toList()

            archives.forEach { archive ->
                val canonicalPath = archive.canonicalPath
                if (!expandedArchives.add(canonicalPath)) return@forEach

                val extractDir = File(archive.parentFile, NESTED_ARCHIVE_DIR_NAME)
                    .resolve(archive.name.replace('.', '_'))
                if (extractDir.exists()) {
                    extractDir.deleteRecursively()
                }
                extractDir.mkdirs()
                extractOfflineArchive(archive, extractDir)
                expandedThisPass = true
            }

            if (!expandedThisPass) break
        }
    }

    private fun Throwable.toImportFailureMessage(defaultMessage: String): String {
        val messages = generateSequence(this) { it.cause }
            .mapNotNull { cause -> cause.message?.trim()?.takeIf { it.isNotEmpty() } }
            .distinct()
            .toList()

        if (messages.isEmpty()) return defaultMessage

        return messages.firstOrNull { message ->
            !message.contains("cannot rollback - no transaction is active", ignoreCase = true)
        } ?: messages.first()
    }

    private fun rememberRecentSearch(term: String) {
        val normalized = term.trim()
        if (normalized.isBlank()) return
        recentSearches.removeAll { it.term.equals(normalized, ignoreCase = true) }
        recentSearches.add(
            0,
            RecentSearchEntry(
                term = normalized,
                searchedAtEpochMs = System.currentTimeMillis()
            )
        )
        while (recentSearches.size > MAX_RECENT_SEARCHES) {
            recentSearches.removeAt(recentSearches.lastIndex)
        }
        val snapshot = recentSearches.toList()
        viewModelScope.launch { recentSearchStore.save(snapshot) }
    }

    fun removeRecentSearch(term: String) {
        val normalized = term.trim()
        if (normalized.isBlank()) return
        if (recentSearches.removeAll { it.term.equals(normalized, ignoreCase = true) }) {
            val snapshot = recentSearches.toList()
            viewModelScope.launch { recentSearchStore.save(snapshot) }
        }
    }

    private fun createDictionarySource(): DictionarySource {
        return LocalYomitanSource(database.yomitanDao())
    }

    private fun takePrefetchedDetails(id: Int): Deferred<Result<WordDetailsResponse>>? {
        return synchronized(detailPrefetches) {
            detailPrefetches.remove(id)
        }
    }

    private fun invalidateSearchAndBrowsePaging() {
        searchRefreshNonce.value = searchRefreshNonce.value + 1
    }

    private companion object {
        private const val MAX_RECENT_SEARCHES = 15
        private const val LIVE_SEARCH_DELAY_MS = 250L
        private const val MAX_NESTED_ARCHIVE_PASSES = 3
        private const val NESTED_ARCHIVE_DIR_NAME = "__offline_import_archives__"
        private const val OFFLINE_CATEGORIES_META_KEY = "categories_json"
        private const val FEATURED_MIN_DIFFICULTY = 4
        private const val LANDING_PICK_COUNT = 3
        /** Time the finished import list gets to turn into the landing page. */
        private const val IMPORT_FINISH_MS = 1_900L
        private const val SHUFFLE_QUEUE_SIZE = 12
        private const val SHUFFLE_QUEUE_LOW_WATER = 4
        private const val SHUFFLE_HISTORY_LIMIT = 300
        private const val SHUFFLE_VISIBLE_BEHIND = 2
        private const val DAY_MILLIS = 86_400_000L
        // Large odd stride so consecutive days land far apart in the term list.
        private const val WORD_OF_DAY_STRIDE = 2_654_435_761L
        private const val PICKED_ZIP_SHINJIKAI_SOURCE = "raw-shinjikai-jp-ar-picked-zip"
        private const val PICKED_TXZ_SHINJIKAI_SOURCE = "raw-shinjikai-jp-ar-picked-tar-xz"
        private const val TAG = "ShinjikaiViewModel"
    }
}

/** Flip to true to bring back automatic dictionary update checks on launch. */
private const val AUTO_DICTIONARY_UPDATES_ENABLED = false
