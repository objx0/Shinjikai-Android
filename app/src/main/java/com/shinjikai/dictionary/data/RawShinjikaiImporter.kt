package com.shinjikai.dictionary.data

import androidx.room.withTransaction
import com.google.gson.Gson
import java.io.File
import java.io.InputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class JsonLineInput(
    val label: String,
    val openStream: () -> InputStream
)

class RawShinjikaiImporter(
    private val database: AppDatabase,
    private val gson: Gson = Gson()
) {
    private val yomitanDao = database.yomitanDao()

    suspend fun importFromJsonLines(
        jsonlFile: File,
        sourceLabel: String = "raw-shinjikai-jsonl"
    ): Result<Int> {
        require(jsonlFile.exists()) { "Offline source file was not found." }
        require(jsonlFile.isFile) { "Offline source path is not a file." }

        return importFromJsonLineStreams(
            sources = listOf(JsonLineInput(jsonlFile.name) { jsonlFile.inputStream() }),
            sourceLabel = sourceLabel
        )
    }

    internal suspend fun importFromJsonLineFiles(
        jsonlFiles: List<File>,
        sourceLabel: String = "raw-shinjikai-jsonl"
    ): Result<Int> {
        require(jsonlFiles.isNotEmpty()) { "Offline source files were not found." }
        jsonlFiles.forEach { file ->
            require(file.exists()) { "Offline source file was not found: ${file.name}" }
            require(file.isFile) { "Offline source path is not a file: ${file.name}" }
        }

        return importFromJsonLineStreams(
            sources = jsonlFiles.map { file -> JsonLineInput(file.name) { file.inputStream() } },
            sourceLabel = sourceLabel
        )
    }

    internal suspend fun importFromJsonLineStreams(
        sources: List<JsonLineInput>,
        sourceLabel: String = "raw-shinjikai-jsonl",
        offlineImageRoot: String? = null
    ): Result<Int> {
        return runCatching {
            withContext(Dispatchers.IO) {
                require(sources.isNotEmpty()) { "Offline source files were not found." }

                AppDatabase.repairOfflineDictionarySchema(database.openHelper.writableDatabase)

                var importedCount = 0
                val categoriesById = linkedMapOf<Int, CategoryRef>()
                val buffer = ArrayList<YomitanTermEntity>(500)
                val categoryBuffer = ArrayList<YomitanTermCategoryEntity>(1000)

                database.withTransaction {
                    replaceSource(sourceLabel)
                    var nextNegativeId = yomitanDao.nextNegativeTermId()

                    sources.forEach { source ->
                        source.openStream().bufferedReader(Charsets.UTF_8).use { reader ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val rawLine = reader.readLine() ?: break
                                val line = rawLine.trim()
                                if (line.isEmpty()) continue

                                val record = gson.fromJson(line, RawShinjikaiRecord::class.java) ?: continue
                                val word = record.word ?: continue
                                val id = if (sourceLabel == BundledDictionaryInstaller.BUNDLED_SOURCE_LABEL) {
                                    word.id
                                } else {
                                    nextNegativeId--
                                }
                                if (id == 0) continue

                                val mapped = gson.mapRecord(record, word, id, sourceLabel) ?: continue
                                mapped.categories.forEach { category ->
                                    categoriesById.putIfAbsent(category.id, category)
                                }
                                categoryBuffer.addAll(mapped.categoryRefs)
                                buffer.add(mapped.entity)
                                importedCount += 1

                                if (buffer.size >= 500) {
                                    flush(buffer, categoryBuffer)
                                }
                            }
                        }
                    }

                    if (buffer.isNotEmpty()) {
                        flush(buffer, categoryBuffer)
                    } else if (categoryBuffer.isNotEmpty()) {
                        yomitanDao.upsertCategoryRefs(categoryBuffer)
                        categoryBuffer.clear()
                    }

                    yomitanDao.upsertMeta(
                        YomitanMetaEntity(
                            key = "categories_json",
                            value = gson.toJson(categoriesById.values.toList())
                        )
                    )
                    yomitanDao.upsertMeta(YomitanMetaEntity(key = "last_import_source", value = sourceLabel))
                    yomitanDao.upsertMeta(YomitanMetaEntity(key = "last_import_count", value = importedCount.toString()))
                    offlineImageRoot?.takeIf { it.isNotBlank() }?.let { imageRoot ->
                        yomitanDao.upsertMeta(
                            YomitanMetaEntity(
                                key = OFFLINE_IMAGE_DIR_META_KEY,
                                value = imageRoot
                            )
                        )
                    }
                    yomitanDao.upsertMeta(
                        YomitanMetaEntity(
                            key = "last_import_epoch_ms",
                            value = System.currentTimeMillis().toString()
                        )
                    )
                }

                importedCount
            }
        }
    }

    /**
     * Adds or replaces entries without touching the rest of [sourceLabel]'s rows. Used by
     * the in-app dictionary updater; entries keep their upstream word id so they line up
     * with the bundled dictionary (bookmarks, history and links keep working).
     */
    internal suspend fun upsertFromJsonLineStream(
        openStream: () -> InputStream,
        sourceLabel: String,
        removedIds: List<Int> = emptyList()
    ): Result<DictionaryUpsertCounts> {
        return runCatching {
            withContext(Dispatchers.IO) {
                AppDatabase.repairOfflineDictionarySchema(database.openHelper.writableDatabase)
                var added = 0
                var updated = 0
                var removed = 0
                val newCategories = linkedMapOf<Int, CategoryRef>()
                val buffer = ArrayList<YomitanTermEntity>(200)
                val categoryBuffer = ArrayList<YomitanTermCategoryEntity>(400)

                suspend fun flushUpserts() {
                    if (buffer.isEmpty()) return
                    val existing = buffer.map { it.id }.chunked(SQL_IN_CHUNK)
                        .flatMap { chunk -> yomitanDao.existingTermIds(chunk) }
                        .toHashSet()
                    // Feeds are cumulative. Do not count every previously added word as an edit.
                    val unchanged = mutableSetOf<Int>()
                    for (row in buffer) {
                        if (row.id !in existing) continue
                        val previous = checkNotNull(yomitanDao.getById(row.id))
                        check(previous.source == sourceLabel) { "Dictionary update conflicts with another source" }
                        if (previous == row) unchanged.add(row.id)
                    }
                    buffer.removeAll { it.id in unchanged }
                    categoryBuffer.removeAll { it.termId in unchanged }
                    if (buffer.isEmpty()) return
                    val replaced = buffer.map { it.id }.filter { it in existing }
                    added += buffer.size - replaced.size
                    updated += replaced.size
                    replaced.chunked(SQL_IN_CHUNK).forEach { chunk ->
                        yomitanDao.deleteCategoryRefsForTerms(chunk)
                        yomitanDao.deleteTermsFtsByIds(chunk)
                    }
                    flush(buffer, categoryBuffer)
                }

                database.withTransaction {
                    openStream().bufferedReader(Charsets.UTF_8).use { reader ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val line = reader.readLine()?.trim() ?: break
                            if (line.isEmpty()) continue
                            val record = gson.fromJson(line, RawShinjikaiRecord::class.java) ?: continue
                            val word = record.word ?: continue
                            if (word.id <= 0) continue
                            val mapped = gson.mapRecord(record, word, word.id, sourceLabel) ?: continue
                            mapped.categories.forEach { newCategories.putIfAbsent(it.id, it) }
                            categoryBuffer.addAll(mapped.categoryRefs)
                            buffer.add(mapped.entity)
                            if (buffer.size >= 200) flushUpserts()
                        }
                    }
                    flushUpserts()

                    removedIds.chunked(SQL_IN_CHUNK).forEach { chunk ->
                        val owned = yomitanDao.existingTermIdsForSource(chunk, sourceLabel)
                        if (owned.isNotEmpty()) {
                            yomitanDao.deleteCategoryRefsForTerms(owned)
                            yomitanDao.deleteTermsFtsByIds(owned)
                            yomitanDao.removeTermsByIds(owned)
                            removed += owned.size
                        }
                    }

                    if (newCategories.isNotEmpty()) {
                        val current = yomitanDao.getMetaValue("categories_json")
                            ?.let { json ->
                                runCatching {
                                    gson.fromJson(json, Array<CategoryRef>::class.java)?.toList()
                                }.getOrNull()
                            }
                            .orEmpty()
                        val merged = linkedMapOf<Int, CategoryRef>()
                        current.forEach { merged[it.id] = it }
                        newCategories.values.forEach { merged.putIfAbsent(it.id, it) }
                        if (merged.size != current.size) {
                            yomitanDao.upsertMeta(
                                YomitanMetaEntity(key = "categories_json", value = gson.toJson(merged.values.toList()))
                            )
                        }
                    }
                }
                DictionaryUpsertCounts(added = added, updated = updated, removed = removed)
            }
        }
    }

    private suspend fun flush(
        buffer: MutableList<YomitanTermEntity>,
        categoryBuffer: MutableList<YomitanTermCategoryEntity>
    ) {
        yomitanDao.upsertTerms(buffer)
        yomitanDao.upsertAllFts(buffer.map { it.toFts() })
        if (categoryBuffer.isNotEmpty()) {
            yomitanDao.upsertCategoryRefs(categoryBuffer)
            categoryBuffer.clear()
        }
        buffer.clear()
    }

    private suspend fun replaceSource(sourceLabel: String) {
        yomitanDao.deleteCategoryRefsForSource(sourceLabel)
        yomitanDao.deleteTermsFtsForSource(sourceLabel)
        yomitanDao.removeTermsForSource(sourceLabel)
    }

    private fun YomitanTermEntity.toFts(): YomitanTermFtsEntity {
        return YomitanTermFtsEntity(
            rowId = id,
            expression = expression,
            reading = reading,
            glossary = searchText.ifBlank { glossary }
        )
    }
}

internal data class DictionaryUpsertCounts(
    val added: Int,
    val updated: Int,
    val removed: Int
)

private const val SQL_IN_CHUNK = 500
