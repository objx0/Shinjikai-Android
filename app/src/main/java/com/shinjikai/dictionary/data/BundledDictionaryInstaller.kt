package com.shinjikai.dictionary.data

import android.content.Context
import com.shinjikai.dictionary.R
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

    companion object {
        const val BUNDLED_SOURCE_LABEL = BUNDLE_SOURCE
        private const val META_BUNDLED_SIGNATURE = "bundled_dictionary_signature"
        private const val META_BUNDLED_VERIFIED = "bundled_dictionary_verified"
    }
}
