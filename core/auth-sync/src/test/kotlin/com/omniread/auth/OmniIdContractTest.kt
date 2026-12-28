package com.omniread.auth

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OmniIdContractTest {
    private fun hex(s: String) = Crypto.unhex(s)

    @Test fun `rfc 8439 chacha20-poly1305 test vector`() {
        val key = hex("808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9f")
        val nonce = hex("070000004041424344454647")
        val aad = hex("50515253c0c1c2c3c4c5c6c7")
        val pt =
            "Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it."
                .toByteArray()
        val expectedCt =
            hex(
                "d31a8d34648e60db7b86afbc53ef7ec2a4aded51296e08fea9e2b5a736ee62d63dbea45e8ca9671282fafb69da92728b1a71de0a9e060b2905d6a5b67ecd3b3692ddbd7f2d778b8c9803aee328091b58fab324e4fad675945585808b4831d7bc3ff4def08e4b7a9de576d26586cec64b6116",
            )
        val expectedTag = hex("1ae10b594f09e26a7e902ecbd0600691")
        val sealed = XChaCha20Poly1305.sealIetf(key, nonce, pt, aad)
        assertArrayEquals(expectedCt, sealed.copyOfRange(0, sealed.size - 16))
        assertArrayEquals(expectedTag, sealed.copyOfRange(sealed.size - 16, sealed.size))
        assertArrayEquals(pt, XChaCha20Poly1305.openIetf(key, nonce, sealed, aad))
        // tampered tag / AAD / ciphertext must fail
        sealed[sealed.size - 1] = (sealed[sealed.size - 1].toInt() xor 1).toByte()
        try {
            XChaCha20Poly1305.openIetf(key, nonce, sealed, aad)
            throw AssertionError("expected AeadException")
        } catch (
            _: AeadException,
        ) {
        }
    }

    @Test fun `xchacha20-poly1305 roundtrip binds nonce key and aad`() {
        val key = Crypto.randomBytes(32)
        val nonce = Crypto.randomBytes(24)
        val pt = "Секретный прогресс чтения: глава 14, 62%".toByteArray()
        val sealed = XChaCha20Poly1305.seal(key, nonce, pt, "aad-1".toByteArray())
        assertNotEquals(String(pt), String(sealed))
        assertArrayEquals(pt, XChaCha20Poly1305.open(key, nonce, sealed, "aad-1".toByteArray()))
        for ((k, n, a) in listOf(
            Triple(Crypto.randomBytes(32), nonce, "aad-1"),
            Triple(key, Crypto.randomBytes(24), "aad-1"),
            Triple(key, nonce, "aad-2"),
        )) {
            try {
                XChaCha20Poly1305.open(k, n, sealed, a.toByteArray())
                throw AssertionError("tamper not detected")
            } catch (
                _: AeadException,
            ) {
            }
        }
        // Empty plaintext/AAD works, large payload across multiple blocks works
        assertArrayEquals(ByteArray(0), XChaCha20Poly1305.open(key, nonce, XChaCha20Poly1305.seal(key, nonce, ByteArray(0))))
        val big = Crypto.randomBytes(1000)
        assertArrayEquals(big, XChaCha20Poly1305.open(key, nonce, XChaCha20Poly1305.seal(key, nonce, big)))
        // HChaCha20 subkey differs per nonce prefix
        assertFalse(
            Crypto.constantTimeEquals(
                XChaCha20Poly1305.hChaCha20(key, nonce.copyOfRange(0, 16)),
                XChaCha20Poly1305.hChaCha20(key, Crypto.randomBytes(16)),
            ),
        )
    }

    @Test fun `omniid derives identical keys on two devices and separates auth from vault`() {
        val cost = Argon2Cost(ops = 1, memoryKiB = 8192)
        val salt = hex("000102030405060708090a0b0c0d0e0f")
        val a = OmniId.deriveKeys("Alice", "correct horse battery staple", salt, cost)
        val b = OmniId.deriveKeys("  alice ", "correct horse battery staple", salt, cost)
        val c = OmniId.deriveKeys("alice", "wrong password", salt, cost)
        assertArrayEquals(a.masterKey, b.masterKey)
        assertArrayEquals(a.vaultKey, b.vaultKey)
        assertEquals(a.authProof, b.authProof)
        assertFalse(a.masterKey.contentEquals(c.masterKey))
        assertFalse(a.authProof == c.authProof)
        assertFalse(a.authKey.contentEquals(a.vaultKey))
        assertFalse(a.masterKey.contentEquals(a.authKey))
        assertEquals(64, a.authProof.length)
        assertTrue(OmniId.verifyProof(a.authProof, b.authProof))
        assertFalse(OmniId.verifyProof(a.authProof, c.authProof))
        assertTrue(Argon2Cost.EINK_LITE.memoryKiB < Argon2Cost().memoryKiB)
        assertEquals(32, Crypto.hkdf(ByteArray(32), ByteArray(16), "omniread/auth").size)
    }

    @Test fun `vault envelope seals and opens with bound aad`() {
        val keys = OmniId.deriveKeys("alice", "pw", hex("000102030405060708090a0b0c0d0e0f"), Argon2Cost(1, 8192))
        val env = VaultCrypto.seal(keys.vaultKey, "alice", "phone-1", "100:0:phone-1", "{\"progress\":0.42}".toByteArray())
        assertArrayEquals("{\"progress\":0.42}".toByteArray(), VaultCrypto.open(keys.vaultKey, env))
        val parsed = VaultEnvelope.fromJson(env.toJson())
        assertEquals(env.ciphertext, parsed.ciphertext)
        assertEquals("phone-1", parsed.deviceId)
        val moved = parsed.copy(deviceId = "eink-2")
        try {
            VaultCrypto.open(keys.vaultKey, moved)
            throw AssertionError("AAD mismatch not detected")
        } catch (_: AeadException) {
        }
    }

    @Test fun `recovery key phrase restores master key and rejects wrong phrase`() {
        val rk = RecoveryKey.generate()
        assertEquals(24, rk.words.size)
        assertTrue(rk.words.all { it in RecoveryKey.WORDLIST })
        val master = Crypto.randomBytes(32)
        val wrapped = rk.wrap(master)
        assertArrayEquals(master, RecoveryKey.parse(rk.phrase()).unwrap(wrapped))
        val other = RecoveryKey.generate()
        if (other.phrase() != rk.phrase()) {
            try {
                other.unwrap(wrapped)
                throw AssertionError("wrong recovery phrase must fail")
            } catch (_: AeadException) {
            }
        }
        try {
            RecoveryKey.parse("not a valid phrase")
            throw AssertionError("invalid phrase must be rejected")
        } catch (
            _: IllegalArgumentException,
        ) {
        }
    }

    @Test fun `pairing payload expires and roundtrips`() {
        val p = PairingPayload.create("alice", "http://192.168.1.10:8080", nowMs = 1000, ttlMs = 120_000)
        val decoded = PairingPayload.decode(p.encode(), nowMs = 60_000)
        assertEquals("alice", decoded.login)
        assertEquals(p.oneTimeToken, decoded.oneTimeToken)
        assertFalse(decoded.expired(60_000))
        assertTrue(decoded.expired(121_001))
        try {
            PairingPayload.decode(p.encode(), nowMs = 121_001)
            throw AssertionError("expired pairing must fail")
        } catch (
            _: IllegalArgumentException,
        ) {
            assertTrue(true)
        }
        assertEquals(1, p.v)
        assertNull(null)
    }

    @Test fun `two devices sync through shared vault without server seeing plaintext or keys`() {
        val cost = Argon2Cost(1, 8192)
        val salt = Crypto.randomBytes(16)
        val phone = OmniId.deriveKeys("alice", "pw", salt, cost)
        val eink = OmniId.deriveKeys("alice", "pw", salt, cost)
        val backend = InMemoryVaultBackend()
        val c1 = VaultClient(backend, phone, "phone")
        val c2 = VaultClient(backend, eink, "eink")
        c1.pushProfile("{\"books\":[\"onegin\"]}")
        c1.pushDelta("{\"op\":\"add-note\",\"id\":\"n1\"}")
        c1.pushDelta("{\"op\":\"progress\",\"percent\":0.42}")
        assertEquals("{\"books\":[\"onegin\"]}", c2.pullProfile())
        assertEquals(2, c2.pullDeltas().size)
        // backend stores only ciphertext: raw bytes must not contain plaintext
        val stored = backend.get("profile.enc")!!
        assertFalse(stored.ciphertext.contains("onegin"))
        assertFalse(stored.toJson().contains("onegin"))
        // device with a wrong password cannot open envelopes
        val stranger = VaultClient(backend, OmniId.deriveKeys("alice", "wrong", salt, cost), "stranger")
        try {
            stranger.pullProfile()
            throw AssertionError("wrong key must fail")
        } catch (_: AeadException) {
        }
        phone.wipe()
        assertTrue(phone.masterKey.all { it.toInt() == 0 })
    }
}
