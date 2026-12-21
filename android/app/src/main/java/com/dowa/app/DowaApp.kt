package com.dowa.app

import android.app.Application
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.work.Configuration
import com.dowa.app.di.AppContainer
import com.dowa.app.work.Notifications

/**
 * Manual DI container + on-demand WorkManager initialization.
 * The default WorkManager initializer is removed in the manifest so the
 * custom WorkerFactory (with repository/settings/downloader) is used.
 */
class DowaApp : Application(), Configuration.Provider {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannel(this)
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(container.workerFactory)
            .setMinimumLoggingLevel(if (isDebuggable()) Log.DEBUG else Log.INFO)
            .build()

    private fun isDebuggable(): Boolean =
        (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
}