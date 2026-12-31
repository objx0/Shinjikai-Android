package com.shinjikai.dictionary.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

// Room's IN query has no guaranteed order. Preserve ranking, including imported negative IDs.
internal suspend fun YomitanDao.orderedTerms(ids: List<Int>): List<YomitanTermListRow> {
    if (ids.isEmpty()) return emptyList()
    val rows = getByIds(ids).associateBy { it.id }
    return ids.mapNotNull(rows::get)
}

/** Sample without replacement. Fall back to a compact list when almost every ID is excluded. */
internal fun IntArray.sampleIds(limit: Int, exclude: Set<Int>, random: Random = Random.Default): List<Int> {
    if (limit <= 0 || isEmpty()) return emptyList()
    val picked = linkedSetOf<Int>()
    val target = minOf(limit, size)
    repeat(target * 4) {
        val candidate = this[random.nextInt(size)]
        if (candidate !in exclude) picked.add(candidate)
        if (picked.size == target) return picked.toList()
    }
    val rest = filter { it !in exclude && it !in picked }.toMutableList()
    while (rest.isNotEmpty() && picked.size < target) {
        val index = random.nextInt(rest.size)
        picked.add(rest[index])
        rest[index] = rest.last()
        rest.removeAt(rest.lastIndex)
    }
    return picked.toList()
}

/** Scoped to one version of the enabled dictionaries. Only shuffle loads every ID. */
internal class TermSampler(private val dao: YomitanDao) {
    private val lock = Mutex()
    private var all: IntArray? = null
    private var featured: IntArray? = null

    private suspend fun allIds() = all ?: dao.eligibleIds(0).also { all = it }

    suspend fun featuredIds(): IntArray = lock.withLock {
        featured ?: dao.eligibleIds(4).let { if (it.isEmpty()) allIds() else it }.also { featured = it }
    }

    suspend fun sample(count: Int, exclude: Set<Int>, common: Boolean = false): List<YomitanTermListRow> {
        val ids = if (common) featuredIds() else lock.withLock { allIds() }
        return dao.orderedTerms(ids.sampleIds(count, exclude))
    }
}
