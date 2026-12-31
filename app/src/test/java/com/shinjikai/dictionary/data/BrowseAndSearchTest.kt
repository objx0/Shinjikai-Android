package com.shinjikai.dictionary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseAndSearchTest {
    @Test
    fun `jump includes voiced small and half width kana`() {
        listOf("がくせい" to 'か', "パンダ" to 'は', "ｶﾞﾗｽ" to 'か', "っ" to 'つ', "ヴ" to 'う')
            .forEach { (term, kana) ->
                val key = browseSortKey(term, "")
                assertEquals(kana, browseKanaOf(key))
                assertTrue(key >= browseStartKey(kana))
            }
        assertEquals(browseSortKey("かな", ""), browseSortKey("", "カナ"))
        assertTrue(browseSortKey("ん", "") < browseSortKey("ABC", ""))
    }

    @Test
    fun `typing preserves last full syllable and passes through other scripts`() {
        assertEquals("", liveSearchQuery("f"))
        assertEquals("ne", liveSearchQuery("nek"))
        assertEquals("neko", liveSearchQuery("neko "))
        assertEquals("قط", liveSearchQuery(" قط "))
        assertEquals("猫", liveSearchQuery("猫"))
    }

    @Test
    fun `double n keeps following syllable when appropriate`() {
        assertEquals("こんにちは", RomajiConverter.toHiraganaIfRomaji("konnichiha"))
        assertEquals("しんにょう", RomajiConverter.toHiraganaIfRomaji("shinnyou"))
        assertEquals("しんよう", RomajiConverter.toHiraganaIfRomaji("shin'you"))
        assertEquals("ほん", RomajiConverter.toHiraganaIfRomaji("honn"))
    }
}
