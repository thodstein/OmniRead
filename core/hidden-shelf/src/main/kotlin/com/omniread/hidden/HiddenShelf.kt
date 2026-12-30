package com.omniread.hidden

import com.omniread.auth.AeadException
import com.omniread.auth.Crypto
import com.omniread.auth.XChaCha20Poly1305
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.nio.charset.StandardCharsets

/** A hidden-shelf book record (feature #18): excluded from the public shelf, search and LAN listing. */
data class HiddenBook(
    val id: String,
    val title: String,
    val author: String = "",
    val content: String = "",
    val addedAt: Long = 0L,
)

/**
 * Zero-knowledge encrypted hidden shelf: Argon2id(password, salt) -> 32-byte key,
 * XChaCha20-Poly1305 (own implementation from core/auth-sync) with the magic header as AAD.
 * Wire format: MAGIC(10) || salt(16) || nonce(24) || ciphertext(+16-byte tag).
 */
object HiddenShelfCrypto {
    val MAGIC: ByteArray = "OMNISHELF1".toByteArray(StandardCharsets.US_ASCII)
    const val SALT_LEN = 16
    const val NONCE_LEN = 24
    private const val OPS = 2
    private const val MEMORY_KIB = 8192

    private fun key(
        password: CharArray,
        salt: ByteArray,
    ): ByteArray = Crypto.argon2id(String(password).toByteArray(StandardCharsets.UTF_8), salt, OPS, MEMORY_KIB, 32)

    fun encode(books: List<HiddenBook>): String =
        buildJsonObject {
            put("v", 1)
            put(
                "books",
                buildJsonArray {
                    for (b in books) {
                        add(
                            buildJsonObject {
                                put("id", b.id)
                                put("title", b.title)
                                put("author", b.author)
                                put("content", b.content)
                                put("addedAt", b.addedAt)
                            },
                        )
                    }
                },
            )
        }.toString()

    fun decode(jsonText: String): List<HiddenBook> {
        val root = Json.parseToJsonElement(jsonText).jsonObject
        val version = root["v"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
        if (version != 1) throw IllegalArgumentException("unsupported hidden shelf schema: $version")
        return (root["books"] as? JsonArray).orEmpty().map { el ->
            val o = el as JsonObject

            fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
            HiddenBook(
                str("id"),
                str("title"),
                str("author"),
                str("content"),
                (o["addedAt"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L,
            )
        }
    }

    fun encrypt(
        books: List<HiddenBook>,
        password: CharArray,
        random: (Int) -> ByteArray = { Crypto.randomBytes(it) },
    ): ByteArray {
        require(password.isNotEmpty()) { "password must not be empty" }
        val salt = random(SALT_LEN)
        val nonce = random(NONCE_LEN)
        val plaintext = encode(books).toByteArray(StandardCharsets.UTF_8)
        val sealed = XChaCha20Poly1305.seal(key(password, salt), nonce, plaintext, MAGIC)
        return MAGIC + salt + nonce + sealed
    }

    fun decrypt(
        blob: ByteArray,
        password: CharArray,
    ): List<HiddenBook> {
        val header = MAGIC.size + SALT_LEN + NONCE_LEN
        if (blob.size < header + 16 || !blob.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            throw AeadException("not an OmniRead hidden shelf blob")
        }
        val salt = blob.copyOfRange(MAGIC.size, MAGIC.size + SALT_LEN)
        val nonce = blob.copyOfRange(MAGIC.size + SALT_LEN, header)
        val sealed = blob.copyOfRange(header, blob.size)
        val plain = XChaCha20Poly1305.open(key(password, salt), nonce, sealed, MAGIC)
        return decode(String(plain, StandardCharsets.UTF_8))
    }
}

/** File-backed encrypted hidden shelf with atomic persistence. */
class HiddenShelfFile(
    private val file: File,
    private val password: CharArray,
) {
    fun load(): List<HiddenBook> = if (!file.isFile) emptyList() else HiddenShelfCrypto.decrypt(file.readBytes(), password)

    fun save(books: List<HiddenBook>) {
        val blob = HiddenShelfCrypto.encrypt(books, password)
        file.parentFile?.mkdirs()
        val tmp = File(file.absolutePath + ".tmp")
        tmp.writeBytes(blob)
        if (!tmp.renameTo(file)) {
            file.writeBytes(blob)
            tmp.delete()
        }
    }

    fun add(book: HiddenBook): List<HiddenBook> {
        val cur = load().filter { it.id != book.id } + book
        save(cur)
        return cur
    }

    fun remove(id: String): List<HiddenBook> {
        val cur = load().filter { it.id != id }
        save(cur)
        return cur
    }
}
