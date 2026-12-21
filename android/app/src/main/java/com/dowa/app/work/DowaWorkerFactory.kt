package com.dowa.app.work

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.dowa.app.data.download.FileDownloader
import com.dowa.app.data.repo.DownloadRepository
import com.dowa.app.data.settings.SettingsRepository

class DowaWorkerFactory(
    private val repository: DownloadRepository,
    private val settings: SettingsRepository,
    private val fileDownloader: FileDownloader,
) : WorkerFactory() {

    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? =
        if (workerClassName == VideoDownloadWorker::class.java.name) {
            VideoDownloadWorker(appContext, workerParameters, repository, settings, fileDownloader)
        } else {
            null // let the delegating factory fall back for anything else
        }
}