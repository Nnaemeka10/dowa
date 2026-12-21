package com.dowa.app.data.api

import com.dowa.app.data.model.ExtractRequest
import com.dowa.app.data.model.ExtractResponse
import com.dowa.app.data.model.HealthResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

/**
 * Paths are RELATIVE (no leading slash) so a base URL with a subpath
 * (https://host/dowa/) is preserved by Retrofit.
 */
interface DowaApi {

    @GET("health")
    suspend fun health(): HealthResponse

    @POST("api/v1/extract")
    suspend fun extract(@Body body: ExtractRequest): ExtractResponse
}