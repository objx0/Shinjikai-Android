package com.shinjikai.dictionary.data

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName

internal const val BUNDLE_SOURCE = "bundled-1selxo-shinjikai-jsonl"
internal const val BUNDLE_INDEX_PATH = "bundled_dictionary/index.db.gzip"
internal const val BUNDLE_SIGNATURE_PATH = "bundled_dictionary/signature.txt"

// Shared by the build and Android. Each compressed group is small enough to read on demand.
internal enum class BundlePart(private val folder: String, private val size: Int) {
    Pages("details", 256),
    Words("refs", 128),
    Sentences("sentences", 128),
    Kanjis("kanjis", 128);

    fun path(id: Int) = "bundled_dictionary/$folder/${id / size}.xz"
}

// The numbers below refer to exact serialized values, not word IDs. Two descriptions
// of the same word with different readings or writings must remain distinct.
internal data class BundledPage(
    @SerializedName("Word") val word: WordDetailsWord,
    @SerializedName("SimilarWords") val similar: List<Int>,
    @SerializedName("SentenceSearch") val examples: List<Int>,
    @SerializedName("SentenceMap") val sentences: Map<String, Int>,
    @SerializedName("Homophones") val homophones: List<Int>,
    @SerializedName("Kanjis") val kanjis: List<Int>
)

private val RAW_SHINJIKAI_WHITESPACE_REGEX = Regex("""\s+""")

internal fun Gson.mapRecord(
    record: RawShinjikaiRecord,
    word: WordDetailsWord,
    id: Int,
    sourceLabel: String,
    encodeDetails: (WordDetailsResponse) -> String = { toJson(it) }
): MappedRecord? {
    val normalizedWord = word.copy(
        pictures = word.pictures.orEmpty()
            .mapNotNull(::normalizeStoredPictureElement),
        meanings = word.meanings.map { meaning ->
            meaning.copy(
                pictures = meaning.pictures.mapNotNull(::normalizeStoredPictureElement)
            )
        }
    )
    val expression = normalizedWord.writings.firstOrNull()
        ?.text
        ?.trim()
        .orEmpty()
        .ifBlank { normalizedWord.kana.trim() }
    val reading = normalizedWord.kana.trim().ifBlank { expression }
    if (!hasDictionaryHeadword(expression, reading)) return null

    val categories = record.categories.filter { it.id > 0 && it.name.isNotBlank() }
    val details = WordDetailsResponse(
        word = normalizedWord,
        similarWords = record.similarWords.map {
            WordRef(id = it.id, kana = it.kana, writings = it.writings)
        },
        sentenceSearch = record.sentenceSearch,
        sentenceMap = record.sentenceMap,
        homophones = record.homophones.map {
            WordRef(id = it.id, kana = it.kana, writings = it.writings)
        },
        kanjis = record.kanjis
    )
    return MappedRecord(
        word = normalizedWord,
        categories = categories,
        categoryRefs = categories.map { YomitanTermCategoryEntity(termId = id, categoryId = it.id) },
        entity = YomitanTermEntity(
            id = id,
            expression = expression,
            reading = reading,
            glossary = buildMeaningSummary(normalizedWord.meanings),
            difficulty = normalizedWord.difficulty,
            note = normalizedWord.meanings.firstOrNull()?.note.orEmpty().trim(),
            source = sourceLabel,
            detailsJson = encodeDetails(details),
            jlpt = normalizedWord.jlpt,
            searchText = ArabicSearch.buildSearchText(
                normalizedWord.meanings.map { it.arabic.orEmpty() }
            )
        )
    )
}

private fun buildMeaningSummary(meanings: List<Meaning>): String {
    return meanings
        .asSequence()
        .map { it.arabic.trim() }
        .filter { it.isNotBlank() }
        .take(3)
        .joinToString(separator = " / ")
        .replace(RAW_SHINJIKAI_WHITESPACE_REGEX, " ")
        .trim()
}

internal data class MappedRecord(
    val word: WordDetailsWord,
    val categories: List<CategoryRef>,
    val categoryRefs: List<YomitanTermCategoryEntity>,
    val entity: YomitanTermEntity
)

internal fun hasDictionaryHeadword(expression: String, reading: String): Boolean {
    return expression.isNotBlank() || reading.isNotBlank()
}

internal data class RawShinjikaiRecord(
    @SerializedName("Word") val word: WordDetailsWord? = null,
    @SerializedName("Categories") val categories: List<CategoryRef> = emptyList(),
    @SerializedName("SimilarWords") val similarWords: List<SearchItem> = emptyList(),
    @SerializedName("SentenceSearch") val sentenceSearch: List<SentenceExample> = emptyList(),
    @SerializedName("SentenceMap") val sentenceMap: Map<String, SentenceExample> = emptyMap(),
    @SerializedName("Homophones") val homophones: List<SearchItem> = emptyList(),
    @SerializedName("Kanjis") val kanjis: List<KanjiInfo> = emptyList()
)
