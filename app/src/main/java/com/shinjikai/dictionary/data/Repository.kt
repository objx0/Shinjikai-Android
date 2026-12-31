package com.shinjikai.dictionary.data

/** Order of the words on the category screen. Unrated words come last when sorting by commonness. */
enum class CategorySort { Commonness, Kana }

data class WordPreview(val page: WordDetailsResponse, val complete: Boolean = true)

interface DictionarySource {
    suspend fun previewWord(id: Int): Result<WordPreview> = loadWordDetails(id).map { WordPreview(it) }
    suspend fun exactMatches(term: String): List<SearchItem> = emptyList()
    suspend fun searchWords(term: String, page: Int = 0): Result<SearchWordsResponse>
    suspend fun loadWordDetails(id: Int): Result<WordDetailsResponse>
    suspend fun loadCategories(): Result<LoadCategoriesResponse>
    suspend fun loadCategory(
        id: Int,
        page: Int = 0,
        sort: CategorySort = CategorySort.Commonness
    ): Result<LoadCategoryResponse>
}

class ShinjikaiRepository(
    private val source: DictionarySource
) {
    suspend fun previewWord(id: Int) = source.previewWord(id)

    suspend fun exactMatches(term: String) = source.exactMatches(term)

    suspend fun searchWords(term: String, page: Int = 0): Result<SearchWordsResponse> {
        return source.searchWords(term = term, page = page)
    }

    suspend fun loadWordDetails(id: Int): Result<WordDetailsResponse> {
        return source.loadWordDetails(id)
    }

    suspend fun loadCategories(): Result<LoadCategoriesResponse> {
        return source.loadCategories()
    }

    suspend fun loadCategory(
        id: Int,
        page: Int = 0,
        sort: CategorySort = CategorySort.Commonness
    ): Result<LoadCategoryResponse> {
        return source.loadCategory(id = id, page = page, sort = sort)
    }
}
