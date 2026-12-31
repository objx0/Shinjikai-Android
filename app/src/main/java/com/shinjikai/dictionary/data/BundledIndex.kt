package com.shinjikai.dictionary.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.gson.Gson
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import org.tukaani.xz.BasicArrayCache
import org.tukaani.xz.XZInputStream

internal fun Context.openBundledIndex(): InputStream =
    GZIPInputStream(assets.open(BUNDLE_INDEX_PATH), 128 * 1024).buffered(128 * 1024)

/** Cache individual decompressed groups across words. The bound includes two bytes per char. */
internal class BundledDetailReader(private val open: (String) -> InputStream) {
    private val gson = Gson()
    private val groups = LinkedHashMap<String, String>(32, .75f, true)
    private var cachedChars = 0

    private fun group(path: String): String {
        synchronized(groups) { groups[path]?.let { return it } }
        val data = open(path).buffered().use { input ->
            XZInputStream(input, BasicArrayCache.getInstance()).bufferedReader().use { "\n" + it.readText() }
        }
        synchronized(groups) {
            groups[path]?.let { return it }
            if (data.length <= MAX_CHARS) {
                val iterator = groups.entries.iterator()
                while (cachedChars + data.length > MAX_CHARS && iterator.hasNext()) {
                    cachedChars -= iterator.next().value.length
                    iterator.remove()
                }
                groups[path] = data
                cachedChars += data.length
            }
        }
        return data
    }

    private inline fun <reified T> readParts(part: BundlePart, keys: List<Int>): Map<Int, T> {
        val result = HashMap<Int, T>(keys.size)
        for ((path, ids) in keys.distinct().groupBy(part::path)) {
            val content = group(path)
            for (key in ids) {
                val prefix = "\n$key\t"
                val offset = content.indexOf(prefix)
                check(offset >= 0) { "Missing reference $key in $path" }
                val start = offset + prefix.length
                result[key] = gson.fromJson(content.substring(start, content.indexOf('\n', start)), T::class.java)
            }
        }
        return result
    }

    private fun page(id: Int) = readParts<BundledPage>(BundlePart.Pages, listOf(id)).getValue(id)

    fun word(id: Int): WordDetailsWord = page(id).word

    fun details(id: Int): WordDetailsResponse {
        val page = page(id)
        val words = readParts<WordRef>(BundlePart.Words, page.similar + page.homophones)
        val sentences = readParts<SentenceExample>(BundlePart.Sentences, page.examples + page.sentences.values)
        val kanjis = readParts<KanjiInfo>(BundlePart.Kanjis, page.kanjis)
        return WordDetailsResponse(
            word = page.word,
            similarWords = page.similar.map(words::getValue),
            sentenceSearch = page.examples.map(sentences::getValue),
            sentenceMap = page.sentences.mapValues { sentences.getValue(it.value) },
            homophones = page.homophones.map(words::getValue),
            kanjis = page.kanjis.map(kanjis::getValue)
        )
    }

    private companion object {
        const val MAX_CHARS = 2 * 1024 * 1024
    }
}

/**
 * Room copies the index directly on a fresh install. For a changed bundle or a repair,
 * replace only bundled rows, keeping user dictionaries, bookmarks and image metadata.
 */
internal suspend fun AppDatabase.replaceBundledIndex(context: Context, signature: String): Int {
    val temp = File.createTempFile("dictionary-", ".db", context.cacheDir)
    try {
        context.openBundledIndex().use { input ->
            temp.outputStream().use { input.copyTo(it, 128 * 1024) }
        }
        return SQLiteDatabase.openDatabase(temp.path, null, SQLiteDatabase.OPEN_READONLY).use { seed ->
            val meta = seed.rawQuery("SELECT key,value FROM yomitan_meta", null).use { cursor ->
                buildMap { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1)) }
            }
            check(meta["bundled_dictionary_signature"] == signature)
            val count = meta.getValue("last_import_count").toInt()
            withTransaction {
                val dao = yomitanDao()
                dao.deleteCategoryRefsForSource(BUNDLE_SOURCE)
                dao.deleteTermsFtsForSource(BUNDLE_SOURCE)
                dao.removeTermsForSource(BUNDLE_SOURCE)
                val db = openHelper.writableDatabase
                for (table in listOf("yomitan_terms", "yomitan_headwords", "yomitan_term_categories")) {
                    db.copyRows(seed, table)
                }
                db.execSQL(
                    """INSERT INTO yomitan_terms_fts(rowid, expression, reading, glossary)
                       SELECT id, expression, reading, CASE WHEN searchText = '' THEN glossary ELSE searchText END
                       FROM yomitan_terms WHERE source = ?""",
                    arrayOf(BUNDLE_SOURCE)
                )
                check(dao.countTermsBySource(BUNDLE_SOURCE) == count && count > 0)
                meta.forEach { (key, value) -> dao.upsertMeta(YomitanMetaEntity(key, value)) }
                dao.deleteMeta(DictionaryUpdater.META_APPLIED_VERSION)
                dao.upsertMeta(YomitanMetaEntity("last_import_epoch_ms", System.currentTimeMillis().toString()))
                count
            }
        }
    } finally {
        temp.delete()
    }
}

// Column order varies across older Room migrations. Never replace a conflicting imported ID.
private suspend fun SupportSQLiteDatabase.copyRows(seed: SQLiteDatabase, table: String) {
    seed.rawQuery("SELECT * FROM $table", null).use { rows ->
        val names = rows.columnNames.joinToString()
        val params = rows.columnNames.joinToString { "?" }
        compileStatement("INSERT INTO $table ($names) VALUES ($params)").use { insert ->
            while (rows.moveToNext()) {
                coroutineContext.ensureActive()
                for (i in 0 until rows.columnCount) {
                    when (rows.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> insert.bindNull(i + 1)
                        Cursor.FIELD_TYPE_INTEGER -> insert.bindLong(i + 1, rows.getLong(i))
                        else -> insert.bindString(i + 1, rows.getString(i))
                    }
                }
                insert.executeInsert()
            }
        }
    }
}
