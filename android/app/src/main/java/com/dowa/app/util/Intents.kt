package com.dowa.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

object Intents {

    fun viewVideo(uri: Uri): Intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "video/mp4")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** false → no player available; caller shows a toast (Part 7). */
    fun openVideo(context: Context, uriString: String): Boolean =
        runCatching { context.startActivity(viewVideo(Uri.parse(uriString))) }.isSuccess

    /** ColorOS/Oppo: ask the system to exempt Dowa from battery optimization. */
    fun requestBatteryExemption(context: Context): Intent =
        Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        )

    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)
}