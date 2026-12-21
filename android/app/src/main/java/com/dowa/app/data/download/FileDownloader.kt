package com.dowa.app.data.download

import android.content.Context
import android.net.Uri
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Typed HTTP failure so the worker can decide on the force_proxy fallback. */
class HttpStatusException(val code: Int, message: String) : IOException(message)

/**
 * Streams bytes straight from the network into the SAF document — no double
 * disk writes. Cancellation-aware: cancelling the coroutine cancels the
 * OkHttp call immediately, even mid-connect.
 */
class FileDownloader(
    private val context: Context,
    private val client: OkHttpClient,
) {

    suspend fun download(
        url: String,
        headers: Map<String, String>,
        targetUri: Uri,
        expectedSizeBytes: Long?,
        onProgress: suspend (bytesWritten: Long, totalBytes: Long?) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()
        val call = client.newCall(request)
        val cancelHandle = coroutineContext.job.invokeOnCompletion { call.cancel() }

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw HttpStatusException(response.code, "Download failed: HTTP ${response.code}")
                }
                val body = response.body ?: throw IOException("Empty response body.")
                val total = expectedSizeBytes ?: body.contentLength().takeIf { it > 0 }

                val output = context.contentResolver.openOutputStream(targetUri, "w")
                    ?: throw IOException("Cannot open output file — SAF permission lost?")

                output.use { stream ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var written = 0L
                        var lastEmit = 0L
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            stream.write(buffer, 0, read)
                            written += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 300) {
                                lastEmit = now
                                onProgress(written, total)
                            }
                        }
                        stream.flush()
                        onProgress(written, total)
                        written
                    }
                }
            }
        } finally {
            cancelHandle.dispose()
            call.cancel()
        }
    }
}