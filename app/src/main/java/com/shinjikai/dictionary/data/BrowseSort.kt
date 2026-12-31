package com.shinjikai.dictionary.data

import java.text.Normalizer

// Keep the full reading for ordering, folding katakana and half-width kana.
// Group small and voiced initials with the corresponding kana button.
internal fun browseSortKey(reading: String, expression: String): String {
    val text = Normalizer.normalize(reading.ifBlank { expression }.trim(), Normalizer.Form.NFKC)
    return buildString(text.length + 1) {
        for (c in text) {
            val kana = if (c in 'ァ'..'ヶ') c - ('ァ' - 'ぁ') else c
            if (isEmpty()) append(browseKanaOf(kana.toString()) ?: '\uFFFF')
            append(kana)
        }
        if (isEmpty()) append('\uFFFF')
    }
}

internal fun browseStartKey(kana: Char): String = kana.toString()

internal fun browseKanaOf(sortKey: String): Char? = when (val c = sortKey.firstOrNull() ?: '\u0000') {
    'ぁ', 'ぃ', 'ぅ', 'ぇ', 'ぉ', 'っ', 'ゃ', 'ゅ', 'ょ', 'ゎ' -> c + 1
    'が', 'ぎ', 'ぐ', 'げ', 'ご', 'ざ', 'じ', 'ず', 'ぜ', 'ぞ',
    'だ', 'ぢ', 'づ', 'で', 'ど', 'ば', 'び', 'ぶ', 'べ', 'ぼ' -> c - 1
    'ぱ', 'ぴ', 'ぷ', 'ぺ', 'ぽ' -> c - 2
    'ゔ' -> 'う'
    'ゕ' -> 'か'
    'ゖ' -> 'け'
    'ゐ' -> 'い'
    'ゑ' -> 'え'
    in 'あ'..'ん' -> c
    else -> null
}
