package com.shinjikai.dictionary.data

import android.graphics.BitmapFactory
import androidx.room.withTransaction
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BundledAssetsTest {
    @Test fun openSearchPageAndRepair() = runBlocking(Dispatchers.IO) {
        val context = RuntimeEnvironment.getApplication()
        val db = AppDatabase.getInstance(context)
        try {
            val installer = BundledDictionaryInstaller(context, db)
            val seed = installer.installIfNeeded().getOrThrow()
            check(seed.importedCount >= 80_092 && !seed.dictionaryImported)
            val dao = db.yomitanDao()
            var reads = 0
            val pages = BundledDetailReader {
                reads++
                context.assets.open(it)
            }
            val pictures = BundledPictures(context)
            val source = LocalYomitanSource(
                dao, readBundledDetails = pages::details, readBundledWord = pages::word,
                resolvePictures = pictures::resolve
            )

            val preview = source.previewWord(19240).getOrThrow()
            check(!preview.complete && preview.page.word.meanings.size >= 76 && reads == 1)
            check(pages.word(19240) == preview.page.word && reads == 1)
            check(source.loadWordDetails(19240).getOrThrow().word == preview.page.word && reads > 1)
            check(source.exactMatches("neko").first().id == 8229)
            for (query in listOf("猫", "neko", "السعادة")) {
                val id = source.searchWords(query).getOrThrow().items.first().id
                check(source.loadWordDetails(id).getOrThrow().word.id == id)
            }
            val nouns = source.loadCategory(9, 0, CategorySort.Kana).getOrThrow().members
            check(nouns.totalCount >= 53_220)
            val last = source.loadCategory(9, nouns.pageCount - 1, CategorySort.Kana).getOrThrow().members
            check((last.pageCount - 1) * 80 + last.items.size == nouns.totalCount)
            check(TermSampler(dao).sample(12, emptySet()).map { it.id }.distinct().size == 12)

            val saved = BookmarkEntity(72, "預ける", "あずける", "example", detailsJson = "kept")
            db.bookmarkDao().upsert(saved)
            val extra = YomitanTermEntity(-1, "テスト", "てすと", "test", source = "user")
            db.withTransaction { dao.upsertTerms(listOf(extra)) }
            check(installer.installIfNeeded(force = true).getOrThrow().dictionaryImported)
            check(db.bookmarkDao().getDetailsJsonById(72) == saved.detailsJson)
            check(dao.getById(-1) == extra)
            check(dao.countFtsTermsBySource(BUNDLE_SOURCE) == seed.importedCount)
            check(!installer.installIfNeeded().getOrThrow().dictionaryImported)
        } finally {
            db.close()
        }
    }

    @Test fun pictureLoadsFromApkAndLocalUpdatesTakePriority() {
        val context = RuntimeEnvironment.getApplication()
        val raw = BundledDetailReader { context.assets.open(it) }.details(84742)
        val pictures = BundledPictures(context)
        fun firstImage(page: WordDetailsResponse) = (page.word.pictures.orEmpty() +
            page.word.meanings.flatMap { it.pictures }).firstNotNullOf(::extractPictureReference)
        val resolved = pictures.resolve(raw, null)
        val path = firstImage(resolved)
        check(path.startsWith("file:///android_asset/"))
        val bytes = context.assets.open(path.removePrefix("file:///android_asset/")).use { it.readBytes() }
        check(BitmapFactory.decodeByteArray(bytes, 0, bytes.size) != null)
        val dir = File(context.cacheDir, "yomitan_images").apply { mkdirs() }
        val local = File(dir, firstImage(raw).substringAfterLast('/'))
        local.writeBytes(bytes)
        check(firstImage(pictures.resolve(raw, dir.path)) == local.path)
        check(firstImage(pictures.resolve(resolved, dir.path)) == local.path)
        check(local.delete())
        check(firstImage(pictures.resolve(raw, dir.path)) == path)
    }
}
