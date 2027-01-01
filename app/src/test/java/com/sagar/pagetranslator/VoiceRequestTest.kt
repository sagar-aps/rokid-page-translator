package com.sagar.pagetranslator

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceRequestTest {
    @Test fun opensOnlyForTheRightRequest() {
        assertEquals(200, VoiceRequest.status(listOf("GET /open HTTP/1.1", "Host: 127.0.0.1", "X-Page-Translator: open")))
        assertEquals(200, VoiceRequest.status(listOf("GET /open HTTP/1.1", "x-page-translator:open")))
        assertEquals(403, VoiceRequest.status(listOf("GET /open HTTP/1.1", "Host: 127.0.0.1")))
        assertEquals(404, VoiceRequest.status(listOf("GET / HTTP/1.1", "X-Page-Translator: open")))
        assertEquals(404, VoiceRequest.status(emptyList()))
    }
}
