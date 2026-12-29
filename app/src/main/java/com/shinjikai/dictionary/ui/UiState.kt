package com.shinjikai.dictionary.ui

import com.shinjikai.dictionary.data.DictionaryUpdateResult

import com.shinjikai.dictionary.data.AppSettings
import com.shinjikai.dictionary.data.BookmarkItem
import com.shinjikai.dictionary.data.ImportPreviewEntry
import com.shinjikai.dictionary.data.RecentSearchEntry
import com.shinjikai.dictionary.data.SearchItem
import com.shinjikai.dictionary.data.WordDetailsResponse

data class InstalledDictionaryUiItem(
    val id: String,
    val name: String,
    val source: String,
    val fileName: String? = null,
    val sourceKey: String? = null,
    val isBuiltIn: Boolean = false,
    val enabled: Boolean = true
)

data class SearchUiState(
    val term: String = "",
    val activeCategoryId: Int? = null,
    val activeCategoryName: String? = null,
    val resultMode: ResultMode = ResultMode.None,
    val recentSearches: List<RecentSearchEntry> = emptyList(),
    val offlinePreviewItems: List<SearchItem> = emptyList(),
    /** False until the landing words were read once; the page shows placeholders meanwhile. */
    val isLandingLoaded: Boolean = false,
    /** The words are in and the import list is turning into the landing page. */
    val isImportFinishing: Boolean = false,
    val wordOfTheDay: SearchItem? = null,
    val isWordOfTheDayBookmarked: Boolean = false,
    val isImportingOfflineData: Boolean = false,
    val offlineImportError: Boolean = false,
    val offlineImportStatus: String? = null,
    val offlineImportPhase: String? = null,
    val offlineImportProgress: Float = 0f,
    val offlineIndexedCount: Int = 0,
    val offlineImportPreview: ImportPreviewEntry? = null,
    val offlineTermCount: Int = 0,
    val isOfflineDictionaryStateLoaded: Boolean = false
)

data class DetailUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val details: WordDetailsResponse? = null,
    val selectedItem: SearchItem? = null,
    val isBookmarked: Boolean = false,
    val categoryNameById: Map<Int, String> = emptyMap(),
    val isImportingOfflineData: Boolean = false,
    val offlineImportPhase: String? = null
)

data class BookmarksUiState(
    val items: List<BookmarkItem> = emptyList(),
    val isEditMode: Boolean = false,
    val selectedIds: Set<Int> = emptySet(),
    val pendingDeletionIds: Set<Int>? = null,
    val useOfflineMode: Boolean = false,
    val activeCategoryId: Int? = null
)

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val showIntroduction: Boolean = true,
    val isImportingOfflineData: Boolean = false,
    val offlineImportError: Boolean = false,
    val offlineImportProgress: Float = 0f,
    val offlineImportPhase: String? = null,
    val offlineImportStatus: String? = null,
    val offlineLastImportEpochMs: Long? = null,
    val offlineTermCount: Int = 0,
    val isOfflineDictionaryStateLoaded: Boolean = false,
    val offlineLastImportSource: String? = null,
    val installedDictionaries: List<InstalledDictionaryUiItem> = emptyList(),
    val dictionaryUpdateStatus: DictionaryUpdateStatus = DictionaryUpdateStatus.Idle,
    val lastDictionaryUpdateCheckEpochMs: Long? = null,
    val lastDictionaryUpdate: DictionaryUpdateResult? = null
)

enum class DictionaryUpdateStatus {
    Idle, Checking, Downloading, Applying, UpToDate, Updated, Unavailable, Failed;

    val isRunning: Boolean
        get() = this == Checking || this == Downloading || this == Applying
}
