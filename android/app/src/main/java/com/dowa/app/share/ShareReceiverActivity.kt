package com.dowa.app.share

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.dowa.app.DowaApp
import com.dowa.app.work.EnqueueResult
import kotlinx.coroutines.launch

/**
 * Zero-UI share trampoline. Translucent theme + no window animation (Part 4)
 * means the user never leaves their feed: extract URL → enqueue → toast →
 * finish(), all before anything is drawn.
 */
class ShareReceiverActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT)
        val url = UrlExtractor.firstUrl(sharedText)
        if (intent?.action != Intent.ACTION_SEND || url == null) {
            if (intent?.action == Intent.ACTION_SEND) {
                toast("Dowa: No link found in the shared text")
            }
            finish()
            return
        }

        val container = (application as DowaApp).container
        lifecycleScope.launch {
            try {
                val settings = container.settings.current()
                if (!settings.isConfigured) {
                    openSetupWithPendingUrl(url)
                } else {
                    when (container.scheduler.enqueue(url)) {
                        is EnqueueResult.Started -> toast("Dowa: Downloading in background…")
                        EnqueueResult.AlreadyActive -> toast("Dowa: Already in queue")
                        EnqueueResult.NotConfigured -> openSetupWithPendingUrl(url)
                        EnqueueResult.Missing -> toast("Dowa: Could not start download")
                    }
                }
            } catch (t: Throwable) {
                toast("Dowa: ${t.message ?: "Could not start download"}")
            } finally {
                finish()
            }
        }
    }

    /**
     * Launches the dashboard via the launcher intent (no compile-time
     * dependency on MainActivity) carrying the pending URL. singleTask
     * launchMode brings any existing instance forward with the extra.
     */
    private fun openSetupWithPendingUrl(url: String) {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        if (launch != null) {
            launch.putExtra(PendingShare.EXTRA_URL, url)
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
            toast("Dowa: Finish setup to start downloading")
        } else {
            toast("Dowa: Open the app to finish setup")
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}