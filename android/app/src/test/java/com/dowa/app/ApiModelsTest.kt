package com.dowa.app

import com.dowa.app.data.model.DownloadMode
import com.dowa.app.data.model.ExtractRequest
import com.dowa.app.data.model.ExtractResponse
import com.dowa.app.data.model.Platform
import com.dowa.app.data.model.Quality
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiModelsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `decodes proxy response and ignores unknown fields`() {
        val raw = """
            {
              "status":"success","mode":"proxy",
              "title":"Big_Buck_Bunny","filename":"Big_Buck_Bunny_1700000000_a1b2c3.mp4",
              "download_url":"http://localhost:3000/api/v1/stream/0b1c2d3e-4f5a-4b6c-8d7e-9f8a7b6c5d4e",
              "platform":"youtube","duration_seconds":635,
              "thumbnail":"https://i.ytimg.com/vi/aqz-KE-bpKQ/maxresdefault.jpg",
              "required_headers":{},"size_bytes":158000000,
              "expires_at":"2026-12-20T12:15:00.000Z","future_field":"ignored"
            }
        """.trimIndent()
        val response = json.decodeFromString<ExtractResponse>(raw)
        assertEquals(DownloadMode.PROXY, response.mode)
        assertEquals(Platform.YOUTUBE, response.platform)
        assertEquals(158_000_000L, response.sizeBytes)
        assertTrue(response.requiredHeaders.isEmpty())
    }

    @Test
    fun `decodes direct response with headers and null optionals`() {
        val raw = """
            {
              "status":"success","mode":"direct","title":"Clip","filename":"Clip_1_ab12cd.mp4",
              "download_url":"https://cdn.example/v.mp4","platform":"tiktok",
              "duration_seconds":null,"thumbnail":null,
              "required_headers":{"User-Agent":"Mozilla/5.0"},
              "size_bytes":null,"expires_at":null
            }
        """.trimIndent()
        val response = json.decodeFromString<ExtractResponse>(raw)
        assertEquals(DownloadMode.DIRECT, response.mode)
        assertEquals("Mozilla/5.0", response.requiredHeaders["User-Agent"])
        assertEquals(null, response.thumbnail)
    }

    @Test
    fun `request uses the backend wire names`() {
        val encoded = json.encodeToString(
            ExtractRequest.serializer(),
            ExtractRequest(url = "https://x.com/p/1", preferredQuality = Quality.P720, forceProxy = true),
        )
        assertTrue(encoded.contains("\"preferred_quality\":\"720p\""))
        assertTrue(encoded.contains("\"force_proxy\":true"))
    }
}