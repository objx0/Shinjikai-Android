package com.shinjikai.dictionary.data

private val GLOSSARY_BULLET_PREFIX_REGEX = Regex("""(?m)^\s*[\uD83D\uDD39\u25AA\u2022\u25CF\u25E6]\s*""")
private val SEARCH_PREVIEW_MULTISPACE_REGEX = Regex("""\s{2,}""")

internal fun cleanOfflineGlossaryText(glossary: String): String {
    return glossary
        .replace(GLOSSARY_BULLET_PREFIX_REGEX, "")
        .trim()
}

internal fun buildOfflineSearchPreview(glossary: String): String {
    return cleanOfflineGlossaryText(glossary)
        .replace("\n", " ")
        .replace(SEARCH_PREVIEW_MULTISPACE_REGEX, " ")
        .trim()
}

// A partial romaji syllable should keep the last searchable prefix. Explicit
// submission still searches the entire input (including foreign loanwords).
internal fun liveSearchQuery(value: String): String {
    val query = value.trim()
    if (query.isEmpty() || query.any { it !in 'a'..'z' && it !in 'A'..'Z' && it !in "āīūēōĀĪŪĒŌ -'" }) {
        return query
    }
    // No supported syllable needs more than two pending consonants.
    for (length in query.length downTo maxOf(1, query.length - 2)) {
        val prefix = query.take(length).trimEnd()
        if (RomajiConverter.toHiraganaIfRomaji(prefix) != null) return prefix
    }
    return ""
}
