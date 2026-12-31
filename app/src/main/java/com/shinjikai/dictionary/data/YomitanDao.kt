package com.shinjikai.dictionary.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface YomitanDao {
    @Query(
        """
        SELECT id, expression, reading, glossary, difficulty FROM yomitan_terms
        WHERE enabled = 1
            AND (expression <> '' OR reading <> '')
            AND (
                expression LIKE '%' || :term || '%'
                OR reading LIKE '%' || :term || '%'
                OR glossary LIKE '%' || :term || '%'
            )
        ORDER BY
            CASE
                WHEN expression = :term THEN 0
                WHEN reading = :term THEN 1
                WHEN expression LIKE :prefix THEN 2
                WHEN reading LIKE :prefix THEN 3
                ELSE 4
            END,
            id ASC
        LIMIT :limit
        """
    )
    suspend fun search(term: String, prefix: String, limit: Int = 80): List<YomitanTermListRow>

    @Query(
        """
        SELECT id, expression, reading, glossary, difficulty FROM yomitan_terms
        WHERE enabled = 1
            AND (expression <> '' OR reading <> '')
            AND (
                expression LIKE '%' || :term || '%'
                OR reading LIKE '%' || :term || '%'
                OR glossary LIKE '%' || :term || '%'
            )
        ORDER BY
            CASE
                WHEN expression = :term THEN 0
                WHEN reading = :term THEN 1
                WHEN expression LIKE :prefix THEN 2
                WHEN reading LIKE :prefix THEN 3
                ELSE 4
            END,
            id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun searchPaged(term: String, prefix: String, limit: Int, offset: Int): List<YomitanTermListRow>

    @Query(
        """
        SELECT t.id, t.expression, t.reading, t.glossary, t.difficulty
        FROM yomitan_terms t
        JOIN yomitan_terms_fts ON t.id = yomitan_terms_fts.rowid
        WHERE yomitan_terms_fts MATCH :matchQuery
            AND t.enabled = 1
            AND (t.expression <> '' OR t.reading <> '')
        LIMIT :limit
        """
    )
    suspend fun searchFts(matchQuery: String, limit: Int = 250): List<YomitanTermListRow>

    @Query(
        """
        SELECT t.id, t.expression, t.reading, t.glossary, t.difficulty, t.jlpt, t.searchText
        FROM yomitan_terms t
        JOIN yomitan_terms_fts ON t.id = yomitan_terms_fts.rowid
        WHERE yomitan_terms_fts MATCH :matchQuery
            AND t.enabled = 1
            AND (t.expression <> '' OR t.reading <> '')
        LIMIT :limit
        """
    )
    suspend fun searchGlossaryFts(matchQuery: String, limit: Int = 2500): List<YomitanArabicSearchRow>

    @Query(
        """
        SELECT id, expression, reading, glossary, difficulty, jlpt, searchText FROM yomitan_terms
        WHERE enabled = 1
            AND (expression <> '' OR reading <> '')
            AND (
                glossary LIKE '%' || :term || '%'
                OR searchText LIKE '%' || :normalizedTerm || '%'
            )
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    suspend fun searchArabic(
        term: String,
        normalizedTerm: String,
        limit: Int = 2500
    ): List<YomitanArabicSearchRow>

    @Query(
        """
        SELECT COUNT(*)
        FROM yomitan_terms
        WHERE enabled = 1
            AND (expression <> '' OR reading <> '')
            AND (
                expression LIKE '%' || :term || '%'
                OR reading LIKE '%' || :term || '%'
                OR glossary LIKE '%' || :term || '%'
            )
        """
    )
    suspend fun countSearchMatches(term: String): Int

    @Query("SELECT * FROM yomitan_terms WHERE id = :id LIMIT 1")
    suspend fun getById(id: Int): YomitanTermEntity?

    @Query("SELECT id, expression, reading, glossary, difficulty FROM yomitan_terms WHERE enabled = 1 AND id IN (:ids)")
    suspend fun getByIds(ids: List<Int>): List<YomitanTermListRow>

    @Query("SELECT * FROM yomitan_terms WHERE TRIM(expression) <> '' OR TRIM(reading) <> ''")
    suspend fun loadAllTerms(): List<YomitanTermEntity>

    @Query(
        """
        SELECT t.id, t.expression, t.reading, t.glossary, t.difficulty
        FROM yomitan_headwords h
        CROSS JOIN yomitan_terms t ON t.id = h.termId
        WHERE h.sortKey >= :lastSortKey
            AND (
                h.sortKey > :lastSortKey
                OR h.expression > :lastExpression
                OR (h.expression = :lastExpression AND h.termId > :lastId)
            )
            AND h.enabled = 1
            AND (h.expression <> '' OR h.reading <> '')
        ORDER BY h.sortKey ASC, h.expression ASC, h.termId ASC
        LIMIT :limit
        """
    )
    suspend fun browseTermsAfter(
        lastSortKey: String,
        lastExpression: String,
        lastId: Int,
        limit: Int
    ): List<YomitanTermListRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategoryRefs(items: List<YomitanTermCategoryEntity>)

    @Query("DELETE FROM yomitan_term_categories")
    suspend fun clearCategoryRefs()

    @Query("DELETE FROM yomitan_term_categories WHERE termId IN (SELECT id FROM yomitan_terms WHERE source = :source)")
    suspend fun deleteCategoryRefsForSource(source: String)

    @Query("DELETE FROM yomitan_terms_fts WHERE rowid IN (SELECT id FROM yomitan_terms WHERE source = :source)")
    suspend fun deleteTermsFtsForSource(source: String)

    @Query("DELETE FROM yomitan_terms WHERE source = :source")
    suspend fun deleteTermsForSource(source: String)

    @Query("SELECT id FROM yomitan_terms WHERE id IN (:ids)")
    suspend fun existingTermIds(ids: List<Int>): List<Int>

    @Query("SELECT id FROM yomitan_terms WHERE source = :source AND id IN (:ids)")
    suspend fun existingTermIdsForSource(ids: List<Int>, source: String): List<Int>

    @Query("DELETE FROM yomitan_term_categories WHERE termId IN (:ids)")
    suspend fun deleteCategoryRefsForTerms(ids: List<Int>)

    @Query("DELETE FROM yomitan_terms_fts WHERE rowid IN (:ids)")
    suspend fun deleteTermsFtsByIds(ids: List<Int>)

    @Query("DELETE FROM yomitan_terms WHERE id IN (:ids)")
    suspend fun deleteTermsByIds(ids: List<Int>)

    @Query("SELECT COALESCE(MIN(id), 0) - 1 FROM yomitan_terms WHERE id < 0")
    suspend fun nextNegativeTermId(): Int

    @Query("UPDATE yomitan_terms SET enabled = :enabled WHERE source = :source")
    suspend fun setSourceEnabled(source: String, enabled: Boolean)

    @Query("SELECT COUNT(*) FROM yomitan_term_categories")
    suspend fun countCategoryRefs(): Int

    @Query(
        """
        SELECT t.id, t.expression, t.reading, t.glossary, t.difficulty
        FROM yomitan_terms t
        INNER JOIN yomitan_term_categories c ON c.termId = t.id
        INNER JOIN yomitan_headwords h ON h.termId = t.id
        WHERE c.categoryId = :categoryId
            AND t.enabled = 1
            AND (t.expression <> '' OR t.reading <> '')
        ORDER BY
            CASE WHEN :sortByKana THEN 0 WHEN t.difficulty BETWEEN 1 AND 5 THEN t.difficulty ELSE 0 END DESC,
            h.sortKey ASC,
            t.expression ASC,
            t.id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun loadCategoryTermsPaged(
        categoryId: Int,
        sortByKana: Boolean,
        limit: Int,
        offset: Int
    ): List<YomitanTermListRow>

    @Query(
        """
        SELECT COUNT(*)
        FROM yomitan_term_categories c
        INNER JOIN yomitan_terms t ON t.id = c.termId
        WHERE c.categoryId = :categoryId
            AND t.enabled = 1
            AND (t.expression <> '' OR t.reading <> '')
        """
    )
    suspend fun countCategoryTerms(categoryId: Int): Int

    /** Writes only the terms table; use [upsertTerms] so the headwords stay in step. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<YomitanTermEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHeadwords(items: List<YomitanHeadwordEntity>)

    @Query("DELETE FROM yomitan_headwords WHERE source = :source")
    suspend fun deleteHeadwordsForSource(source: String)

    @Query("DELETE FROM yomitan_headwords WHERE termId IN (:ids)")
    suspend fun deleteHeadwordsByIds(ids: List<Int>)

    @Query("UPDATE yomitan_headwords SET enabled = :enabled WHERE source = :source")
    suspend fun setHeadwordsEnabled(source: String, enabled: Boolean)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAllFts(items: List<YomitanTermFtsEntity>)

    @Query("SELECT COUNT(*) FROM yomitan_headwords WHERE enabled = 1 AND (expression <> '' OR reading <> '')")
    suspend fun countTerms(): Int

    @Query("SELECT COUNT(*) FROM yomitan_headwords WHERE source = :source")
    suspend fun countTermsBySource(source: String): Int

    @Query("SELECT COUNT(*) FROM yomitan_terms_fts WHERE rowid IN (SELECT id FROM yomitan_terms WHERE source = :source)")
    suspend fun countFtsTermsBySource(source: String): Int

    @Query(
        """
        SELECT id, expression, reading, glossary, difficulty FROM yomitan_terms
        WHERE enabled = 1 AND (expression <> '' OR reading <> '')
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    suspend fun loadPreviewTerms(limit: Int = 6): List<YomitanTermListRow>

    /** Terms eligible for the search landing (word of the day / suggestions). */
    @Query(
        """
        SELECT COUNT(*) FROM yomitan_headwords
        WHERE enabled = 1 AND expression <> '' AND difficulty >= :minDifficulty
        """
    )
    suspend fun countFeaturedTerms(minDifficulty: Int): Int

    @Query(
        """
        SELECT id, expression, reading, glossary, difficulty FROM yomitan_terms
        WHERE id = (
            SELECT termId FROM yomitan_headwords
            WHERE enabled = 1 AND expression <> '' AND difficulty >= :minDifficulty
            ORDER BY termId ASC
            LIMIT 1 OFFSET :offset
        )
        """
    )
    suspend fun loadFeaturedTermAt(minDifficulty: Int, offset: Int): YomitanTermListRow?

    @Query(
        """
        SELECT id, expression, reading, glossary, difficulty FROM yomitan_terms
        WHERE id IN (
            SELECT termId FROM yomitan_headwords
            WHERE enabled = 1 AND expression <> '' AND difficulty >= :minDifficulty AND termId <> :excludeId
            ORDER BY RANDOM()
            LIMIT :limit
        )
        """
    )
    suspend fun loadRandomFeaturedTerms(minDifficulty: Int, excludeId: Int, limit: Int): List<YomitanTermListRow>

    // Sample the compact table once per refill. Imported dictionaries use negative IDs.
    @Query(
        """
        SELECT id, expression, reading, glossary, difficulty FROM yomitan_terms
        WHERE id IN (
            SELECT termId FROM yomitan_headwords
            WHERE enabled = 1 AND (expression <> '' OR reading <> '')
                AND termId NOT IN (:excluded)
            ORDER BY RANDOM() LIMIT :limit
        )
        """
    )
    suspend fun loadRandomTerms(excluded: List<Int>, limit: Int): List<YomitanTermListRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeta(meta: YomitanMetaEntity)

    @Query("SELECT value FROM yomitan_meta WHERE key = :key LIMIT 1")
    suspend fun getMetaValue(key: String): String?

    @Query("DELETE FROM yomitan_meta WHERE key = :key")
    suspend fun deleteMeta(key: String)
}
