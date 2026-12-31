package com.shinjikai.dictionary.data

import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class DictionaryUpdateTest {
    @Test
    fun `the Android decoder accepts the checked-in update with its memory limit`() {
        val feed = listOf(File(".."), File("."))
            .map { it.resolve("docs/dictionary-updates") }
            .first { it.isDirectory }
        val manifest = JsonParser.parseString(feed.resolve("manifest.json").readText()).asJsonObject
        val delta = manifest.getAsJsonObject("delta")
        val bytes = feed.resolve(delta.get("file").asString).readBytes()
        val count = openDictionaryDelta(bytes).bufferedReader().useLines { rows ->
            rows.count { it.isNotBlank() }
        }
        assertEquals(delta.get("entryCount").asInt, count)
    }
}
