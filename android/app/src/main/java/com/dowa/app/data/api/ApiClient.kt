package com.dowa.app.data.api

import com.dowa.app.data.model.ApiErrorBody
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit

object ApiClient {

    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    /** One shared pool/dispatcher; everything else derives via newBuilder(). */
    private val sharedClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * Streaming client: no call timeout (multi-GB merges), but a 60 s read
     * timeout still catches stalled connections.
     */
    val downloadClient: OkHttpClient = sharedClient.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Accepts "192.168.1.5:3000", adds scheme + trailing slash, validates. */
    fun normalizeBaseUrl(raw: String): String {
        var value = raw.trim()
        require(value.isNotEmpty()) { "Server URL is empty." }
        if (!value.startsWith("http://", ignoreCase = true) &&
            !value.startsWith("https://", ignoreCase = true)
        ) {
            value = "http://$value"
        }
        if (!value.endsWith("/")) value += "/"
        return value.toHttpUrlOrNull()?.toString()
            ?: throw IllegalArgumentException("Invalid server URL: $raw")
    }

    fun createApi(baseUrl: String, apiKey: String): DowaApi {
        val client = sharedClient.newBuilder()
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("X-API-Key", apiKey)
                        .build(),
                )
            }
            .build()

        return Retrofit.Builder()
            .baseUrl(normalizeBaseUrl(baseUrl))
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(DowaApi::class.java)
    }

    internal fun parseErrorBody(raw: String?): ApiErrorBody? =
        raw?.let { runCatching { json.decodeFromString<ApiErrorBody>(it) }.getOrNull() }
}