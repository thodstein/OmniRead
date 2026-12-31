package com.omniread.app.nativebridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeBridgeTest {
    @Test fun `fallback murmur3 matches reference vectors`() {
        // Reference murmur3_32 vectors (seed 0): "" -> 0, "hello" -> 0x248bfa47, "hello, world" -> 0x149bbb7f
        assertEquals(0, NativeBridge.hash32(ByteArray(0), 0))
        assertEquals(0x248bfa47, NativeBridge.hash32("hello".toByteArray(), 0))
        assertEquals(0x149bbb7f, NativeBridge.hash32("hello, world".toByteArray(), 0))
    }

    @Test fun `cosine similarity handles edge cases and normalization`() {
        assertEquals(0f, NativeBridge.cosineSimilarity(FloatArray(0), FloatArray(0)), 0f)
        assertEquals(0f, NativeBridge.cosineSimilarity(floatArrayOf(1f), floatArrayOf(1f, 2f)), 0f)
        assertEquals(0f, NativeBridge.cosineSimilarity(floatArrayOf(0f, 0f), floatArrayOf(1f, 2f)), 0f)
        assertEquals(1f, NativeBridge.cosineSimilarity(floatArrayOf(3f, 4f), floatArrayOf(6f, 8f)), 0.0001f)
        assertEquals(0f, NativeBridge.cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), 0.0001f)
        assertTrue(NativeBridge.cosineSimilarity(floatArrayOf(1f, 1f), floatArrayOf(1f, 0f)) > 0.7f)
        assertFalse(NativeBridge.nativeVersion().isBlank())
    }
}
