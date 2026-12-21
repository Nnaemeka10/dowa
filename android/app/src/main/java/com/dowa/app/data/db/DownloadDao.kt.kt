package com.dowa.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.dowa.app.data.model.DownloadMode
import com.dowa.app.data.model.Platform
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getById(id: Long): DownloadEntity?

    /** Dedupe: same URL already queued/extracting/downloading → don't enqueue twice. */
    @Query(
        "SELECT * FROM downloads WHERE sourceUrl = :url " +
                "AND status IN ('QUEUED','EXTRACTING','DOWNLOADING') LIMIT 1",
    )
    suspend fun findActiveByUrl(url: String): DownloadEntity?

    @Insert
    suspend fun insert(entity: DownloadEntity): Long

    @Update
    suspend fun update(entity: DownloadEntity)

    @Query("UPDATE downloads SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: DownloadStatus)

    @Query(
        "UPDATE downloads SET title = :title, filename = :filename, platform = :platform, " +
                "thumbnail = :thumbnail, mode = :mode, sizeBytes = :sizeBytes WHERE id = :id",
    )
    suspend fun applyMetadata(
        id: Long,
        title: String,
        filename: String,
        platform: Platform,
        thumbnail: String?,
        mode: DownloadMode?,
        sizeBytes: Long?,
    )

    @Query(
        "UPDATE downloads SET status = 'COMPLETED', fileUri = :fileUri, " +
                "sizeBytes = :sizeBytes, completedAt = :completedAt, errorMessage = NULL WHERE id = :id",
    )
    suspend fun markCompleted(id: Long, fileUri: String, sizeBytes: Long, completedAt: Long)

    @Query(
        "UPDATE downloads SET status = 'FAILED', errorMessage = :error, " +
                "completedAt = :completedAt WHERE id = :id",
    )
    suspend fun markFailed(id: Long, error: String, completedAt: Long)

    @Query(
        "UPDATE downloads SET status = 'QUEUED', errorMessage = NULL, " +
                "completedAt = NULL, fileUri = NULL WHERE id = :id",
    )
    suspend fun resetForRetry(id: Long)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads WHERE status = 'COMPLETED'")
    suspend fun clearCompleted()
}