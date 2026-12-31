package com.shinjikai.dictionary.data

// All callers write both tables in the same Room transaction.
internal suspend fun YomitanDao.upsertTerms(items: List<YomitanTermEntity>) {
    upsertAll(items)
    upsertHeadwords(items.map {
        YomitanHeadwordEntity(
            termId = it.id,
            sortKey = browseSortKey(it.reading, it.expression),
            expression = it.expression,
            reading = it.reading,
            difficulty = it.difficulty,
            source = it.source,
            enabled = it.enabled
        )
    })
}

internal suspend fun YomitanDao.removeTermsForSource(source: String) {
    deleteHeadwordsForSource(source)
    deleteTermsForSource(source)
}

internal suspend fun YomitanDao.removeTermsByIds(ids: List<Int>) {
    deleteHeadwordsByIds(ids)
    deleteTermsByIds(ids)
}

internal suspend fun YomitanDao.enableSource(source: String, enabled: Boolean) {
    setSourceEnabled(source, enabled)
    setHeadwordsEnabled(source, enabled)
}
