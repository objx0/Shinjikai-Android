package com.shinjikai.dictionary.data

import android.content.Context
import com.google.gson.JsonElement
import com.google.gson.JsonPrimitive
import java.io.File

private const val PICTURE_ROOT = "file:///android_asset/bundled_dictionary/pictures/"

/** The lookup table is read on the IO dispatcher the first time a word actually has pictures. */
internal class BundledPictures(context: Context) {
    private val assets = context.applicationContext.assets
    private val locations by lazy {
        assets.open("bundled_dictionary/pictures.tsv").bufferedReader().useLines { lines ->
            lines.associate { it.substringBefore('\t') to it.substringAfter('\t') }
        }
    }

    fun resolve(page: WordDetailsResponse, imageRoot: String?): WordDetailsResponse {
        if (page.word.pictures.isNullOrEmpty() && page.word.meanings.all { it.pictures.isEmpty() }) return page
        fun resolvePicture(picture: JsonElement): JsonElement? {
            val ref = extractPictureReference(picture) ?: return normalizeStoredPictureElement(picture)
            // Older saved pages can already contain the absolute bundled asset URL.
            // Look up the original name again so a newer local copy still takes priority.
            val logicalRef = if (ref.startsWith(PICTURE_ROOT + "p_")) {
                ref.removePrefix(PICTURE_ROOT + "p_")
            } else ref
            val path = resolveOfflineImagePath(logicalRef, imageRoot ?: PICTURE_ROOT)
            val name = path.substringAfterLast('/')
            // Imported images and updates take priority, even for a bundled filename.
            val local = when {
                path.startsWith(PICTURE_ROOT) -> null
                path.startsWith("file:///") -> File(path.removePrefix("file://"))
                path.startsWith("/") -> File(path)
                else -> null
            }
            val stored = when {
                local?.isFile == true -> path
                else -> locations[name]?.let { PICTURE_ROOT + it } ?: return resolveStoredPictureElement(picture, imageRoot)
            }
            val description = extractPictureDescription(picture)
            return if (description.isNullOrBlank()) JsonPrimitive(stored) else com.google.gson.JsonObject().apply {
                addProperty("Filename", stored)
                addProperty("Description", description)
            }
        }
        return page.copy(word = page.word.copy(
            pictures = page.word.pictures.orEmpty().mapNotNull(::resolvePicture),
            meanings = page.word.meanings.map { meaning ->
                if (meaning.pictures.isEmpty()) meaning
                else meaning.copy(pictures = meaning.pictures.mapNotNull(::resolvePicture))
            }
        ))
    }
}
