package com.dowa.app

import com.dowa.app.data.api.ApiErrorMessages
import java.io.IOException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class ApiErrorMessagesTest {

    private fun httpException(code: Int, body: String? = null): HttpException {
        val raw = okhttp3.Response.Builder()
            .request(Request.Builder().url("http://localhost:3000/").build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("HTTP $code")
            .build()
        val responseBody = (body ?: "").toResponseBody("application/json".toMediaType())
        return HttpException(Response.error<Any>(responseBody, raw))
    }

    @Test
    fun `401 points at the API key setting`() {
        assertTrue(ApiErrorMessages.from(httpException(401)).contains("API key"))
    }

    @Test
    fun `422 passes the backend message through`() {
        val message = ApiErrorMessages.from(
            httpException(422, """{"statusCode":422,"error":"ExtractionError","message":"Private post."}"""),
        )
        assertEquals("Private post.", message)
    }

    @Test
    fun `network failure mentions adb reverse`() {
        assertTrue(ApiErrorMessages.from(IOException("connect failed")).contains("adb reverse"))
    }
}