package com.dowa.app.di

import android.content.Context
import androidx.work.DelegatingWorkerFactory
import androidx.work.WorkerFactory
import com.dowa.app.data.api.ApiClient
import com.dowa.app.data.db.DowaDatabase
import com.dowa.app.data.download.FileDownloader
import com.dowa.app.data.repo.DownloadRepository
import com.dowa.app.data.settings.SettingsRepository
import com.dowa.app.work.DownloadScheduler
import com.dowa.app.work.DowaWorkerFactory

/** App-scoped singletons; no DI framework keeps the APK lean. */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val database = DowaDatabase.get(appContext)

    val settings = SettingsRepository(appContext)
    val repository = DownloadRepository(database.downloadDao(), settings)
    val scheduler = DownloadScheduler(appContext, repository, settings)

    private val fileDownloader = FileDownloader(appContext, ApiClient.downloadClient)

    val workerFactory: WorkerFactory = DelegatingWorkerFactory().apply {
        addFactory(DowaWorkerFactory(repository, settings, fileDownloader))
    }
}