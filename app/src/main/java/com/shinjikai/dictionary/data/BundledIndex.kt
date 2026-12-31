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

private val bundleGson = Gson()

// Read each touched group once, parsing only the records needed by this page.
private inline fun <reified T> Context.readParts(part: BundlePart, keys: List<Int>): Map<Int, T> {
    val result = HashMap<Int, T>(keys.size)
    for ((path, group) in keys.groupBy(part::path)) {
        val needed = group.toMutableSet()
        val stream = XZInputStream(assets.open(path).buffered(), BasicArrayCache.getInstance())
        stream.bufferedReader().useLines { lines ->
            for (line in lines) {
                val tab = line.indexOf('\t')
                val key = line.substring(0, tab).toInt()
                if (needed.remove(key)) {
                    result[key] = bundleGson.fromJson(line.substring(tab + 1), T::class.java)
                    if (needed.isEmpty()) break
                }
            }
        }
        check(needed.isEmpty()) { "Missing dictionary references in $path" }
    }
    return result
}

/** The full pages stay compressed in the APK and load on the detail loader's IO dispatcher. */
internal fun Context.readBundledDetails(id: Int): WordDetailsResponse {
    val page = readParts<BundledPage>(BundlePart.Pages, listOf(id)).getValue(id)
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
