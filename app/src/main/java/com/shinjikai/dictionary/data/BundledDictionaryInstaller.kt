package com.shinjikai.dictionary.data

import android.content.Context
import android.util.Log
import com.shinjikai.dictionary.R
import java.io.File
import java.io.InputStream
import java.io.FilterInputStream
import java.io.SequenceInputStream
import java.util.concurrent.atomic.AtomicLong
import java.util.Collections
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream

data class BundledDictionaryInstallResult(
    val available: Boolean,
    val dictionaryImported: Boolean,
    val importedCount: Int = 0
)

class BundledDictionaryInstaller(
    private val context: Context,
    private val database: AppDatabase,
    private val importer: RawShinjikaiImporter = RawShinjikaiImporter(database)
) {
    fun hasBundledDictionary(): Boolean {
        return findJsonlAssetPaths().isNotEmpty()
    }

    suspend fun installIfNeeded(
        force: Boolean = false,
        onProgress: suspend (phase: String, progress: Float) -> Unit = { _, _ -> },
        onIndexing: (importedCount: Int, progress: Float, preview: ImportPreviewEntry?) -> Unit = { _, _, _ -> }
    ): Result<BundledDictionaryInstallResult> {
        return runCatching {
            withContext(Dispatchers.IO) {
                val jsonlPaths = findJsonlAssetPaths()
                Log.i(TAG, "Bundled dictionary asset chunks found: ${jsonlPaths.size}")
                if (jsonlPaths.isEmpty()) {
                    return@withContext BundledDictionaryInstallResult(
                        available = false,
                        dictionaryImported = false
                    )
                }

                val dao = database.yomitanDao()
                val signature = buildAssetSignature(jsonlPaths, schemaVersion = BUNDLED_DATA_SCHEMA)
                val storedSignature = dao.getMetaValue(META_BUNDLED_SIGNATURE)
                // Counting the search table reads all of it, so a bundle that passed once isn't checked again.
                if (
                    !force &&
                    (storedSignature == null || storedSignature == signature) &&
                    dao.getMetaValue(META_BUNDLED_VERIFIED) == signature &&
                    dao.countTermsBySource(BUNDLED_SOURCE_LABEL) > 0
                ) {
                    return@withContext BundledDictionaryInstallResult(
                        available = true,
                        dictionaryImported = false
                    )
                }

                val existingBundledCount = dao.countTermsBySource(BUNDLED_SOURCE_LABEL)
                var existingBundledFtsCount = runCatching {
                    dao.countFtsTermsBySource(BUNDLED_SOURCE_LABEL)
                }.getOrDefault(0)

                if (!force && existingBundledCount > 0 && existingBundledFtsCount != existingBundledCount) {
                    // The dictionary rows are the durable installed state. If only the derived
                    // search table is incomplete, rebuild it instead of parsing the bundle again.
                    AppDatabase.repairOfflineDictionarySchema(database.openHelper.writableDatabase)
                    existingBundledFtsCount = runCatching {
                        dao.countFtsTermsBySource(BUNDLED_SOURCE_LABEL)
                    }.getOrDefault(0)
                }

                // Null = installed by an older build that predates the signature; keep it.
                val bundleChanged = storedSignature != null && storedSignature != signature

                if (!force && !bundleChanged && existingBundledCount > 0 && existingBundledFtsCount == existingBundledCount) {
                    dao.upsertMeta(YomitanMetaEntity(key = META_BUNDLED_VERIFIED, value = signature))
                    Log.i(TAG, "Bundled dictionary already installed; skipping import.")
                    return@withContext BundledDictionaryInstallResult(
                        available = true,
                        dictionaryImported = false
                    )
                }

                onProgress(context.getString(R.string.offline_import_phase_index), INDEX_PROGRESS_START)
                Log.i(TAG, "Starting bundled dictionary import.")
                val totalBytes = jsonlPaths.sumOf { path -> assetByteLength(path) }.coerceAtLeast(1L)
                val bytesRead = AtomicLong(0L)
                val importedCount = importer.importFromJsonLineStreams(
                    sources = jsonlPaths.map { path ->
                        JsonLineInput(path) { openDictionaryAsset(path, bytesRead) }
                    },
                    sourceLabel = BUNDLED_SOURCE_LABEL,
                    onEntryImported = { count, preview ->
                        val fraction = (bytesRead.get().toFloat() / totalBytes).coerceIn(0f, 1f)
                        onIndexing(count, INDEX_PROGRESS_START + fraction * INDEX_PROGRESS_SPAN, preview)
                    }
                ).getOrThrow()
                Log.i(TAG, "Bundled dictionary import complete. importedCount=$importedCount")

                dao.upsertMeta(YomitanMetaEntity(key = META_BUNDLED_SIGNATURE, value = signature))
                dao.upsertMeta(YomitanMetaEntity(key = META_BUNDLED_VERIFIED, value = signature))
                // A fresh bundle replaced every bundled row, including earlier in-app updates;
                // forget the applied update so the feed is layered on top again.
                dao.deleteMeta(DictionaryUpdater.META_APPLIED_VERSION)
                dao.upsertMeta(YomitanMetaEntity(key = META_BUNDLED_SOURCE, value = BUNDLED_SOURCE_LABEL))
                onProgress(context.getString(R.string.offline_import_phase_ready), 1f)

                BundledDictionaryInstallResult(
                    available = true,
                    dictionaryImported = true,
                    importedCount = importedCount
                )
            }
        }
    }

    /**
     * Unpacks the bundled pictures. Takes longer than the words, so it runs after them in the background:
     * search works meanwhile and entries simply have no pictures yet. An interrupted run starts over on
     * the next launch. Returns whether anything was unpacked.
     */
    suspend fun installImagesIfNeeded(): Result<Boolean> {
        return runCatching {
            withContext(Dispatchers.IO) {
                val installed = installBundledImagesIfNeeded(findImageArchiveAssetPaths())
                val root = installed?.root ?: findImageAssetRoot()
                val dao = database.yomitanDao()
                // Set only once the files exist, so entries never point at missing pictures.
                if (root != null && dao.getMetaValue(OFFLINE_IMAGE_DIR_META_KEY) != root) {
                    dao.upsertMeta(YomitanMetaEntity(key = OFFLINE_IMAGE_DIR_META_KEY, value = root))
                }
                installed?.installed == true
            }
        }
    }

    private fun findJsonlAssetPaths(): List<String> {
        val listedPaths = DATA_ASSET_DIRS
            .flatMap { dir ->
                context.assets.list(dir)
                    .orEmpty()
                    .filter(::isSupportedJsonLineAsset)
                    .map { fileName -> "$dir/$fileName" }
            }
            .sortedWith(compareBy<String>({ jsonlChunkIndex(it) }, { it }))

        if (listedPaths.isNotEmpty()) return listedPaths

        return DATA_ASSET_DIRS
            .flatMap { dir ->
                (0..MAX_FALLBACK_CHUNK_INDEX).mapNotNull { index ->
                    val path = "$dir/data_$index.jsonl.xz"
                    if (assetExists(path)) path else null
                }
            }
            .sortedWith(compareBy<String>({ jsonlChunkIndex(it) }, { it }))
    }

    private fun findImageArchiveAssetPaths(): List<String> {
        val chunkPaths = IMAGE_ARCHIVE_ASSET_DIRS
            .firstNotNullOfOrNull { dir ->
                context.assets.list(dir)
                    .orEmpty()
                    .filter { fileName -> IMAGE_ARCHIVE_CHUNK_REGEX.matches(fileName) }
                    .map { fileName -> "$dir/$fileName" }
                    .sortedWith(compareBy<String>({ imageArchiveChunkIndex(it) }, { it }))
                    .takeIf { it.isNotEmpty() }
            }
        if (!chunkPaths.isNullOrEmpty()) return chunkPaths

        return IMAGE_ARCHIVE_ASSET_PATHS
            .filter(::assetExists)
            .sorted()
    }

    private fun assetExists(path: String): Boolean {
        return runCatching {
            context.assets.open(path).use { true }
        }.getOrDefault(false)
    }

    private fun openDictionaryAsset(path: String, bytesRead: AtomicLong? = null): InputStream {
        val assetStream = context.assets.open(path)
        val rawStream = (if (bytesRead != null) CountingInputStream(assetStream, bytesRead) else assetStream).buffered()
        return when {
            path.endsWith(".xz", ignoreCase = true) -> XZCompressorInputStream(rawStream)
            path.endsWith(".gz", ignoreCase = true) -> GZIPInputStream(rawStream)
            else -> rawStream
        }
    }

    private fun isSupportedJsonLineAsset(fileName: String): Boolean {
        return fileName.endsWith(".jsonl", ignoreCase = true) ||
            fileName.endsWith(".jsonl.xz", ignoreCase = true) ||
            fileName.endsWith(".jsonl.gz", ignoreCase = true)
    }

    private fun findImageAssetRoot(): String? {
        return IMAGE_ASSET_DIRS.firstOrNull { dir ->
            context.assets.list(dir).orEmpty().isNotEmpty()
        }?.let { dir -> "file:///android_asset/$dir" }
    }

    private suspend fun installBundledImagesIfNeeded(
        imageArchivePaths: List<String>
    ): InstalledImageRoot? {
        if (imageArchivePaths.isEmpty()) return null

        val dao = database.yomitanDao()
        val signature = buildAssetSignature(imageArchivePaths)
        val existingSignature = dao.getMetaValue(META_BUNDLED_IMAGE_SIGNATURE)
        val targetRoot = File(context.filesDir, "offline")
        val targetImageDir = File(targetRoot, "yomitan_images")
        val targetRootPath = targetRoot.canonicalPath
        val targetImagePath = targetImageDir.canonicalPath
        require(targetImagePath.startsWith(targetRootPath)) {
            "Refusing to install bundled images outside app storage."
        }

        if (existingSignature == signature && targetImageDir.exists() && targetImageDir.list().orEmpty().isNotEmpty()) {
            return InstalledImageRoot(
                root = targetImageDir.absolutePath.replace('\\', '/'),
                installed = false
            )
        }

        val stagingRoot = File(context.filesDir, "offline-image-staging")
        try {
            if (stagingRoot.exists()) {
                stagingRoot.deleteRecursively()
            }
            stagingRoot.mkdirs()
            openBundledImageArchive(imageArchivePaths).use { input ->
                extractTarXzStream(input, stagingRoot)
            }
            val stagingImageDir = File(stagingRoot, "yomitan_images")
            require(stagingImageDir.isDirectory && stagingImageDir.walkTopDown().any(File::isFile)) {
                "Bundled image archive did not contain yomitan_images."
            }
            val mergedStagingImageDir = stageDirectoryMergedCopy(stagingImageDir, targetImageDir)
            stagingImageDir.deleteRecursively()
            replaceStagedDirectoryAtomically(mergedStagingImageDir, targetImageDir)
        } finally {
            if (stagingRoot.exists()) {
                stagingRoot.deleteRecursively()
            }
        }
        dao.upsertMeta(YomitanMetaEntity(key = META_BUNDLED_IMAGE_SIGNATURE, value = signature))
        return InstalledImageRoot(
            root = targetImageDir.absolutePath.replace('\\', '/'),
            installed = true
        )
    }

    private fun buildAssetSignature(
        assetPaths: List<String>,
        schemaVersion: Int? = null
    ): String {
        val schemaPrefix = schemaVersion?.let { "schema$it-" }.orEmpty()
        return "$schemaPrefix${assetPaths.joinToString("|") { path -> "$path:${assetByteLength(path)}" }}"
    }

    private fun openBundledImageArchive(assetPaths: List<String>): InputStream {
        val streams = assetPaths.map { path ->
            context.assets.open(path).buffered()
        }
        return SequenceInputStream(Collections.enumeration(streams))
    }

    private fun assetByteLength(path: String): Long {
        return runCatching {
            context.assets.openFd(path).use { descriptor -> descriptor.length }
        }.getOrElse {
            context.assets.open(path).use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                }
                total
            }
        }
    }

    private fun jsonlChunkIndex(path: String): Int {
        return DATA_CHUNK_REGEX
            .find(path)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?: Int.MAX_VALUE
    }

    private fun imageArchiveChunkIndex(path: String): Int {
        return IMAGE_ARCHIVE_CHUNK_REGEX
            .find(path.substringAfterLast('/'))
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?: Int.MAX_VALUE
    }

    companion object {
        private const val TAG = "BundledDictionary"
        // 3: adds jlpt + normalized Arabic search text used for Arabic result ranking.
        // 4: website-matched Arabic search text format.
        private const val BUNDLED_DATA_SCHEMA = 4
        const val BUNDLED_SOURCE_LABEL = "bundled-1selxo-shinjikai-jsonl"

        private const val MAX_FALLBACK_CHUNK_INDEX = 99
        private const val META_BUNDLED_SIGNATURE = "bundled_dictionary_signature"
        private const val META_BUNDLED_VERIFIED = "bundled_dictionary_verified"
        private const val META_BUNDLED_IMAGE_SIGNATURE = "bundled_dictionary_image_signature"
        private const val META_BUNDLED_SOURCE = "bundled_dictionary_source"
        private val DATA_ASSET_DIRS = listOf(
            "bundled_dictionary/shinjikai_data",
            "bundled_dictionary/raw/shinjikai_data"
        )
        private val IMAGE_ASSET_DIRS = listOf(
            "bundled_dictionary/yomitan_images",
            "bundled_dictionary/raw/yomitan_images"
        )
        private val IMAGE_ARCHIVE_ASSET_DIRS = listOf(
            "bundled_dictionary",
            "bundled_dictionary/raw"
        )
        private val IMAGE_ARCHIVE_ASSET_PATHS = listOf(
            "bundled_dictionary/yomitan_images.tar.xz",
            "bundled_dictionary/raw/yomitan_images.tar.xz"
        )
        private val DATA_CHUNK_REGEX =
            Regex("""data_(\d+)\.jsonl(?:\.(?:xz|gz))?$""", RegexOption.IGNORE_CASE)
        private val IMAGE_ARCHIVE_CHUNK_REGEX =
            Regex("""yomitan_images\.part(\d+)\.tar\.xz$""", RegexOption.IGNORE_CASE)
    }
}

private data class InstalledImageRoot(
    val root: String,
    val installed: Boolean
)

private const val INDEX_PROGRESS_START = 0.01f
private const val INDEX_PROGRESS_SPAN = 0.98f

private class CountingInputStream(
    input: InputStream,
    private val counter: AtomicLong
) : FilterInputStream(input) {
    override fun read(): Int {
        val value = super.read()
        if (value >= 0) counter.incrementAndGet()
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = super.read(b, off, len)
        if (count > 0) counter.addAndGet(count.toLong())
        return count
    }

    override fun skip(n: Long): Long {
        val skipped = super.skip(n)
        if (skipped > 0) counter.addAndGet(skipped)
        return skipped
    }
}
