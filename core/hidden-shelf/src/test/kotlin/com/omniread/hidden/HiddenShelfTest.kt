package com.omniread.hidden

import com.omniread.auth.AeadException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HiddenShelfTest {
    private val books =
        listOf(
            HiddenBook("h1", "Черновик романа", "Аноним", "Глава 1. Тайна хранится зашифрованной.", 1700000000000L),
            HiddenBook("h2", "Личный дневник", "Я", "Запись про OmniRead.", 1700000001000L),
        )

    @Test fun `encrypt decrypt roundtrip preserves unicode and hides plaintext`() {
        val blob = HiddenShelfCrypto.encrypt(books, "correct horse".toCharArray())
        assertTrue(String(blob, Charsets.ISO_8859_1).startsWith("OMNISHELF1"))
        assertFalse(String(blob, Charsets.ISO_8859_1).contains("Черновик"))
        assertEquals(books, HiddenShelfCrypto.decrypt(blob, "correct horse".toCharArray()))
        // random salt/nonce -> distinct ciphertexts
        val again = HiddenShelfCrypto.encrypt(books, "correct horse".toCharArray())
        assertFalse(blob.contentEquals(again))
        assertEquals(
            emptyList<HiddenBook>(),
            HiddenShelfCrypto.decrypt(HiddenShelfCrypto.encrypt(emptyList(), "pw".toCharArray()), "pw".toCharArray()),
        )
    }

    @Test fun `wrong password and tampering are rejected by AEAD`() {
        val blob = HiddenShelfCrypto.encrypt(books, "right".toCharArray())
        assertThrows(AeadException::class.java) { HiddenShelfCrypto.decrypt(blob, "wrong".toCharArray()) }
        val tampered = blob.copyOf()
        tampered[tampered.size - 1] = (tampered[tampered.size - 1].toInt() xor 1).toByte()
        assertThrows(AeadException::class.java) { HiddenShelfCrypto.decrypt(tampered, "right".toCharArray()) }
        val truncated = blob.copyOf(blob.size - 40)
        assertThrows(Exception::class.java) { HiddenShelfCrypto.decrypt(truncated, "right".toCharArray()) }
        assertThrows(AeadException::class.java) { HiddenShelfCrypto.decrypt("garbage".toByteArray(), "right".toCharArray()) }
        assertThrows(IllegalArgumentException::class.java) { HiddenShelfCrypto.encrypt(books, "".toCharArray()) }
    }

    @Test fun `json encoding rejects unknown schema`() {
        val json = HiddenShelfCrypto.encode(books)
        assertEquals(books, HiddenShelfCrypto.decode(json))
        assertThrows(IllegalArgumentException::class.java) { HiddenShelfCrypto.decode("{\"v\":99,\"books\":[]}") }
    }

    @Test fun `file store persists encrypted shelf and removes entries`() {
        val dir =
            File.createTempFile("omniread-hidden-", "").let {
                it.delete()
                it.mkdirs()
                it
            }
        try {
            val file = File(dir, "hidden.shelf")
            val store = HiddenShelfFile(file, "pw-123".toCharArray())
            assertTrue(store.load().isEmpty())
            store.save(books)
            assertTrue(file.isFile && file.length() > 80)
            assertEquals(books, HiddenShelfFile(file, "pw-123".toCharArray()).load())
            val withNew = store.add(HiddenBook("h3", "Третья", "", "текст"))
            assertEquals(3, withNew.size)
            val afterRemove = store.remove("h1")
            assertEquals(listOf("h2", "h3"), afterRemove.map { it.id })
            assertThrows(AeadException::class.java) { HiddenShelfFile(file, "bad".toCharArray()).load() }
        } finally {
            dir.deleteRecursively()
        }
    }
}
