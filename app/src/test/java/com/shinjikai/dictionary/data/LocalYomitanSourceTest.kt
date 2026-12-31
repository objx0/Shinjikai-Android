package com.shinjikai.dictionary.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalYomitanSourceTest {
    @Test
    fun `arabic search normalizes query and ranks strongest matches first`() = runTest {
        val dao = FakeYomitanDao().apply {
            glossaryFtsResults = listOf(
                arabicTerm(id = 30, expression = "ثالث", glossary = "هذا الايمان راسخ"),
                arabicTerm(id = 10, expression = "أول", glossary = "إيمان"),
                arabicTerm(id = 20, expression = "ثان", glossary = "ايمان قوي")
            )
        }

        val result = LocalYomitanSource(dao).searchWords(term = "إِيمان", page = 0).getOrThrow()

        assertEquals(listOf(10, 20, 30), result.items.map { it.id })
        assertEquals(listOf("glossary:ايمان", "glossary:ايمان*"), dao.glossaryFtsQueries)
        assertEquals(1, result.pageCount)
        assertEquals(3, result.totalCount)
    }

    @Test
    fun `arabic search ranks whitespace bounded matches before embedded substrings`() = runTest {
        val query = "\u062D\u0628"
        val dao = FakeYomitanDao().apply {
            glossaryFtsResults = listOf(
                arabicTerm(id = 2, expression = "embedded", glossary = "\u0633${query}\u0631"),
                arabicTerm(id = 1, expression = "whole", glossary = "\u0641\u064A $query \u0643\u0628\u064A\u0631")
            )
        }

        val result = LocalYomitanSource(dao).searchWords(term = query, page = 0).getOrThrow()

        assertEquals(listOf(1, 2), result.items.map { it.id })
    }

    @Test
    fun `arabic search ranks exact first-meaning phrases and common words like the website`() = runTest {
        // Real entries for "الشرطة": the website lists 警察 first; the app used to put 憲兵 first.
        val dao = FakeYomitanDao().apply {
            glossaryFtsResults = listOf(
                indexed(76907, "憲兵", difficulty = 3, meanings = listOf("الشرطة العسكريّة، {مفرد} شرطي عسكري؛")),
                indexed(76908, "憲兵隊", difficulty = 3, meanings = listOf("الشرطة العسكريّة، قوات الدَّرَك، الحرس الوطني؛")),
                indexed(52719, "思想警察", difficulty = 0, meanings = listOf("الشرطة الفكرية (شرطة متخصصة في الجرائم الفكرية)؛")),
                indexed(19699, "警察署", difficulty = 4, meanings = listOf("مَركز الشُرْطَة، مَخفَر الشرطة")),
                indexed(47790, "警察当局", difficulty = 2, meanings = listOf("السلطات الأمنيّة، الشرطة؛")),
                indexed(
                    1957, "警察", difficulty = 5, jlpt = 4,
                    meanings = listOf(
                        "الشرطة، جهاز الشرطة، الأمن، جهاز الأمن",
                        "({اختصار:no} {警察官:19695}) شُرْطِيّ، ضَابِط شُرْطَة، رَجُل شُرْطَة"
                    )
                ),
                indexed(
                    19695, "警察官", difficulty = 5,
                    meanings = listOf("شُرْطِيّ، ضَابِط شُرْطَة، رَجُل شُرْطَة، (مؤ) شُرطِيّة، (ج) شُرطة، رِجَال الشُرْطَة")
                ),
                indexed(
                    4726, "手入れ", difficulty = 5, jlpt = 2,
                    meanings = listOf("إصلاح، صِيانة (|المنزل|)", "غارة مُفاجئة يقوم بها رجال الشرطة للقبض على مشتبه")
                )
            )
        }

        val result = LocalYomitanSource(dao).searchWords(term = "الشرطة", page = 0).getOrThrow()

        assertEquals(
            listOf(1957, 47790, 19695, 19699, 76907, 76908, 52719, 4726),
            result.items.map { it.id }
        )
    }

    @Test
    fun `japanese search uses ranked fts results and removes duplicates`() = runTest {
        val dao = FakeYomitanDao().apply {
            ftsResults = listOf(
                term(id = 4, expression = "食パン", reading = "しょくぱん", glossary = "خبز"),
                term(id = 2, expression = "食べる", reading = "たべる", glossary = "يأكل"),
                term(id = 3, expression = "食べる", reading = "たべる", glossary = "يأكل"),
                term(id = 1, expression = "食", reading = "しょく", glossary = "أكل")
            )
        }

        val result = LocalYomitanSource(dao).searchWords(term = "食", page = 0).getOrThrow()

        assertEquals(listOf(1, 2, 4), result.items.map { it.id })
        assertEquals("食*", dao.lastFtsQuery)
        assertEquals(3, result.totalCount)
        assertTrue(result.items.none { it.id == 3 })
    }

    @Test
    fun `offline search transliterates romaji queries before matching`() = runTest {
        val dao = FakeYomitanDao().apply {
            ftsResults = listOf(
                term(id = 7, expression = "食べる", reading = "たべる", glossary = "to eat")
            )
        }

        val result = LocalYomitanSource(dao).searchWords(term = "taberu", page = 0).getOrThrow()

        assertEquals(listOf(7), result.items.map { it.id })
        assertTrue(dao.ftsQueries.any { it.contains("たべる*") })
    }

    @Test
    fun `exact match survives the prefix cap and the next page reuses ranking`() = runTest {
        val dao = FakeYomitanDao().apply {
            ftsResults = (1..165).map { term(it, "猫$it", glossary = "قط") }
            exact = listOf(term(10000, "猫", glossary = "قط"))
        }
        val source = LocalYomitanSource(dao)
        assertEquals(10000, source.exactMatches("猫").single().id)
        val first = source.searchWords("猫", 0).getOrThrow()
        val second = source.searchWords("猫", 1).getOrThrow()
        assertEquals(10000, first.items.first().id)
        assertEquals(166, second.totalCount)
        assertEquals(160, (first.items + second.items).map { it.id }.toSet().size)
        assertEquals(1, dao.ftsQueries.size)
        assertEquals(1, dao.exactLookups)
    }

    @Test
    fun `Arabic pages reuse both FTS queries until the search changes`() = runTest {
        val dao = FakeYomitanDao().apply {
            glossaryFtsResults = (1..120).map { arabicTerm(it, "語$it", "كتاب") }
        }
        val source = LocalYomitanSource(dao)
        assertEquals(80, source.searchWords("كتاب", 0).getOrThrow().items.size)
        assertEquals(40, source.searchWords("كتاب", 1).getOrThrow().items.size)
        assertEquals(2, dao.glossaryFtsQueries.size)
        source.searchWords("باب", 0).getOrThrow()
        assertEquals(4, dao.glossaryFtsQueries.size)
    }

    @Test
    fun `category sort and count are cached and SQL return order does not change paging`() = runTest {
        val dao = FakeYomitanDao().apply { categoryOrder = (1..90).reversed().toList().toIntArray() }
        val source = LocalYomitanSource(dao)
        val first = source.loadCategory(9, 0, CategorySort.Commonness).getOrThrow().members
        val second = source.loadCategory(9, 1, CategorySort.Commonness).getOrThrow().members
        assertEquals((90 downTo 1).toList(), (first.items + second.items).map { it.id })
        assertEquals(90, first.totalCount)
        assertEquals(1, dao.categoryLoads)
        assertEquals(1, source.loadCategory(9, 0, CategorySort.Kana).getOrThrow().members.items.first().id)
        assertEquals(2, dao.categoryLoads)
        assertTrue(source.loadCategory(9, 2, CategorySort.Kana).getOrThrow().members.items.isEmpty())
    }

    @Test
    fun `random picks handle imported IDs and short dictionaries without another scan`() = runTest {
        val dao = FakeYomitanDao().apply { categoryOrder = intArrayOf(-5, -1, 1, 7, 11) }
        val sampler = TermSampler(dao)
        assertEquals(setOf(-1, 1, 11), sampler.sample(10, setOf(-5, 7)).map { it.id }.toSet())
        assertEquals(4, sampler.sample(4, emptySet()).map { it.id }.distinct().size)
        assertEquals(1, dao.eligibleLoads)
        assertTrue(intArrayOf(1, 2).sampleIds(4, setOf(1, 2)).isEmpty())
        assertTrue(intArrayOf().sampleIds(3, emptySet()).isEmpty())
    }

    private class FakeYomitanDao : YomitanDao {
        var categoryOrder = intArrayOf()
        var exact = emptyList<YomitanTermListRow>()
        var exactLookups = 0
        var categoryLoads = 0
        var eligibleLoads = 0
        var ftsResults: List<YomitanTermListRow> = emptyList()
        var glossaryFtsResults: List<YomitanArabicSearchRow> = emptyList()
        var directSearchResults: List<YomitanTermListRow> = emptyList()
        var lastFtsQuery: String? = null
        val glossaryFtsQueries = mutableListOf<String>()
        val ftsQueries = mutableListOf<String>()

        override suspend fun search(term: String, prefix: String, limit: Int): List<YomitanTermListRow> = directSearchResults

        override suspend fun searchPaged(term: String, prefix: String, limit: Int, offset: Int): List<YomitanTermListRow> =
            directSearchResults.drop(offset).take(limit)

        override suspend fun searchFts(matchQuery: String, limit: Int): List<YomitanTermListRow> {
            lastFtsQuery = matchQuery
            ftsQueries += matchQuery
            return ftsResults.take(limit)
        }

        override suspend fun searchGlossaryFts(matchQuery: String, limit: Int): List<YomitanArabicSearchRow> {
            glossaryFtsQueries += matchQuery
            return glossaryFtsResults.take(limit)
        }

        override suspend fun searchArabic(term: String, normalizedTerm: String, limit: Int): List<YomitanArabicSearchRow> =
            glossaryFtsResults.take(limit)

        override suspend fun countSearchMatches(term: String): Int = directSearchResults.size

        override suspend fun getById(id: Int): YomitanTermEntity? = null

        override suspend fun getByIds(ids: List<Int>): List<YomitanTermListRow> =
            ids.sorted().map { term(it, "語$it", glossary = "test") }

        override suspend fun loadAllTerms(): List<YomitanTermEntity> = emptyList()

        override suspend fun browseTermsAfter(
            lastSortKey: String,
            lastExpression: String,
            lastId: Int,
            limit: Int
        ): List<YomitanTermListRow> = directSearchResults
            .sortedWith(compareBy({ browseSortKey(it.reading, it.expression) }, { it.expression }, { it.id }))
            .dropWhile { row ->
                val key = browseSortKey(row.reading, row.expression)
                key < lastSortKey ||
                    (key == lastSortKey && row.expression < lastExpression) ||
                    (key == lastSortKey && row.expression == lastExpression && row.id <= lastId)
            }
            .take(limit)

        override suspend fun upsertCategoryRefs(items: List<YomitanTermCategoryEntity>) = Unit

        override suspend fun clearCategoryRefs() = Unit

        override suspend fun deleteCategoryRefsForSource(source: String) = Unit

        override suspend fun deleteTermsFtsForSource(source: String) = Unit

        override suspend fun deleteTermsForSource(source: String) = Unit

        override suspend fun existingTermIds(ids: List<Int>): List<Int> = emptyList()
        override suspend fun existingTermIdsForSource(ids: List<Int>, source: String): List<Int> = emptyList()
        override suspend fun deleteCategoryRefsForTerms(ids: List<Int>) = Unit
        override suspend fun deleteTermsFtsByIds(ids: List<Int>) = Unit
        override suspend fun deleteTermsByIds(ids: List<Int>) = Unit

        override suspend fun nextNegativeTermId(): Int = -1

        override suspend fun setSourceEnabled(source: String, enabled: Boolean) = Unit

        override suspend fun countCategoryRefs(): Int = 0

        override suspend fun categoryIds(categoryId: Int, sortByKana: Boolean): IntArray {
            categoryLoads++
            return if (sortByKana) categoryOrder.reversedArray() else categoryOrder
        }

        override suspend fun exactMatches(candidates: List<String>): List<YomitanTermListRow> {
            exactLookups++
            return exact
        }

        override suspend fun upsertAll(items: List<YomitanTermEntity>) = Unit

        override suspend fun upsertAllFts(items: List<YomitanTermFtsEntity>) = Unit

        override suspend fun upsertHeadwords(items: List<YomitanHeadwordEntity>) = Unit

        override suspend fun deleteHeadwordsForSource(source: String) = Unit

        override suspend fun deleteHeadwordsByIds(ids: List<Int>) = Unit

        override suspend fun setHeadwordsEnabled(source: String, enabled: Boolean) = Unit

        override suspend fun countTerms(): Int = 0

        override suspend fun countTermsBySource(source: String): Int = 0

        override suspend fun countFtsTermsBySource(source: String): Int = 0

        override suspend fun loadPreviewTerms(limit: Int): List<YomitanTermListRow> = emptyList()

        override suspend fun eligibleIds(minimum: Int): IntArray {
            eligibleLoads++
            return categoryOrder
        }

        override suspend fun upsertMeta(meta: YomitanMetaEntity) = Unit

        override suspend fun getMetaValue(key: String): String? = null

        override suspend fun deleteMeta(key: String) = Unit
    }

    private companion object {
        fun arabicTerm(id: Int, expression: String, glossary: String) = YomitanArabicSearchRow(
            id = id,
            expression = expression,
            reading = expression,
            glossary = glossary
        )

        fun indexed(
            id: Int,
            expression: String,
            difficulty: Int,
            jlpt: Int = 0,
            meanings: List<String>
        ) = YomitanArabicSearchRow(
            id = id,
            expression = expression,
            reading = expression,
            glossary = meanings.joinToString(" / "),
            difficulty = difficulty,
            jlpt = jlpt,
            searchText = ArabicSearch.buildSearchText(meanings)
        )

        fun term(
            id: Int,
            expression: String,
            reading: String = expression,
            glossary: String
        ) = YomitanTermListRow(
            id = id,
            expression = expression,
            reading = reading,
            glossary = glossary
        )
    }
}
