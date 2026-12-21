package com.dowa.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dowa.app.data.model.DownloadMode
import com.dowa.app.data.model.Platform

enum class DownloadStatus {
    QUEUED, EXTRACTING, DOWNLOADING, COMPLETED, FAILED;

    val isActive: Boolean
        get() = this == QUEUED || this == EXTRACTING || this == DOWNLOADING
}

@Entity(
    tableName = "downloads",
    indices = [Index("sourceUrl"), Index("status")],
)
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceUrl: String,
    val title: String = "",
    val filename: String = "",
    val platform: Platform = Platform.GENERIC,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val mode: DownloadMode? = null,
    /** SAF document URI of the finished file — used by Open / completion tap. */
    val fileUri: String? = null,
    val thumbnail: String? = null,
    val sizeBytes: Long? = null,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
)