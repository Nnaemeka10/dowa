package com.dowa.app.data.api

import java.io.IOException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException

/** Maps any failure into a short, actionable message for history + notifications. */
object ApiErrorMessages {

    fun from(throwable: Throwable): String = when (throwable) {
        is HttpException -> {
            val parsed = ApiClient.parseErrorBody(
                runCatching { throwable.response()?.errorBody()?.string() }.getOrNull(),
            )
            when (throwable.code()) {
                401 -> "Invalid API key — check Server Settings."
                404 -> parsed?.message?.takeIf { it.isNotBlank() }
                    ?: "Download link expired — retry for a fresh one."
                422 -> parsed?.message?.takeIf { it.isNotBlank() }
                    ?: "Unsupported URL or private content."
                429 -> "Server is rate-limited — wait a moment and retry."
                502, 504 -> parsed?.message?.takeIf { it.isNotBlank() }
                    ?: "Server extraction failed (yt-dlp)."
                else -> parsed?.message?.takeIf { it.isNotBlank() }
                    ?: "Server error ${throwable.code()}."
            }
        }
        is IOException ->
            "Can't reach server. Check the URL/Wi-Fi, or run: adb reverse tcp:3000 tcp:3000"
        is SerializationException ->
            "Unexpected server response — is the URL pointing at a Dowa backend?"
        is IllegalArgumentException -> throwable.message ?: "Invalid configuration."
        else -> throwable.message ?: "Unexpected error."
    }
}