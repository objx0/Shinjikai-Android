package com.shinjikai.dictionary.data

import android.content.Context
import com.shinjikai.dictionary.R
import java.io.File
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class BundledDictionaryInstallResult(
    val available: Boolean,
    val dictionaryImported: Boolean,
    val importedCount: Int = 0
)

class BundledDictionaryInstaller(
    private val context: Context,
    private val database: AppDatabase
) {
    suspend fun installIfNeeded(
        force: Boolean = false,
        onProgress: suspend (phase: String, progress: Float) -> Unit = { _, _ -> }
    ): Result<BundledDictionaryInstallResult> = runCatching {
        withContext(Dispatchers.IO) {
            val signature = context.assets.open(BUNDLE_SIGNATURE_PATH).bufferedReader().use { it.readText() }
            val dao = database.yomitanDao()
            // The first Room read performs the atomic copy, off the UI thread.
            val installed = dao.getMetaValue(META_BUNDLED_SIGNATURE)
            if (!force && (installed == null || installed == signature)) {
                val count = dao.countTermsBySource(BUNDLED_SOURCE_LABEL)
                if (count > 0) {
                    if (dao.getMetaValue(META_BUNDLED_VERIFIED) != signature) {
                        if (dao.countFtsTermsBySource(BUNDLED_SOURCE_LABEL) != count) {
                            AppDatabase.repairOfflineDictionarySchema(database.openHelper.writableDatabase)
                        }
                        check(dao.countFtsTermsBySource(BUNDLED_SOURCE_LABEL) == count)
                        dao.upsertMeta(YomitanMetaEntity(META_BUNDLED_VERIFIED, signature))
                    }
                    if (installed == null) dao.upsertMeta(YomitanMetaEntity(META_BUNDLED_SIGNATURE, signature))
                    if (dao.getMetaValue("last_import_epoch_ms") == null) {
                        dao.upsertMeta(YomitanMetaEntity("last_import_epoch_ms", System.currentTimeMillis().toString()))
                    }
                    return@withContext BundledDictionaryInstallResult(true, false, count)
                }
            }
            onProgress(context.getString(R.string.offline_import_phase_prepare), 0f)
            val count = database.replaceBundledIndex(context, signature)
            onProgress(context.getString(R.string.offline_import_phase_ready), 1f)
            BundledDictionaryInstallResult(true, true, count)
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

    private fun buildAssetSignature(assetPaths: List<String>): String =
        assetPaths.joinToString("|") { path -> "$path:${assetByteLength(path)}" }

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

    private fun imageArchiveChunkIndex(path: String): Int {
        return IMAGE_ARCHIVE_CHUNK_REGEX
            .find(path.substringAfterLast('/'))
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?: Int.MAX_VALUE
    }

    companion object {
        const val BUNDLED_SOURCE_LABEL = BUNDLE_SOURCE
        private const val META_BUNDLED_SIGNATURE = "bundled_dictionary_signature"
        private const val META_BUNDLED_VERIFIED = "bundled_dictionary_verified"
        private const val META_BUNDLED_IMAGE_SIGNATURE = "bundled_dictionary_image_signature"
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
        private val IMAGE_ARCHIVE_CHUNK_REGEX =
            Regex("""yomitan_images\.part(\d+)\.tar\.xz$""", RegexOption.IGNORE_CASE)
    }
}

private data class InstalledImageRoot(
    val root: String,
    val installed: Boolean
)
