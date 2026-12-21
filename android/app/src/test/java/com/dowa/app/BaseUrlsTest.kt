package com.dowa.app

import com.dowa.app.data.api.ApiClient
import org.junit.Assert.assertEquals
import org.junit.Test

class BaseUrlTest {

    @Test
    fun `bare LAN address gets scheme and trailing slash`() {
        assertEquals("http://192.168.1.5:3000/", ApiClient.normalizeBaseUrl("192.168.1.5:3000"))
    }

    @Test
    fun `adb reverse default normalizes`() {
        assertEquals("http://localhost:3000/", ApiClient.normalizeBaseUrl("http://localhost:3000"))
    }

    @Test
    fun `https and subpaths are preserved`() {
        assertEquals("https://dowa.example.com/", ApiClient.normalizeBaseUrl("https://dowa.example.com/"))
        assertEquals("https://dowa.example.com/api/", ApiClient.normalizeBaseUrl("https://dowa.example.com/api"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `empty url is rejected`() {
        ApiClient.normalizeBaseUrl("   ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `garbage url is rejected`() {
        ApiClient.normalizeBaseUrl("not a url")
    }
}