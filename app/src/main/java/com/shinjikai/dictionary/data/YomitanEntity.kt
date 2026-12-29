package com.shinjikai.dictionary.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "yomitan_terms",
    indices = [
        Index(value = ["expression"]),
        Index(value = ["reading"])
    ]
)
data class YomitanTermEntity(
    @PrimaryKey val id: Int,
    val expression: String,
    val reading: String,
    val glossary: String,
    val difficulty: Int = 0,
    val note: String = "",
    val source: String = "yomitan",
    val enabled: Boolean = true,
    val detailsJson: String? = null,
    val jlpt: Int = 0,
    /** Normalized Arabic phrases used for ranking; see [ArabicSearch.buildSearchText]. */
    val searchText: String = "",
    /** Unused; replaced by [YomitanHeadwordEntity]. Kept because dropping a column rewrites every row. */
    val sortKey: String = ""
)

/**
 * The few short fields that counting, browsing and picking words need. Rows of `yomitan_terms` carry the
 * whole entry as JSON, so scanning that table reads hundreds of MB; this one is a few MB.
 * Written together with the terms; see YomitanTermWrites.kt.
 */
@Entity(
    tableName = "yomitan_headwords",
    indices = [
        Index(value = ["sortKey", "expression", "termId"], name = "index_yomitan_headwords_browse")
    ]
)
data class YomitanHeadwordEntity(
    @PrimaryKey val termId: Int,
    /** Browse order; see [browseSortKey]. */
    val sortKey: String,
    val expression: String,
    val reading: String,
    val difficulty: Int,
    val source: String,
    val enabled: Boolean
)

data class YomitanTermListRow(
    val id: Int,
    val expression: String,
    val reading: String,
    val glossary: String,
    val difficulty: Int = 0
)

/** Row used by Arabic search: carries the fields needed to rank results the way shinjikai.app does. */
data class YomitanArabicSearchRow(
    val id: Int,
    val expression: String,
    val reading: String,
    val glossary: String,
    val difficulty: Int = 0,
    val jlpt: Int = 0,
    val searchText: String = ""
) {
    fun toListRow(): YomitanTermListRow = YomitanTermListRow(
        id = id,
        expression = expression,
        reading = reading,
        glossary = glossary,
        difficulty = difficulty
    )
}

/**
 * The FTS `glossary` column holds the normalized Arabic search text when available
 * (falls back to the raw glossary), so diacritics and letter variants never block a match.
 */
@Fts4
@Entity(tableName = "yomitan_terms_fts")
data class YomitanTermFtsEntity(
    @PrimaryKey
    @ColumnInfo(name = "rowid")
    val rowId: Int,
    val expression: String,
    val reading: String,
    val glossary: String
)

@Entity(tableName = "yomitan_meta")
data class YomitanMetaEntity(
    @PrimaryKey val key: String,
    val value: String
)

@Entity(
    tableName = "yomitan_term_categories",
    primaryKeys = ["termId", "categoryId"],
    indices = [
        Index(value = ["categoryId"]),
        Index(value = ["termId"])
    ]
)
data class YomitanTermCategoryEntity(
    val termId: Int,
    val categoryId: Int
)
