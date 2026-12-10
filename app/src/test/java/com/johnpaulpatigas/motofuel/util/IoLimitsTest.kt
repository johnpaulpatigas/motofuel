package com.johnpaulpatigas.motofuel.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class IoLimitsTest {

    @Test
    fun `readUtf8WithByteLimit returns content within limit`() {
        val data = "hello backup".toByteArray(Charsets.UTF_8)
        val result = readUtf8WithByteLimit(ByteArrayInputStream(data), maxBytes = 1024)

        assertTrue(result is BoundedUtf8Read.Ok)
        assertEquals("hello backup", (result as BoundedUtf8Read.Ok).text)
    }

    @Test
    fun `readUtf8WithByteLimit rejects oversize input`() {
        val data = ByteArray(16) { 'a'.code.toByte() }
        val result = readUtf8WithByteLimit(ByteArrayInputStream(data), maxBytes = 8)

        assertEquals(BoundedUtf8Read.TooLarge, result)
    }
}