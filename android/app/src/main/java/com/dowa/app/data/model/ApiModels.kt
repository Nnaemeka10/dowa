package com.dowa.app.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Mirrors backend QUALITIES. Serial names are the wire contract. */
@Serializable
enum class Quality(val label: String) {
    @SerialName("best") BEST("Best"),
    @SerialName("1080p") P1080("1080p"),
    @SerialName("720p") P720("720p"),
}

@Serializable
enum class Platform(val label: String) {
    @SerialName("youtube") YOUTUBE("YouTube"),
    @SerialName("instagram") INSTAGRAM("Instagram"),
    @SerialName("facebook") FACEBOOK("Facebook"),
    @SerialName("tiktok") TIKTOK("TikTok"),
    @SerialName("x") X("X"),
    @SerialName("generic") GENERIC("Web"),
}

@Serializable
enum class DownloadMode {
    @SerialName("direct") DIRECT,
    @SerialName("proxy") PROXY,
}

@Serializable
data class ExtractRequest(
    val url: String,
    @SerialName("preferred_quality") val preferredQuality: Quality = Quality.BEST,
    @SerialName("force_proxy") val forceProxy: Boolean = false,
)

@Serializable
data class ExtractResponse(
    val status: String,
    val mode: DownloadMode,
    val title: String,
    val filename: String,
    @SerialName("download_url") val downloadUrl: String,
    val platform: Platform,
    @SerialName("duration_seconds") val durationSeconds: Long? = null,
    val thumbnail: String? = null,
    @SerialName("required_headers") val requiredHeaders: Map<String, String> = emptyMap(),
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
data class HealthResponse(
    val status: String,
    @SerialName("yt_dlp_version") val ytDlpVersion: String? = null,
    @SerialName("uptime_seconds") val uptimeSeconds: Long = 0,
)

/** The backend's uniform error envelope: { statusCode, error, message }. */
@Serializable
data class ApiErrorBody(
    val statusCode: Int = 0,
    val error: String = "",
    val message: String = "",
)