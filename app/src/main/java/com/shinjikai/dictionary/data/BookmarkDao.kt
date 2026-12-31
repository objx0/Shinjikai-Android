package com.shinjikai.dictionary.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT id, primaryWriting, kana, meaningSummary, createdAt FROM bookmarks ORDER BY createdAt DESC, id DESC")
    suspend fun getAll(): List<BookmarkSummary>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BookmarkEntity)

    @Query("SELECT id, primaryWriting, kana, meaningSummary, createdAt FROM bookmarks ORDER BY createdAt DESC, id DESC")
    fun pagingSource(): PagingSource<Int, BookmarkSummary>

    @Query("SELECT id FROM bookmarks")
    fun observeIds(): Flow<List<Int>>

    @Query("SELECT detailsJson FROM bookmarks WHERE id = :id LIMIT 1")
    suspend fun getDetailsJsonById(id: Int): String?

    @Query("SELECT createdAt FROM bookmarks WHERE id = :id LIMIT 1")
    suspend fun getCreatedAt(id: Int): Long?

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("DELETE FROM bookmarks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Int>)
}
