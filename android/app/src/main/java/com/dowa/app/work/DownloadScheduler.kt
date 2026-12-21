package com.dowa.app.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.dowa.app.data.repo.DownloadRepository
import com.dowa.app.data.settings.SettingsRepository

sealed interface EnqueueResult {
    data class Started(val entryId: Long) : EnqueueResult
    data object AlreadyActive : EnqueueResult
    data object NotConfigured : EnqueueResult
    data object Missing : EnqueueResult
}

/**
 * Dedupe + enqueue. Same URL already active → AlreadyActive (trampoline
 * toasts "Already in queue"). Retry reuses the history row but always gets
 * a FRESH extraction — CDN links expire, so resuming an old URL is pointless.
 */
class DownloadScheduler(
    private val context: Context,
    private val repository: DownloadRepository,
    private val settings: SettingsRepository,
) {

    suspend fun enqueue(url: String): EnqueueResult {
        if (!settings.current().isConfigured) return EnqueueResult.NotConfigured
        if (repository.findActiveByUrl(url) != null) return EnqueueResult.AlreadyActive
        val entryId = repository.createQueued(url)
        enqueueWork(entryId)
        return EnqueueResult.Started(entryId)
    }

    suspend fun retry(entryId: Long): EnqueueResult {
        val entry = repository.get(entryId) ?: return EnqueueResult.Missing
        if (entry.status.isActive) return EnqueueResult.AlreadyActive
        if (!settings.current().isConfigured) return EnqueueResult.NotConfigured
        repository.resetForRetry(entryId)
        enqueueWork(entryId)
        return EnqueueResult.Started(entryId)
    }

    private fun enqueueWork(entryId: Long) {
        val request = OneTimeWorkRequestBuilder<VideoDownloadWorker>()
            .setInputData(workDataOf(VideoDownloadWorker.KEY_ENTRY_ID to entryId))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED) // any network (agreed default)
                    .build(),
            )
            // Android 12 (your A72): expedited when quota allows, otherwise a
            // regular job that the worker promotes via setForeground.
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(VideoDownloadWorker.TAG)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork("dowa-download-$entryId", ExistingWorkPolicy.KEEP, request)
    }
}