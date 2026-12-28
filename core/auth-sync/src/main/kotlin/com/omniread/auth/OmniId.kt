package com.omniread.auth

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * API #13 — OmniID zero-knowledge auth & multi-device vault.
 * Argon2id (BouncyCastle on JVM; lazysodium/libsodium on Android), HKDF-SHA256, XChaCha20-Poly1305 (pure Kotlin RFC 8439 + HChaCha20).
 * The server/backend only ever sees login, salt, AuthProof and encrypted envelopes.
 */

class AeadException(
    message: String,
) : Exception(message)

object Crypto {
    private val rng = SecureRandom()

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { rng.nextBytes(it) }

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    fun unhex(s: String): ByteArray {
        require(s.length % 2 == 0) { "odd hex" }
        return ByteArray(s.length / 2) {
            s
                .substring(
                    it * 2,
                    it * 2 + 2,
                ).toInt(16)
                .toByte()
        }
    }

    fun b64u(b: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(b)

    fun b64uDecode(s: String): ByteArray = Base64.getUrlDecoder().decode(s.trim())

    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

    fun sha256Hex(b: ByteArray): String = hex(sha256(b))

    fun constantTimeEquals(
        a: ByteArray,
        b: ByteArray,
    ): Boolean = MessageDigest.isEqual(a, b)

    fun hmacSha256(
        key: ByteArray,
        data: ByteArray,
    ): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    /** RFC 5869 HKDF-SHA256. */
    fun hkdf(
        ikm: ByteArray,
        salt: ByteArray,
        info: String,
        length: Int = 32,
    ): ByteArray {
        val prk = hmacSha256(if (salt.isEmpty()) ByteArray(32) else salt, ikm)
        val out = ByteArray(length)
        var prev = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < length) {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(prev)
            mac.update(info.toByteArray(Charsets.UTF_8))
            mac.update(byteArrayOf(counter.toByte()))
            prev = mac.doFinal()
            val n = minOf(prev.size, length - pos)
            System.arraycopy(prev, 0, out, pos, n)
            pos += n
            counter++
        }
        return out
    }

    fun argon2id(
        password: ByteArray,
        salt: ByteArray,
        ops: Int,
        memoryKiB: Int,
        outLen: Int = 32,
    ): ByteArray {
        val params =
            Argon2Parameters
                .Builder(Argon2Parameters.ARGON2_id)
                .withVersion(
                    Argon2Parameters.ARGON2_VERSION_13,
                ).withIterations(ops)
                .withMemoryAsKB(memoryKiB)
                .withParallelism(1)
                .withSalt(salt)
                .build()
        val gen = Argon2BytesGenerator()
        gen.init(params)
        val out = ByteArray(outLen)
        gen.generateBytes(password, out)
        return out
    }
}

object XChaCha20Poly1305 {
    private val SIGMA = intArrayOf(0x61707865, 0x3320646e, 0x79622d32, 0x6b206574)
    private val P = BigInteger.ONE.shiftLeft(130).subtract(BigInteger.valueOf(5))

    private fun le32(
        b: ByteArray,
        off: Int,
    ): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8) or ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    private fun putLe32(
        out: ByteArray,
        off: Int,
        v: Int,
    ) {
        out[off] = v.toByte()
        out[off + 1] = (v ushr 8).toByte()
        out[off + 2] =
            (v ushr 16).toByte()
        out[off + 3] = (v ushr 24).toByte()
    }

    private fun qr(
        x: IntArray,
        a: Int,
        b: Int,
        c: Int,
        d: Int,
    ) {
        fun rotl(
            v: Int,
            n: Int,
        ) = (v shl n) or (v ushr (32 - n))
        x[a] += x[b]
        x[d] = rotl(x[d] xor x[a], 16)
        x[c] += x[d]
        x[b] = rotl(x[b] xor x[c], 12)
        x[a] += x[b]
        x[d] = rotl(x[d] xor x[a], 8)
        x[c] += x[d]
        x[b] = rotl(x[b] xor x[c], 7)
    }

    private fun rounds(
        x: IntArray,
        doubleRounds: Int = 10,
    ) {
        repeat(doubleRounds) {
            qr(x, 0, 4, 8, 12)
            qr(x, 1, 5, 9, 13)
            qr(x, 2, 6, 10, 14)
            qr(x, 3, 7, 11, 15)
            qr(x, 0, 5, 10, 15)
            qr(x, 1, 6, 11, 12)
            qr(x, 2, 7, 8, 13)
            qr(x, 3, 4, 9, 14)
        }
    }

    /** HChaCha20 subkey derivation (draft-irtf-cfrg-xchacha). */
    fun hChaCha20(
        key: ByteArray,
        nonce16: ByteArray,
    ): ByteArray {
        require(key.size == 32 && nonce16.size == 16)
        val x = IntArray(16)
        System.arraycopy(SIGMA, 0, x, 0, 4)
        for (i in 0..7) x[4 + i] = le32(key, i * 4)
        for (i in 0..3) x[12 + i] = le32(nonce16, i * 4)
        rounds(x)
        val out = ByteArray(32)
        for (i in 0..3) putLe32(out, i * 4, x[i])
        for (i in 0..3) putLe32(out, 16 + i * 4, x[12 + i])
        return out
    }

    private fun block(
        key: ByteArray,
        counter: Int,
        nonce12: ByteArray,
    ): ByteArray {
        val init = IntArray(16)
        System.arraycopy(SIGMA, 0, init, 0, 4)
        for (i in 0..7) init[4 + i] = le32(key, i * 4)
        init[12] = counter
        for (i in 0..2) init[13 + i] = le32(nonce12, i * 4)
        val x = init.copyOf()
        rounds(x)
        val out = ByteArray(64)
        for (i in 0..15) putLe32(out, i * 4, x[i] + init[i])
        return out
    }

    private fun xorStream(
        key: ByteArray,
        nonce12: ByteArray,
        input: ByteArray,
        startCounter: Int,
    ): ByteArray {
        val out = ByteArray(input.size)
        var counter = startCounter
        var pos = 0
        while (pos < input.size) {
            val ks = block(key, counter, nonce12)
            counter++
            val n = minOf(64, input.size - pos)
            for (i in 0 until n) out[pos + i] = (input[pos + i].toInt() xor ks[i].toInt()).toByte()
            pos += n
        }
        return out
    }

    private fun leToBig(b: ByteArray): BigInteger {
        val rev = b.reversedArray()
        return BigInteger(1, rev)
    }

    private fun poly1305(
        key: ByteArray,
        msg: ByteArray,
    ): ByteArray {
        val rBytes = key.copyOfRange(0, 16)
        rBytes[3] = (rBytes[3].toInt() and 15).toByte()
        rBytes[7] = (rBytes[7].toInt() and 15).toByte()
        rBytes[11] =
            (rBytes[11].toInt() and 15).toByte()
        rBytes[15] = (rBytes[15].toInt() and 15).toByte()
        rBytes[4] = (rBytes[4].toInt() and 252).toByte()
        rBytes[8] = (rBytes[8].toInt() and 252).toByte()
        rBytes[12] =
            (rBytes[12].toInt() and 252).toByte()
        val r = leToBig(rBytes)
        val s = leToBig(key.copyOfRange(16, 32))
        var acc = BigInteger.ZERO
        var off = 0
        while (off < msg.size) {
            val n = minOf(16, msg.size - off)
            val chunk = ByteArray(n + 1)
            System.arraycopy(msg, off, chunk, 0, n)
            chunk[n] = 1
            acc = acc.add(leToBig(chunk)).multiply(r).mod(P)
            off += n
        }
        acc = acc.add(s)
        val tag = ByteArray(16)
        val be = acc.toByteArray()
        for (i in 0 until 16) {
            val idx =
                be.size - 1 - i
            tag[i] = if (idx >= 0) be[idx] else 0
        }
        return tag
    }

    private fun pad16(n: Int): Int = (16 - (n % 16)) % 16

    private fun macData(
        aad: ByteArray,
        ct: ByteArray,
    ): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(aad)
        out.write(ByteArray(pad16(aad.size)))
        out.write(ct)
        out.write(ByteArray(pad16(ct.size)))

        fun le64(v: Long) {
            for (i in 0..7) out.write(((v ushr (8 * i)) and 0xFF).toInt())
        }
        le64(aad.size.toLong())
        le64(ct.size.toLong())
        return out.toByteArray()
    }

    fun seal(
        key: ByteArray,
        nonce24: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray = ByteArray(0),
    ): ByteArray {
        require(key.size == 32) { "XChaCha20-Poly1305 key must be 32 bytes" }
        require(nonce24.size == 24) { "nonce must be 24 bytes" }
        val subkey = hChaCha20(key, nonce24.copyOfRange(0, 16))
        val nonce12 = ByteArray(12)
        System.arraycopy(nonce24, 16, nonce12, 4, 8)
        val polyKey = block(subkey, 0, nonce12).copyOfRange(0, 32)
        val ct = xorStream(subkey, nonce12, plaintext, 1)
        val tag = poly1305(polyKey, macData(aad, ct))
        return ct + tag
    }

    fun open(
        key: ByteArray,
        nonce24: ByteArray,
        sealed: ByteArray,
        aad: ByteArray = ByteArray(0),
    ): ByteArray {
        require(key.size == 32) { "key must be 32 bytes" }
        require(nonce24.size == 24) { "nonce must be 24 bytes" }
        if (sealed.size < 16) throw AeadException("ciphertext too short")
        val subkey = hChaCha20(key, nonce24.copyOfRange(0, 16))
        val nonce12 = ByteArray(12)
        System.arraycopy(nonce24, 16, nonce12, 4, 8)
        val polyKey = block(subkey, 0, nonce12).copyOfRange(0, 32)
        val ct = sealed.copyOfRange(0, sealed.size - 16)
        val tag = sealed.copyOfRange(sealed.size - 16, sealed.size)
        val expected = poly1305(polyKey, macData(aad, ct))
        if (!Crypto.constantTimeEquals(tag, expected)) throw AeadException("authentication failed (wrong key/nonce/AAD or tampered data)")
        return xorStream(subkey, nonce12, ct, 1)
    }

    /** RFC 8439 ChaCha20-Poly1305 with a 96-bit nonce (used for test vectors and as the XChaCha sub-primitive). */
    fun sealIetf(
        key: ByteArray,
        nonce12: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray = ByteArray(0),
    ): ByteArray {
        require(key.size == 32 && nonce12.size == 12)
        val polyKey = block(key, 0, nonce12).copyOfRange(0, 32)
        val ct = xorStream(key, nonce12, plaintext, 1)
        return ct + poly1305(polyKey, macData(aad, ct))
    }

    fun openIetf(
        key: ByteArray,
        nonce12: ByteArray,
        sealed: ByteArray,
        aad: ByteArray = ByteArray(0),
    ): ByteArray {
        require(key.size == 32 && nonce12.size == 12)
        if (sealed.size < 16) throw AeadException("ciphertext too short")
        val polyKey = block(key, 0, nonce12).copyOfRange(0, 32)
        val ct = sealed.copyOfRange(0, sealed.size - 16)
        val tag = sealed.copyOfRange(sealed.size - 16, sealed.size)
        if (!Crypto.constantTimeEquals(
                tag,
                poly1305(polyKey, macData(aad, ct)),
            )
        ) {
            throw AeadException("authentication failed (wrong key/nonce/AAD or tampered data)")
        }
        return xorStream(key, nonce12, ct, 1)
    }
}

data class Argon2Cost(
    val ops: Int = 3,
    val memoryKiB: Int = 65536,
) {
    companion object {
        val EINK_LITE = Argon2Cost(3, 32768)
    }
}

data class OmniIdKeys(
    val login: String,
    val salt: ByteArray,
    val masterKey: ByteArray,
    val authKey: ByteArray,
    val vaultKey: ByteArray,
) {
    val authProof: String get() = Crypto.sha256Hex("omniread/proof".toByteArray() + authKey)

    fun wipe() {
        masterKey.fill(0)
        authKey.fill(0)
        vaultKey.fill(0)
    }
}

object OmniId {
    fun normalizeLogin(login: String): String = login.trim().lowercase()

    fun deriveKeys(
        login: String,
        password: String,
        salt: ByteArray = Crypto.randomBytes(16),
        cost: Argon2Cost = Argon2Cost(),
    ): OmniIdKeys {
        require(salt.size == 16) { "salt must be 16 bytes" }
        val norm = normalizeLogin(login)
        val master = Crypto.argon2id((norm + ":" + password).toByteArray(Charsets.UTF_8), salt, cost.ops, cost.memoryKiB)
        return OmniIdKeys(norm, salt, master, Crypto.hkdf(master, salt, "omniread/auth"), Crypto.hkdf(master, salt, "omniread/vault"))
    }

    fun verifyProof(
        expectedProof: String,
        candidateProof: String,
    ): Boolean = Crypto.constantTimeEquals(expectedProof.lowercase().toByteArray(), candidateProof.lowercase().toByteArray())
}

data class VaultEnvelope(
    val v: Int = 1,
    val login: String,
    val deviceId: String,
    val hlc: String,
    val nonce24: String,
    val ciphertext: String,
) {
    fun aad(schema: String = "omniread.vault.v1"): ByteArray = "$login|$deviceId|$schema".toByteArray(Charsets.UTF_8)

    fun toJson(): String =
        "{\"v\":$v,\"login\":\"${esc(
            login,
        )}\",\"deviceId\":\"${esc(deviceId)}\",\"hlc\":\"${esc(hlc)}\",\"nonce24\":\"$nonce24\",\"ciphertext\":\"$ciphertext\"}"

    companion object {
        fun fromJson(s: String): VaultEnvelope {
            fun f(k: String): String = Regex("\"$k\"\\s*:\\s*\"([^\"]*)\"").find(s)?.groupValues?.get(1) ?: ""
            return VaultEnvelope(f("v").toIntOrNull() ?: 1, f("login"), f("deviceId"), f("hlc"), f("nonce24"), f("ciphertext"))
        }

        private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}

object VaultCrypto {
    fun seal(
        vaultKey: ByteArray,
        login: String,
        deviceId: String,
        hlc: String,
        plaintext: ByteArray,
    ): VaultEnvelope {
        val nonce = Crypto.randomBytes(24)
        val env = VaultEnvelope(1, login, deviceId, hlc, Crypto.b64u(nonce), "")
        val ct = XChaCha20Poly1305.seal(vaultKey, nonce, plaintext, env.aad())
        return env.copy(ciphertext = Crypto.b64u(ct))
    }

    fun open(
        vaultKey: ByteArray,
        env: VaultEnvelope,
    ): ByteArray = XChaCha20Poly1305.open(vaultKey, Crypto.b64uDecode(env.nonce24), Crypto.b64uDecode(env.ciphertext), env.aad())
}

/** 24-word recovery phrase: 64-word list, 6 bits per word -> 144-bit secret that wraps the MasterKey. */
class RecoveryKey(
    val words: List<String>,
) {
    init {
        require(words.size == 24 && words.all { it in WORDLIST }) { "recovery phrase must be 24 dictionary words" }
    }

    fun phrase(): String = words.joinToString(" ")

    fun secret(): ByteArray =
        Crypto.hkdf(phrase().toByteArray(Charsets.UTF_8), "omniread/recovery".toByteArray(), "omniread/recovery-key", 32)

    fun wrap(masterKey: ByteArray): String {
        val nonce = Crypto.randomBytes(24)
        val ct = XChaCha20Poly1305.seal(secret(), nonce, masterKey, "omniread/recovery-wrap".toByteArray())
        return Crypto.b64u(
            nonce + ct,
        )
    }

    fun unwrap(wrapped: String): ByteArray {
        val raw = Crypto.b64uDecode(wrapped)
        return XChaCha20Poly1305.open(
            secret(),
            raw.copyOfRange(0, 24),
            raw.copyOfRange(24, raw.size),
            "omniread/recovery-wrap".toByteArray(),
        )
    }

    companion object {
        val WORDLIST: List<String> =
            ("якорь берег ветер волна время гора город дверь дерево дом дорога дождь звезда земля знак книга кольцо корабль лес лето луна море мост небо ночь облако огонь окно остров осень пароль песок письмо поле река рассвет свет север снег солнце сосна тень тропа туман утро холм цветок часы чаша шаг шум щит эхо юг яблоко язык книга-2 мост-2 огонь-2 свет-2 тень-2 утро-2 шаг-2 эхо-2")
                .split(
                    " ",
                )

        fun generate(): RecoveryKey {
            val r = SecureRandom()
            return RecoveryKey(List(24) { WORDLIST[r.nextInt(WORDLIST.size)] })
        }

        fun parse(phrase: String): RecoveryKey = RecoveryKey(phrase.trim().split(Regex("\\s+")).map { it.lowercase() })
    }
}

data class PairingPayload(
    val v: Int = 1,
    val login: String,
    val endpoint: String,
    val oneTimeToken: String,
    val expiresAtMs: Long,
) {
    fun expired(nowMs: Long): Boolean = nowMs > expiresAtMs

    fun encode(): String =
        Crypto.b64u(
            "{\"v\":$v,\"login\":\"$login\",\"endpoint\":\"$endpoint\",\"token\":\"$oneTimeToken\",\"exp\":$expiresAtMs}".toByteArray(),
        )

    companion object {
        fun create(
            login: String,
            endpoint: String,
            nowMs: Long,
            ttlMs: Long = 120_000L,
        ): PairingPayload =
            PairingPayload(
                1,
                login,
                endpoint,
                Crypto.b64u(Crypto.randomBytes(18)),
                nowMs + ttlMs,
            )

        fun decode(
            code: String,
            nowMs: Long,
        ): PairingPayload {
            val s = String(Crypto.b64uDecode(code))

            fun f(k: String) = Regex("\"$k\"\\s*:\\s*\"([^\"]*)\"").find(s)?.groupValues?.get(1) ?: ""
            val exp =
                Regex("\"exp\"\\s*:\\s*(\\d+)")
                    .find(s)
                    ?.groupValues
                    ?.get(1)
                    ?.toLongOrNull() ?: 0L
            val p = PairingPayload(1, f("login"), f("endpoint"), f("token"), exp)
            if (p.login.isBlank() || p.oneTimeToken.isBlank()) throw IllegalArgumentException("malformed pairing payload")
            if (p.expired(nowMs)) throw IllegalArgumentException("pairing code expired")
            return p
        }
    }
}

/** Vault backend abstraction: GitHub Sync Vault, OmniSync server, WebDAV — all store opaque envelopes under keys. */
interface VaultBackend {
    val name: String

    fun put(
        key: String,
        envelope: VaultEnvelope,
    ): Boolean

    fun get(key: String): VaultEnvelope?

    fun list(prefix: String): List<String>
}

class InMemoryVaultBackend(
    override val name: String = "memory",
) : VaultBackend {
    private val store = LinkedHashMap<String, VaultEnvelope>()

    @Synchronized override fun put(
        key: String,
        envelope: VaultEnvelope,
    ): Boolean {
        store[key] = envelope
        return true
    }

    @Synchronized override fun get(key: String): VaultEnvelope? = store[key]

    @Synchronized override fun list(prefix: String): List<String> = store.keys.filter { it.startsWith(prefix) }.sorted()
}

/** Client-side sync: profile + append-only delta envelopes; last-writer-wins by HLC string. */
class VaultClient(
    private val backend: VaultBackend,
    private val keys: OmniIdKeys,
    private val deviceId: String,
    private val clock: com.omniread.sync.HlcClock = com.omniread.sync.HlcClock(deviceId),
) {
    fun pushProfile(profileJson: String): VaultEnvelope {
        val hlc = clock.now().toString()
        val env = VaultCrypto.seal(keys.vaultKey, keys.login, deviceId, hlc, profileJson.toByteArray(Charsets.UTF_8))
        backend.put("profile.enc", env)
        return env
    }

    fun pullProfile(): String? = backend.get("profile.enc")?.let { String(VaultCrypto.open(keys.vaultKey, it), Charsets.UTF_8) }

    fun pushDelta(changeJson: String): VaultEnvelope {
        val hlc = clock.now().toString()
        val env = VaultCrypto.seal(keys.vaultKey, keys.login, deviceId, hlc, changeJson.toByteArray(Charsets.UTF_8))
        backend.put("deltas/${Crypto.b64u(hlc.toByteArray()).take(40)}.enc", env)
        return env
    }

    fun pullDeltas(): List<String> =
        backend.list("deltas/").mapNotNull { k ->
            backend.get(k)?.let {
                String(VaultCrypto.open(keys.vaultKey, it), Charsets.UTF_8)
            }
        }
}
