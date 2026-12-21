package com.dowa.app.data.repo

import com.dowa.app.data.api.ApiClient
import com.dowa.app.data.db.DownloadDao
import com.dowa.app.data.db.DownloadEntity
import com.dowa.app.data.db.DownloadStatus
import com.dowa.app.data.model.ExtractRequest
import com.dowa.app.data.model.ExtractResponse
import com.dowa.app.data.model.HealthResponse
import com.dowa.app.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow

/**
 * Single source of truth for history + extraction. WorkManager scheduling
 * lives in the work layer (Part 6); this class stays Android-framework-light
 * so the ViewModel and worker share exactly the same operations.
 */
class DownloadRepository(
    private val dao: DownloadDao,
    private val settings: SettingsRepository,
) {

    val history: Flow<List<DownloadEntity>> = dao.observeAll()

    suspend fun findActiveByUrl(url: String): DownloadEntity? = dao.findActiveByUrl(url)

    suspend fun createQueued(url: String): Long = dao.insert(DownloadEntity(sourceUrl = url))

    suspend fun get(id: Long): DownloadEntity? = dao.getById(id)

    suspend fun setStatus(id: Long, status: DownloadStatus) = dao.setStatus(id, status)

    suspend fun applyMetadata(id: Long, response: ExtractResponse) = dao.applyMetadata(
        id = id,
        title = response.title,
        filename = response.filename,
        platform = response.platform,
        thumbnail = response.thumbnail,
        mode = response.mode,
        sizeBytes = response.sizeBytes,
    )

    suspend fun markCompleted(id: Long, fileUri: String, sizeBytes: Long) =
        dao.markCompleted(id, fileUri, sizeBytes, System.currentTimeMillis())

    suspend fun markFailed(id: Long, error: String) =
        dao.markFailed(id, error, System.currentTimeMillis())

    suspend fun resetForRetry(id: Long) = dao.resetForRetry(id)

    suspend fun delete(id: Long) = dao.deleteById(id)

    suspend fun clearCompleted() = dao.clearCompleted()

    /** Calls POST /extract with the user's current server/key/quality. */
    suspend fun extract(url: String, forceProxy: Boolean = false): ExtractResponse {
        val current = settings.current()
        val api = ApiClient.createApi(current.serverUrl, current.apiKey)
        return api.extract(
            ExtractRequest(url = url, preferredQuality = current.quality, forceProxy = forceProxy),
        )
    }

    suspend fun testConnection(): Result<HealthResponse> = runCatching {
        val current = settings.current()
        ApiClient.createApi(current.serverUrl, current.apiKey).health()
    }
}