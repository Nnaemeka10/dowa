package com.dowa.app.work

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.dowa.app.data.api.ApiErrorMessages
import com.dowa.app.data.db.DownloadStatus
import com.dowa.app.data.download.FileDownloader
import com.dowa.app.data.download.HttpStatusException
import com.dowa.app.data.model.DownloadMode
import com.dowa.app.data.model.ExtractResponse
import com.dowa.app.data.repo.DownloadRepository
import com.dowa.app.data.settings.SettingsRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Foreground dataSync worker: extract → SAF create → stream with live
 * notification progress → Room status → completion/failure notification.
 * Direct-mode CDN rejections (IP-lock/expiry) fall back to force_proxy.
 */
class VideoDownloadWorker(
    context: Context,
    params: WorkerParameters,
    private val repository: DownloadRepository,
    private val settings: SettingsRepository,
    private val downloader: FileDownloader,
) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo =
        Notifications.progressForegroundInfo(
            applicationContext, entryId(), "Preparing download…", 0L, null,
        )

    override suspend fun doWork(): Result {
        val entryId = inputData.getLong(KEY_ENTRY_ID, -1L)
        if (entryId <= 0L) return Result.failure()
        val entry = repository.get(entryId) ?: return Result.failure()

        val current = settings.current()
        if (!current.isConfigured) {
            failEntry(entryId, entry.title, "Setup incomplete — open Dowa to configure it.")
            return Result.failure()
        }

        var targetFile: DocumentFile? = null
        var title = entry.title.ifBlank { "Video" }

        return try {
            setForeground(
                Notifications.progressForegroundInfo(
                    applicationContext, entryId, "Fetching video link…", 0L, null,
                ),
            )
            repository.setStatus(entryId, DownloadStatus.EXTRACTING)

            var meta = repository.extract(entry.sourceUrl, forceProxy = false)
            repository.applyMetadata(entryId, meta)
            title = meta.title

            val tree = DocumentFile.fromTreeUri(applicationContext, Uri.parse(current.directoryUri!!))
                ?: throw IOException("Download folder unavailable — reselect it in Dowa.")
            if (!tree.canWrite()) {
                throw IOException("No write access to the folder — reselect it in Dowa.")
            }

            targetFile = tree.createFile("video/mp4", meta.filename)
                ?: throw IOException("Could not create a file in the download folder.")

            repository.setStatus(entryId, DownloadStatus.DOWNLOADING)
            setForeground(
                Notifications.progressForegroundInfo(
                    applicationContext, entryId, title, 0L, meta.sizeBytes,
                ),
            )

            val bytes = try {
                stream(meta, targetFile.uri, entryId, title, current.apiKey)
            } catch (rejection: HttpStatusException) {
                val retryable = rejection.code in intArrayOf(401, 403, 404, 410)
                if (meta.mode != DownloadMode.DIRECT || !retryable) throw rejection

                // The CDN rejected the phone (IP-locked or expired link):
                // re-extract with force_proxy and stream through the server.
                targetFile.delete()
                setForeground(
                    Notifications.progressForegroundInfo(
                        applicationContext, entryId, "Retrying via server…", 0L, null,
                    ),
                )
                meta = repository.extract(entry.sourceUrl, forceProxy = true)
                repository.applyMetadata(entryId, meta)
                title = meta.title
                val proxyFile = tree.createFile("video/mp4", meta.filename)
                    ?: throw IOException("Could not create a file in the download folder.")
                targetFile = proxyFile
                stream(meta, proxyFile.uri, entryId, title, current.apiKey)
            }

            repository.markCompleted(entryId, targetFile.uri.toString(), bytes)
            Notifications.notifyCompleted(applicationContext, entryId, title)
            Result.success()
        } catch (cancelled: CancellationException) {
            // Suspend calls are dead in a cancelled coroutine — clean up in NonCancellable.
            withContext(NonCancellable) {
                runCatching { targetFile?.delete() }
                repository.markFailed(entryId, "Cancelled")
            }
            throw cancelled
        } catch (t: Throwable) {
            runCatching { targetFile?.delete() }
            failEntry(entryId, title, ApiErrorMessages.from(t))
            Result.failure()
        }
    }

    private suspend fun stream(
        meta: ExtractResponse,
        target: Uri,
        entryId: Long,
        title: String,
        apiKey: String,
    ): Long {
        // Proxy streams are served by OUR backend → they need the API key.
        val headers = if (meta.mode == DownloadMode.PROXY) {
            meta.requiredHeaders + ("X-API-Key" to apiKey)
        } else {
            meta.requiredHeaders
        }
        return downloader.download(
            url = meta.downloadUrl,
            headers = headers,
            targetUri = target,
            expectedSizeBytes = meta.sizeBytes,
        ) { written, total ->
            setForeground(
                Notifications.progressForegroundInfo(applicationContext, entryId, title, written, total),
            )
        }
    }

    private suspend fun failEntry(id: Long, title: String, message: String) {
        repository.markFailed(id, message)
        Notifications.notifyFailed(applicationContext, id, title, message)
    }

    private fun entryId(): Long = inputData.getLong(KEY_ENTRY_ID, 0L)

    companion object {
        const val KEY_ENTRY_ID = "entry_id"
        const val TAG = "dowa-download"
    }
}