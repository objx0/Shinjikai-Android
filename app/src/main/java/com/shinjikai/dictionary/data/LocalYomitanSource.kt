package com.shinjikai.dictionary.data

import com.google.gson.Gson
import com.google.gson.JsonArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val SENTENCE_SPLIT_REGEX = Regex("""[\s\u3000,،;；、。.!?！？()\[\]{}<>\"“”'‘’/\\]+""")
private val FTS_TOKEN_RESERVED_CHARS_REGEX = Regex("""[\*\^:\(\)\[\]{}!\\|&<>~]""")
private val JAPANESE_PARTICLES = listOf("から", "まで", "より", "だけ", "ほど", "など", "って", "では", "には", "は", "が", "を", "に", "で", "と", "へ", "も", "や", "か", "の")
private const val DETAIL_CACHE_SIZE = 64
private const val SEARCH_PLAN_CACHE_SIZE = 64
private const val FTS_CANDIDATE_POOL = 1500
private const val ARABIC_WHOLE_WORD_POOL = 5000
private const val ARABIC_PREFIX_POOL = 2500

private data class DetailCacheKey(
    val id: Int,
    val detailsHash: Int,
    val imageRoot: String
)

private data class JapaneseSearchPlan(
    val variantsBySegment: Map<String, List<String>>,
    val searchCandidates: List<String>,
    val ftsQueries: List<String>
) {
    companion object {
        val Empty = JapaneseSearchPlan(
            variantsBySegment = emptyMap(),
            searchCandidates = emptyList(),
            ftsQueries = emptyList()
        )
    }
}

private suspend inline fun <T> runIoCatching(crossinline block: suspend () -> T): Result<T> {
    return try {
        Result.success(withContext(Dispatchers.IO) { block() })
    } catch (throwable: CancellationException) {
        throw throwable
    } catch (throwable: Throwable) {
        Result.failure(throwable)
    }
}

class LocalYomitanSource(
    private val yomitanDao: YomitanDao,
    private val gson: Gson = Gson(),
    private val readBundledDetails: ((Int) -> WordDetailsResponse)? = null,
    private val readBundledWord: ((Int) -> WordDetailsWord)? = null,
    private val resolvePictures: (WordDetailsResponse, String?) -> WordDetailsResponse = { page, root ->
        page.withResolvedOfflineImages(root)
    }
) : DictionarySource {
    private val detailCache = object : LinkedHashMap<DetailCacheKey, WordDetailsResponse>(DETAIL_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<DetailCacheKey, WordDetailsResponse>?): Boolean {
            return size > DETAIL_CACHE_SIZE
        }
    }
    private val searchPlanCache = object : LinkedHashMap<String, JapaneseSearchPlan>(SEARCH_PLAN_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JapaneseSearchPlan>?): Boolean {
            return size > SEARCH_PLAN_CACHE_SIZE
        }
    }
    private val categoriesCacheLock = Any()
    private var cachedCategories: LoadCategoriesResponse? = null

    // A new source is created on every dictionary change. Keep the current ranking
    // only, and at most three compact ID lists across the category back stack.
    @Volatile private var lastRanking: Pair<String, List<YomitanTermListRow>>? = null
    @Volatile private var lastExact: Pair<String, List<YomitanTermListRow>>? = null
    private val categoryLock = Mutex()
    private val categoryOrder = object : LinkedHashMap<Pair<Int, CategorySort>, IntArray>(4, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<Int, CategorySort>, IntArray>?) = size > 3
    }

    private suspend fun exactRows(query: String): List<YomitanTermListRow> {
        lastExact?.takeIf { it.first == query }?.let { return it.second }
        val candidates = buildNormalizedJapaneseQueries(query)
        val rows = yomitanDao.exactMatches(candidates)
            .sortedWith(compareBy<YomitanTermListRow> { rankJapaneseQuery(candidates, it) }.thenBy { it.id })
            .distinctBy { Triple(it.expression, it.reading, it.glossary) }
        lastExact = query to rows
        return rows
    }

    override suspend fun exactMatches(term: String): List<SearchItem> = withContext(Dispatchers.IO) {
        if (term.isBlank() || ArabicSearch.isArabicQuery(term)) return@withContext emptyList()
        exactRows(term.trim()).take(8).map(::toSearchItem)
    }

    private suspend fun rankJapanese(query: String, plan: JapaneseSearchPlan): List<YomitanTermListRow> {
        val limit = (FTS_CANDIDATE_POOL / plan.ftsQueries.size).coerceAtLeast(80)
        val context = currentCoroutineContext()
        // Include indexed exact matches even when they fall outside a large FTS prefix pool.
        val exact = exactRows(query)
        val rows = plan.ftsQueries.flatMap {
            context.ensureActive()
            yomitanDao.searchFts(it, limit)
        }
        // Score once per candidate, not on every comparison made by the sort.
        val ranked = rows.distinctBy { it.id }.map { row ->
            context.ensureActive()
            Triple(row, scoreJapaneseSegmentMatches(plan.variantsBySegment.values, row),
                rankJapaneseQuery(plan.searchCandidates, row))
        }.sortedWith(compareByDescending<Triple<YomitanTermListRow, Int, Int>> { it.second }
            .thenBy { it.third }.thenBy { it.first.id })
        return (exact + ranked.map { it.first }).distinctBy { Triple(it.expression, it.reading, it.glossary) }
    }

    override suspend fun searchWords(term: String, page: Int): Result<SearchWordsResponse> {
        val query = term.trim()
        if (query.isBlank()) return Result.success(SearchWordsResponse(items = emptyList()))
        val pageIndex = page.coerceAtLeast(0)
        val pageSize = 80
        val offset = pageIndex * pageSize
        return runIoCatching {
            val cached = lastRanking?.takeIf { it.first == query }?.second
            val ranked = cached ?: if (ArabicSearch.isArabicQuery(query)) {
                searchArabicRanked(query)
            } else {
                val plan = getJapaneseSearchPlan(query)
                if (plan.ftsQueries.isEmpty()) null else rankJapanese(query, plan)
            }
            currentCoroutineContext().ensureActive()
            val rows: List<YomitanTermListRow>
            val count: Int
            if (ranked != null) {
                if (cached == null) lastRanking = query to ranked
                count = ranked.size
                rows = if (offset in ranked.indices) ranked.subList(offset, minOf(count, offset + pageSize))
                    else emptyList()
            } else {
                rows = yomitanDao.searchPaged(query, "$query%", pageSize, offset)
                    .distinctBy { Triple(it.expression, it.reading, it.glossary) }
                count = yomitanDao.countSearchMatches(query)
            }
            SearchWordsResponse(
                items = rows.map(::toSearchItem), page = pageIndex,
                pageCount = (count + pageSize - 1) / pageSize, totalCount = count
            )
        }
    }

    override suspend fun previewWord(id: Int): Result<WordPreview> {
        val readWord = readBundledWord ?: return super.previewWord(id)
        return runIoCatching {
            val row = yomitanDao.getById(id)
            if (row == null || row.source != BUNDLE_SOURCE || !row.detailsJson.isNullOrBlank()) {
                return@runIoCatching WordPreview(loadWordDetails(id).getOrThrow())
            }
            val root = yomitanDao.getMetaValue(OFFLINE_IMAGE_DIR_META_KEY)
            getCachedDetails(DetailCacheKey(id, 0, root.orEmpty()))?.let {
                return@runIoCatching WordPreview(it)
            }
            WordPreview(resolvePictures(WordDetailsResponse(readWord(id)), root), complete = false)
        }
    }

    override suspend fun loadWordDetails(id: Int): Result<WordDetailsResponse> {
        return runIoCatching {
            val row = yomitanDao.getById(id)
                ?: error("No local entry found for id=$id")
            val imageRoot = yomitanDao.getMetaValue(OFFLINE_IMAGE_DIR_META_KEY)
                ?.takeIf { it.isNotBlank() }
            val cacheKey = DetailCacheKey(
                id = row.id,
                detailsHash = row.detailsJson?.hashCode() ?: 0,
                imageRoot = imageRoot.orEmpty()
            )
            getCachedDetails(cacheKey)?.let { return@runIoCatching it }

            val details = when {
                !row.detailsJson.isNullOrBlank() -> gson.fromJson(row.detailsJson, WordDetailsResponse::class.java)
                row.source == BUNDLE_SOURCE -> readBundledDetails?.invoke(id)
                else -> null
            }
            val response = details?.let { resolvePictures(it, imageRoot).withResolvedSentenceWordLinks() }
                ?: WordDetailsResponse(
                    word = WordDetailsWord(
                        id = row.id,
                        kana = row.reading,
                        writings = listOf(Writing(text = row.expression)),
                        meanings = listOf(
                            Meaning(
                                arabic = cleanOfflineGlossaryText(row.glossary),
                                note = row.note
                            )
                        ),
                        jlpt = 0
                    )
                )
            putCachedDetails(cacheKey, response)
            response
        }
    }

    private suspend fun WordDetailsResponse.withResolvedSentenceWordLinks(): WordDetailsResponse {
        val examples = sentenceMap.orEmpty().values + sentenceSearch
        val linkIds = examples
            .asSequence()
            .flatMap { it.wordLinks.orEmpty().asSequence() }
            .map { it.wordId }
            .filter { it > 0 }
            .distinct()
            .toList()
        if (linkIds.isEmpty()) return this

        val termsById = linkIds.chunked(500).flatMap { yomitanDao.getByIds(it) }.associateBy { it.id }
        fun enrich(example: SentenceExample): SentenceExample {
            val enrichedLinks = example.wordLinks?.map { link ->
                val term = termsById[link.wordId] ?: return@map link
                link.copy(
                    text = link.text.ifBlank { term.expression },
                    kana = link.kana.ifBlank { term.reading }
                )
            }
            return example.copy(wordLinks = enrichedLinks)
        }

        return copy(
            sentenceMap = sentenceMap?.mapValues { (_, example) -> enrich(example) },
            sentenceSearch = sentenceSearch.map(::enrich)
        )
    }

    override suspend fun loadCategories(): Result<LoadCategoriesResponse> {
        return runIoCatching {
            synchronized(categoriesCacheLock) {
                cachedCategories?.let { return@runIoCatching it }
            }
            val categoriesJson = yomitanDao.getMetaValue("categories_json").orEmpty()
            val response = if (categoriesJson.isBlank()) {
                LoadCategoriesResponse()
            } else {
                LoadCategoriesResponse(categories = parseCategoryRefs(categoriesJson))
            }
            synchronized(categoriesCacheLock) {
                cachedCategories = response
            }
            response
        }
    }

    override suspend fun loadCategory(id: Int, page: Int, sort: CategorySort): Result<LoadCategoryResponse> {
        return runIoCatching {
            val categories = loadCategories().getOrThrow().categories
            val category = categories.firstOrNull { it.id == id } ?: CategoryRef(id = id, name = "تصنيف")
            val pageIndex = page.coerceAtLeast(0)
            val pageSize = 80
            val offset = pageIndex * pageSize
            val key = id to sort
            val ids = categoryLock.withLock {
                categoryOrder[key] ?: yomitanDao.categoryIds(id, sort == CategorySort.Kana).also {
                    categoryOrder[key] = it
                }
            }
            val totalCount = ids.size
            val pageCount = (totalCount + pageSize - 1) / pageSize
            val pageRows = if (offset in ids.indices) {
                yomitanDao.orderedTerms(ids.asList().subList(offset, minOf(offset + pageSize, totalCount)))
            } else emptyList()
            LoadCategoryResponse(
                category = category,
                members = SearchWordsResponse(
                    items = pageRows.map(::toSearchItem),
                    page = pageIndex,
                    pageCount = pageCount,
                    totalCount = totalCount
                )
            )
        }
    }

    private fun getCachedDetails(key: DetailCacheKey): WordDetailsResponse? {
        return synchronized(detailCache) { detailCache[key] }
    }

    private fun putCachedDetails(key: DetailCacheKey, details: WordDetailsResponse) {
        synchronized(detailCache) { detailCache[key] = details }
    }

    private fun getJapaneseSearchPlan(query: String): JapaneseSearchPlan {
        synchronized(searchPlanCache) {
            searchPlanCache[query]?.let { return it }
        }

        val normalizedQueries = buildNormalizedJapaneseQueries(query)
        val searchSegments = normalizedQueries.flatMap(::extractSearchSegments).distinct()
        val variantsBySegment = searchSegments.associateWith(::expandJapaneseTokenVariants)
        val searchCandidates = variantsBySegment.values
            .asSequence()
            .flatten()
            .distinct()
            .toList()
        val ftsQueries = variantsBySegment.values
            .mapNotNull(::buildVariantsFtsQuery)
            .distinct()
        val plan = JapaneseSearchPlan(
            variantsBySegment = variantsBySegment,
            searchCandidates = searchCandidates,
            ftsQueries = ftsQueries
        )
        synchronized(searchPlanCache) { searchPlanCache[query] = plan }
        return plan
    }

    private fun toSearchItem(row: YomitanTermListRow): SearchItem {
        return SearchItem(
            id = row.id,
            kana = row.reading,
            writings = listOf(Writing(text = row.expression)),
            meaningSummary = buildOfflineSearchPreview(row.glossary),
            jlpt = 0,
            difficulty = row.difficulty
        )
    }

    /** Ranks Arabic matches the way shinjikai.app does; see [ArabicSearch] for the rules. */
    private suspend fun searchArabicRanked(rawQuery: String): List<YomitanTermListRow> {
        val query = ArabicSearch.Query(rawQuery)
        if (query.isEmpty) return emptyList()

        // Whole-word matches first so the top tiers are never cut off by the prefix pool limit.
        val ftsCandidates = buildList {
            buildArabicFtsQuery(query, prefix = false)?.let {
                addAll(yomitanDao.searchGlossaryFts(it, limit = ARABIC_WHOLE_WORD_POOL))
            }
            buildArabicFtsQuery(query, prefix = true)?.let {
                addAll(yomitanDao.searchGlossaryFts(it, limit = ARABIC_PREFIX_POOL))
            }
        }.distinctBy { it.id }

        val candidates = ftsCandidates.ifEmpty {
            yomitanDao.searchArabic(term = rawQuery.trim(), normalizedTerm = query.normalized)
        }

        val context = currentCoroutineContext()
        return candidates
            .asSequence()
            .mapNotNull { row ->
                context.ensureActive()
                val index = if (row.searchText.isNotBlank()) {
                    ArabicSearch.Index.parse(row.searchText)
                } else {
                    ArabicSearch.indexFromGlossary(row.glossary)
                }
                index.match(query, row.difficulty)?.let { row to it }
            }
            .sortedWith(
                compareBy<Pair<YomitanArabicSearchRow, ArabicSearch.Match>> { it.second.tier }
                    .thenByDescending { (row, match) -> if (match.tier == 0) match.score else row.difficulty }
                    .thenByDescending { it.first.jlpt }
                    .thenBy { it.first.id }
            )
            .map { it.first.toListRow() }
            .distinctBy { row -> "${row.expression}\u0000${row.reading}\u0000${row.glossary}" }
            .toList()
    }

    private fun buildArabicFtsQuery(query: ArabicSearch.Query, prefix: Boolean): String? {
        val suffix = if (prefix) "*" else ""
        val terms = query.tokens.zip(query.looseTokens).mapNotNull { (strict, loose) ->
            val variants = listOf(strict, loose).mapNotNull(::sanitizeFtsToken).distinct()
            when (variants.size) {
                0 -> null
                1 -> "glossary:${variants[0]}$suffix"
                else -> variants.joinToString(" OR ", prefix = "(", postfix = ")") { "glossary:$it$suffix" }
            }
        }.distinct()
        return terms.takeIf { it.isNotEmpty() }?.joinToString(separator = " AND ")
    }

    private fun rankJapaneseQuery(candidates: List<String>, row: YomitanTermListRow): Int {
        if (candidates.isEmpty()) return Int.MAX_VALUE
        candidates.forEachIndexed { index, candidate ->
            val baseRank = index * 10
            when {
                row.expression == candidate -> return baseRank
                row.reading == candidate -> return baseRank + 1
                row.expression.startsWith(candidate) -> return baseRank + 2
                row.reading.startsWith(candidate) -> return baseRank + 3
            }
        }
        return candidates.size * 10 + 4
    }

    private fun buildNormalizedJapaneseQueries(rawQuery: String): List<String> {
        return buildList {
            add(rawQuery)
            RomajiConverter.toHiraganaIfRomaji(rawQuery)
                ?.takeIf { it != rawQuery }
                ?.let(::add)
        }.distinct()
    }

    private fun buildVariantsFtsQuery(variants: List<String>): String? {
        val sanitizedVariants = variants
            .mapNotNull(::sanitizeFtsToken)
            .distinct()

        return when {
            sanitizedVariants.isEmpty() -> null
            sanitizedVariants.size == 1 -> "${sanitizedVariants.first()}*"
            else -> sanitizedVariants.joinToString(
                separator = " OR ",
                prefix = "(",
                postfix = ")"
            ) { "$it*" }
        }
    }

    private fun extractSearchSegments(rawQuery: String): List<String> {
        return rawQuery.trim()
            .split(SENTENCE_SPLIT_REGEX)
            .asSequence()
            .filter { it.isNotBlank() }
            .flatMap { token -> splitJapaneseSentenceToken(token).asSequence() }
            .distinct()
            .toList()
    }

    private fun splitJapaneseSentenceToken(token: String): List<String> {
        if (token.isBlank()) return emptyList()
        if (!token.any(::isJapaneseCharacter)) return listOf(token)

        val parts = mutableListOf<String>()
        var index = 0
        var segmentStart = 0

        while (index < token.length) {
            val particle = JAPANESE_PARTICLES.firstOrNull { candidate ->
                token.startsWith(candidate, index) &&
                    index > segmentStart &&
                    index + candidate.length < token.length &&
                    isJapaneseCharacter(token[index - 1]) &&
                    isJapaneseCharacter(token[index + candidate.length])
            }

            if (particle != null) {
                token.substring(segmentStart, index)
                    .takeIf { it.isNotBlank() }
                    ?.let(parts::add)
                index += particle.length
                segmentStart = index
            } else {
                index += 1
            }
        }

        token.substring(segmentStart)
            .takeIf { it.isNotBlank() }
            ?.let(parts::add)

        return if (parts.isEmpty()) listOf(token) else parts
    }

    private fun expandJapaneseTokenVariants(token: String): List<String> {
        if (token.isBlank()) return emptyList()

        val variants = linkedSetOf<String>()
        variants.addAll(JapaneseDeinflector.generateCandidates(token))

        val trailingKanaLength = token.reversed().takeWhile(::isKana).length
        if (trailingKanaLength in 1 until token.length) {
            val stem = token.dropLast(trailingKanaLength)
            val trailingKana = token.takeLast(trailingKanaLength)
            val trailingVariants = JapaneseDeinflector.generateCandidates(trailingKana)
            if (shouldSearchBareStem(token, stem, trailingKanaLength, trailingVariants)) {
                variants.add(stem)
            }
            variants.addAll(trailingVariants)
            trailingVariants.forEach { variants.add(stem + it) }
        }

        return variants.toList()
    }

    private fun scoreJapaneseSegmentMatches(
        variantsBySegment: Collection<List<String>>,
        row: YomitanTermListRow
    ): Int {
        if (variantsBySegment.isEmpty()) return 0
        return variantsBySegment.sumOf { variants ->
            variants.maxOfOrNull { variant ->
                when {
                    row.expression == variant -> 120
                    row.reading == variant -> 110
                    row.expression.startsWith(variant) -> 80
                    row.reading.startsWith(variant) -> 70
                    row.expression.contains(variant) -> 40
                    row.reading.contains(variant) -> 30
                    else -> 0
                }
            } ?: 0
        }
    }

    private fun sanitizeFtsToken(raw: String): String? {
        val trimmed = raw.trim().trim('"', '\'', '`')
        if (trimmed.isBlank()) return null

        val cleaned = trimmed
            .replace(FTS_TOKEN_RESERVED_CHARS_REGEX, "")
            .trim()

        return cleaned.takeIf { it.isNotBlank() }
    }

    private fun isJapaneseCharacter(ch: Char): Boolean {
        return ch in '\u3040'..'\u30FF' || ch in '\u3400'..'\u9FFF' || ch == '々'
    }

    private fun isKana(ch: Char): Boolean {
        return ch in '\u3040'..'\u30FF'
    }

    private fun shouldSearchBareStem(
        token: String,
        stem: String,
        trailingKanaLength: Int,
        trailingVariants: List<String>
    ): Boolean {
        if (stem.isBlank()) return false
        if (trailingKanaLength < 2) return false
        if (!stem.any { !isKana(it) }) return false
        val trailingKana = token.takeLast(trailingKanaLength)
        return trailingVariants.any { it != trailingKana }
    }

    private fun parseCategoryRefs(raw: String): List<CategoryRef> {
        val array = gson.fromJson(raw, JsonArray::class.java) ?: return emptyList()
        return array.mapNotNull { element ->
            runCatching { gson.fromJson(element, CategoryRef::class.java) }.getOrNull()
        }
    }
}
