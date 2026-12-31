package com.shinjikai.dictionary.data

import com.google.gson.Gson
import org.tukaani.xz.BasicArrayCache
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZInputStream
import org.tukaani.xz.XZOutputStream
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

private val cache = BasicArrayCache.getInstance()

/** Generate once per bundle, never at app startup. Room validates schema.sql on first open. */
fun main(args: Array<String>) {
    val input = File(args[0])
    val assets = File(args[1])
    val database = File(args[2], "index.db")
    val files = input.listFiles().orEmpty().filter { it.name.matches(Regex("""data_\d+\.jsonl(\.xz|\.gz)?""")) }
        .sortedBy { it.name.substringAfter('_').substringBefore('.').toInt() }
    check(files.isNotEmpty()) { "No dictionary in $input" }
    // Compatible with the v16 install marker, so an app upgrade doesn't replace an existing dictionary.
    val signature = "schema4-" + files.joinToString("|") { "bundled_dictionary/shinjikai_data/${it.name}:${it.length()}" }
    assets.deleteRecursively()
    BundlePart.entries.forEach { assets.resolve(it.path(0)).parentFile.mkdirs() }
    assets.resolve(BUNDLE_SIGNATURE_PATH).writeText(signature)
    database.delete()
    DriverManager.getConnection("jdbc:sqlite:$database").use { db ->
        db.createStatement().use { stmt ->
            stmt.execute("PRAGMA journal_mode=OFF")
            stmt.execute("PRAGMA synchronous=OFF")
            val schema = checkNotNull(RawShinjikaiRecord::class.java.getResourceAsStream("/schema.sql"))
                .bufferedReader().use { it.readText() }.split(';').map { it.trim() }.filter { it.isNotEmpty() }
            val (indices, tables) = schema.partition { it.startsWith("CREATE INDEX") }
            tables.forEach { stmt.execute(it) }
            stmt.execute("CREATE TEMP TABLE pages(id INTEGER PRIMARY KEY, json TEXT NOT NULL)")
            db.autoCommit = false
            val parts = DetailParts(Gson())
            db.populate(files, signature, parts)
            indices.forEach { stmt.execute(it) }
            stmt.execute("INSERT INTO yomitan_terms_fts(rowid,expression,reading,glossary) SELECT id,expression,reading,CASE WHEN searchText='' THEN glossary ELSE searchText END FROM yomitan_terms")
            stmt.execute("INSERT INTO yomitan_terms_fts(yomitan_terms_fts) VALUES('optimize')")
            db.autoCommit = true
            stmt.execute("VACUUM")
            check(stmt.executeQuery("PRAGMA quick_check").use { it.next() && it.getString(1) == "ok" })
            println("Compressing ${database.length()} byte search database")
            GZIPOutputStream(assets.resolve(BUNDLE_INDEX_PATH).outputStream().buffered(), 128 * 1024).use { out ->
                database.inputStream().use { it.copyTo(out) }
            }
            stmt.executeQuery("SELECT id,json FROM pages ORDER BY id").use { rows ->
                val pages = generateSequence {
                    if (rows.next()) rows.getInt(1) to rows.getString(2) else null
                }
                assets.writeGroups(BundlePart.Pages, pages)
            }
            parts.writeTo(assets)
        }
    }
    database.delete()
}


private fun PreparedStatement.insert(vararg values: Any) {
    values.forEachIndexed { index, value -> setObject(index + 1, value) }
    executeUpdate()
}

// Sentences, word references and kanji repeat across thousands of entries.
// Intern complete JSON values, retaining order, duplicates and all fields on expansion.
private class DetailParts(val gson: Gson) {
    private val words = linkedMapOf<String, Int>()
    private val sentences = linkedMapOf<String, Int>()
    private val kanjis = linkedMapOf<String, Int>()

    private fun MutableMap<String, Int>.id(value: Any) = getOrPut(gson.toJson(value)) { size }

    fun encode(page: WordDetailsResponse) = gson.toJson(BundledPage(
        word = page.word,
        similar = page.similarWords.map { words.id(it) },
        examples = page.sentenceSearch.map { sentences.id(it) },
        sentences = page.sentenceMap.orEmpty().mapValues { sentences.id(it.value) },
        homophones = page.homophones.orEmpty().map { words.id(it) },
        kanjis = page.kanjis.orEmpty().map { kanjis.id(it) }
    ))

    fun writeTo(assets: File) {
        for ((part, values) in listOf(BundlePart.Words to words, BundlePart.Sentences to sentences,
                BundlePart.Kanjis to kanjis)) {
            assets.writeGroups(part, values.asSequence().map { (json, id) -> id to json })
        }
    }
}

private fun File.writeGroups(part: BundlePart, entries: Sequence<Pair<Int, String>>) {
    val rows = entries.iterator()
    if (!rows.hasNext()) return
    var row = rows.next()
    val options = LZMA2Options(2).apply { dictSize = 256 * 1024 }
    while (true) {
        val path = part.path(row.first)
        XZOutputStream(resolve(path).outputStream().buffered(), options, cache).bufferedWriter().use { out ->
            do {
                out.write(row.first.toString())
                out.write("\t")
                out.write(row.second)
                out.write("\n")
                if (!rows.hasNext()) return
                row = rows.next()
            } while (part.path(row.first) == path)
        }
    }
}

private fun Connection.populate(files: List<File>, signature: String, parts: DetailParts) {
    val gson = parts.gson
    val categories = linkedMapOf<Int, CategoryRef>()
    val term = prepareStatement("INSERT INTO yomitan_terms VALUES (?,?,?,?,?,?,?,1,NULL,?,?,'')")
    val headword = prepareStatement("INSERT INTO yomitan_headwords VALUES (?,?,?,?,?,?,1)")
    val page = prepareStatement("INSERT INTO pages VALUES (?,?)")
    val category = prepareStatement("INSERT OR IGNORE INTO yomitan_term_categories VALUES (?,?)")
    var count = 0
    for (file in files) {
        val raw = file.inputStream().buffered()
        val stream = when (file.extension) {
            "gz" -> GZIPInputStream(raw)
            "xz" -> XZInputStream(raw)
            else -> raw
        }
        stream.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.isBlank()) continue
                val record = gson.fromJson(line, RawShinjikaiRecord::class.java)
                val word = record.word ?: continue
                if (word.id == 0) continue
                val mapped = gson.mapRecord(record, word, word.id, BUNDLE_SOURCE, parts::encode) ?: continue
                val row = mapped.entity
                term.insert(row.id, row.expression, row.reading, row.glossary, row.difficulty, row.note,
                    row.source, row.jlpt, row.searchText)
                headword.insert(row.id, browseSortKey(row.reading, row.expression), row.expression, row.reading,
                    row.difficulty, row.source)
                page.insert(row.id, checkNotNull(row.detailsJson))
                mapped.categories.forEach {
                    categories.putIfAbsent(it.id, it)
                    category.insert(row.id, it.id)
                }
                count++
            }
        }
        println("${file.name}: $count entries indexed")
    }
    listOf(term, headword, page, category).forEach { it.close() }
    check(count > 0)
    prepareStatement("INSERT INTO yomitan_meta VALUES (?,?)").use { meta ->
        meta.insert("categories_json", gson.toJson(categories.values))
        meta.insert("last_import_source", BUNDLE_SOURCE)
        meta.insert("last_import_count", count.toString())
        meta.insert("bundled_dictionary_signature", signature)
        meta.insert("bundled_dictionary_verified", signature)
        meta.insert("bundled_dictionary_source", BUNDLE_SOURCE)
    }
}
