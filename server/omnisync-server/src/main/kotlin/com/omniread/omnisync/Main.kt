package com.omniread.omnisync

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * OmniSync Server (API #13 + KOSync gateway + LAN Web-Reader backend).
 * Zero-knowledge: only stores login, salt, AuthProof (derived client-side), encrypted vault envelopes and refresh/access tokens.
 * Kotlin + Ktor, no Python, no external database (JSON file persistence optional via OMNISYNC_DATA).
 */
data class UserRecord(
    val login: String,
    val salt: String,
    val authProof: String,
)

data class DeviceSession(
    val id: String,
    val login: String,
    val deviceName: String,
    val refreshToken: String,
    val createdAt: Long,
    var lastSeenAt: Long,
)

data class KosyncProgress(
    val document: String,
    val progress: String,
    val percentage: Double,
    val device: String,
    val deviceId: String,
    val timestamp: Long,
)

data class LanBook(
    val id: String,
    val title: String,
    val author: String,
    val format: String,
    val bytes: ByteArray,
)

class OmniSyncStore(
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val dataFile: File? = System.getenv("OMNISYNC_DATA")?.takeIf { it.isNotBlank() }?.let(::File),
) {
    fun now(): Long = clock()

    val users = LinkedHashMap<String, UserRecord>()
    val vaults = LinkedHashMap<String, LinkedHashMap<String, String>>() // login -> key -> envelope JSON (ciphertext only)
    val sessions = LinkedHashMap<String, DeviceSession>()
    val accessTokens = LinkedHashMap<String, Pair<String, Long>>() // token -> (login, expiresAt)
    val kosyncUsers = LinkedHashMap<String, String>() // username -> md5(password)
    val kosyncProgress = LinkedHashMap<String, KosyncProgress>()
    val books = LinkedHashMap<String, LanBook>()
    val notes = LinkedHashMap<String, MutableList<String>>() // bookId -> notes JSON
    val progress = LinkedHashMap<String, String>() // bookId -> progress JSON
    private val rng = SecureRandom()

    init {
        loadFromDisk()
    }

    @Synchronized fun persist() {
        val f = dataFile ?: return
        try {
            val root =
                buildJsonObject {
                    putJsonObject("users") {
                        for ((k, u) in users) {
                            put(
                                k,
                                buildJsonObject {
                                    put("salt", u.salt)
                                    put("authProof", u.authProof)
                                },
                            )
                        }
                    }
                    putJsonObject("vaults") {
                        for ((login, m) in vaults) {
                            putJsonObject(login) { for ((k, v) in m) put(k, JsonPrimitive(v)) }
                        }
                    }
                    putJsonArray("sessions") {
                        for (x in sessions.values) {
                            add(
                                buildJsonObject {
                                    put("id", x.id)
                                    put("login", x.login)
                                    put("deviceName", x.deviceName)
                                    put("refreshToken", x.refreshToken)
                                    put("createdAt", x.createdAt)
                                    put("lastSeenAt", x.lastSeenAt)
                                },
                            )
                        }
                    }
                    putJsonObject("kosyncUsers") { for ((k, v) in kosyncUsers) put(k, v) }
                    putJsonObject("kosyncProgress") {
                        for ((k, p) in kosyncProgress) {
                            put(
                                k,
                                buildJsonObject {
                                    put("document", p.document)
                                    put("progress", p.progress)
                                    put("percentage", p.percentage)
                                    put("device", p.device)
                                    put("deviceId", p.deviceId)
                                    put("timestamp", p.timestamp)
                                },
                            )
                        }
                    }
                    putJsonArray("books") {
                        for (b in books.values) {
                            add(
                                buildJsonObject {
                                    put("id", b.id)
                                    put("title", b.title)
                                    put("author", b.author)
                                    put("format", b.format)
                                    put("bytes", Base64.getEncoder().encodeToString(b.bytes))
                                },
                            )
                        }
                    }
                    putJsonObject("notes") { for ((k, v) in notes) put(k, JsonArray(v.map { JsonPrimitive(it) })) }
                    putJsonObject("progress") { for ((k, v) in progress) put(k, JsonPrimitive(v)) }
                }
            val tmp = File(f.absolutePath + ".tmp")
            tmp.parentFile?.mkdirs()
            tmp.writeText(root.toString())
            java.nio.file.Files
                .move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
            // persistence must never break the API
        }
    }

    private fun loadFromDisk() {
        val f = dataFile ?: return
        if (!f.isFile) return
        try {
            val root = json.parseToJsonElement(f.readText()).jsonObject
            root["users"]?.jsonObject?.forEach { (login, el) ->
                val o = el.jsonObject
                users[login] =
                    UserRecord(
                        login,
                        o["salt"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        o["authProof"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    )
                vaults.putIfAbsent(login, LinkedHashMap())
            }
            root["vaults"]?.jsonObject?.forEach { (login, el) ->
                val m = LinkedHashMap<String, String>()
                el.jsonObject.forEach { (k, v) -> m[k] = (v as? JsonPrimitive)?.contentOrNull ?: v.toString() }
                vaults[login] = m
            }
            root["sessions"]?.jsonArray?.forEach { el ->
                val o = el.jsonObject

                fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()

                fun num(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
                val id = str("id")
                if (id.isNotBlank()) {
                    sessions[id] =
                        DeviceSession(id, str("login"), str("deviceName"), str("refreshToken"), num("createdAt"), num("lastSeenAt"))
                }
            }
            root["kosyncUsers"]?.jsonObject?.forEach { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { kosyncUsers[k] = it } }
            root["kosyncProgress"]?.jsonObject?.forEach { (k, el) ->
                val o = el.jsonObject

                fun str(x: String) = (o[x] as? JsonPrimitive)?.contentOrNull.orEmpty()

                fun num(x: String) = (o[x] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: 0.0

                fun lng(x: String) = (o[x] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
                kosyncProgress[k] =
                    KosyncProgress(str("document"), str("progress"), num("percentage"), str("device"), str("deviceId"), lng("timestamp"))
            }
            root["books"]?.jsonArray?.forEach { el ->
                val o = el.jsonObject

                fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val id = str("id")
                val bytes =
                    try {
                        Base64.getDecoder().decode(str("bytes"))
                    } catch (_: Exception) {
                        ByteArray(0)
                    }
                if (id.isNotBlank() && bytes.isNotEmpty()) books[id] = LanBook(id, str("title"), str("author"), str("format"), bytes)
            }
            root["notes"]?.jsonObject?.forEach { (k, el) ->
                val list = ArrayList<String>()
                (el as? JsonArray)?.forEach { item -> (item as? JsonPrimitive)?.contentOrNull?.let { list += it } }
                notes[k] = list
            }
            root["progress"]?.jsonObject?.forEach { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { progress[k] = it } }
        } catch (_: Exception) {
            // corrupt file: start empty rather than crash
        }
    }

    private fun token(): String {
        val b = ByteArray(24)
        rng.nextBytes(b)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    }

    @Synchronized fun register(
        login: String,
        salt: String,
        authProof: String,
    ): Boolean {
        if (users.containsKey(login)) return false
        users[login] = UserRecord(login, salt, authProof)
        vaults[login] = LinkedHashMap()
        persist()
        return true
    }

    @Synchronized fun login(
        login: String,
        authProof: String,
        deviceName: String = "device",
    ): Pair<String, String>? {
        val u = users[login] ?: return null
        if (!MessageDigest.isEqual(u.authProof.lowercase().toByteArray(), authProof.lowercase().toByteArray())) return null
        val access = token()
        val refresh = token()
        val id = token().take(12)
        accessTokens[access] = login to (clock() + 3600_000L)
        sessions[id] = DeviceSession(id, login, deviceName, refresh, clock(), clock())
        persist()
        return access to refresh
    }

    @Synchronized fun refresh(
        login: String,
        refreshToken: String,
    ): Pair<String, String>? {
        val s = sessions.values.firstOrNull { it.login == login && it.refreshToken == refreshToken } ?: return null
        val access = token()
        val newRefresh = token()
        accessTokens[access] = login to (clock() + 3600_000L)
        sessions[s.id] = s.copy(refreshToken = newRefresh, lastSeenAt = clock())
        persist()
        return access to newRefresh
    }

    @Synchronized fun auth(accessToken: String?): String? {
        val (login, exp) = accessTokens[accessToken ?: return null] ?: return null
        if (exp < clock()) {
            accessTokens.remove(accessToken)
            return null
        }
        sessions.values.firstOrNull { it.login == login }?.let { it.lastSeenAt = clock() }
        return login
    }

    @Synchronized fun putVault(
        login: String,
        key: String,
        envelopeJson: String,
    ) {
        vaults.getOrPut(login) { LinkedHashMap() }[key] = envelopeJson
        persist()
    }

    @Synchronized fun getVault(
        login: String,
        key: String,
    ): String? = vaults[login]?.get(key)

    @Synchronized fun listVault(
        login: String,
        prefix: String,
    ): List<String> = vaults[login]?.keys?.filter { it.startsWith(prefix) }?.sorted() ?: emptyList()

    @Synchronized fun revokeSession(
        login: String,
        id: String,
    ): Boolean {
        val ok = sessions.remove(id)?.login == login
        if (ok) persist()
        return ok
    }
}

private val json = Json { ignoreUnknownKeys = true }

private fun jstr(
    o: JsonObject,
    k: String,
): String = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun jnum(
    o: JsonObject,
    k: String,
): Double = (o[k] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: 0.0

private fun jsonText(s: String): String = JsonPrimitive(s).toString()

private suspend fun ApplicationCall.respondJson(
    body: String,
    status: HttpStatusCode = HttpStatusCode.OK,
) = respondText(body, ContentType.Application.Json, status)

private suspend fun ApplicationCall.bodyObject(): JsonObject? =
    try {
        json.parseToJsonElement(receiveText()).jsonObject
    } catch (_: Exception) {
        null
    }

private fun resourceText(name: String): String =
    object {}.javaClass.classLoader.getResourceAsStream(name)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        ?: "<html><body><h1>OmniRead LAN Web-Reader</h1><p>Missing resource: $name</p></body></html>"

fun Application.module(store: OmniSyncStore = OmniSyncStore()) {
    install(StatusPages) {
        exception<Throwable> {
            call,
            cause,
            ->
            call.respondJson("{\"error\":${jsonText(cause.message ?: "internal error")}}", HttpStatusCode.InternalServerError)
        }
    }
    routing {
        get("/api/v1/health") { call.respondJson("{\"status\":\"ok\",\"service\":\"omnisync-server\",\"vaults\":${store.vaults.size}}") }

        // ---- OmniID zero-knowledge auth ----
        post("/api/v1/auth/register") {
            val b = call.bodyObject() ?: return@post call.respondJson("{\"error\":\"bad json\"}", HttpStatusCode.BadRequest)
            val login = jstr(b, "login").trim().lowercase()
            val salt = jstr(b, "salt")
            val proof = jstr(b, "authProof")
            if (login.isBlank() ||
                salt.isBlank() ||
                proof.length != 64
            ) {
                return@post call.respondJson(
                    "{\"error\":\"login, salt(16B) and authProof(sha256 hex) are required\"}",
                    HttpStatusCode.BadRequest,
                )
            }
            if (!store.register(
                    login,
                    salt,
                    proof,
                )
            ) {
                return@post call.respondJson("{\"error\":\"login already exists\"}", HttpStatusCode.Conflict)
            }
            call.respondJson("{\"login\":${jsonText(login)}}", HttpStatusCode.Created)
        }
        post("/api/v1/auth/login") {
            val b = call.bodyObject() ?: return@post call.respondJson("{\"error\":\"bad json\"}", HttpStatusCode.BadRequest)
            val tokens =
                store.login(jstr(b, "login").trim().lowercase(), jstr(b, "authProof"), jstr(b, "device").ifBlank { "device" })
                    ?: return@post call.respondJson("{\"error\":\"invalid credentials\"}", HttpStatusCode.Unauthorized)
            call.respondJson(
                "{\"accessToken\":${jsonText(
                    tokens.first,
                )},\"refreshToken\":${jsonText(tokens.second)},\"expiresInSec\":3600,\"tokenType\":\"Bearer\"}",
            )
        }
        post("/api/v1/auth/refresh") {
            val b = call.bodyObject() ?: return@post call.respondJson("{\"error\":\"bad json\"}", HttpStatusCode.BadRequest)
            val tokens =
                store.refresh(jstr(b, "login").trim().lowercase(), jstr(b, "refreshToken"))
                    ?: return@post call.respondJson("{\"error\":\"invalid refresh token\"}", HttpStatusCode.Unauthorized)
            call.respondJson(
                "{\"accessToken\":${jsonText(tokens.first)},\"refreshToken\":${jsonText(tokens.second)},\"expiresInSec\":3600}",
            )
        }

        // ---- Vault (opaque encrypted envelopes) ----
        put("/api/v1/vault/{key...}") {
            val login =
                store.auth(
                    call.request.headers[HttpHeaders.Authorization]
                        ?.removePrefix("Bearer ")
                        ?.trim(),
                )
                    ?: return@put call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val key =
                call.parameters.getAll("key")?.joinToString("/")
                    ?: return@put call.respondJson("{\"error\":\"missing key\"}", HttpStatusCode.BadRequest)
            val body = call.receiveText()
            val obj =
                try {
                    json.parseToJsonElement(body).jsonObject
                } catch (
                    _: Exception,
                ) {
                    return@put call.respondJson("{\"error\":\"envelope must be JSON\"}", HttpStatusCode.BadRequest)
                }
            if (jstr(obj, "ciphertext").isBlank() ||
                jstr(obj, "nonce24").isBlank() ||
                jstr(obj, "login") != login
            ) {
                return@put call.respondJson(
                    "{\"error\":\"envelope.login must match, ciphertext/nonce24 required\"}",
                    HttpStatusCode.BadRequest,
                )
            }
            if (key.contains("..")) return@put call.respondJson("{\"error\":\"bad key\"}", HttpStatusCode.BadRequest)
            store.putVault(login, key, body)
            call.respondJson("{\"stored\":true,\"key\":${jsonText(key)}}")
        }
        get("/api/v1/vault/{key...}") {
            val login =
                store.auth(
                    call.request.headers[HttpHeaders.Authorization]
                        ?.removePrefix("Bearer ")
                        ?.trim(),
                )
                    ?: return@get call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val key =
                call.parameters.getAll("key")?.joinToString("/")
                    ?: return@get call.respondJson("{\"error\":\"missing key\"}", HttpStatusCode.BadRequest)
            val env = store.getVault(login, key) ?: return@get call.respondJson("{\"error\":\"not found\"}", HttpStatusCode.NotFound)
            call.respondJson(env)
        }
        get("/api/v1/vault") {
            val login =
                store.auth(
                    call.request.headers[HttpHeaders.Authorization]
                        ?.removePrefix("Bearer ")
                        ?.trim(),
                )
                    ?: return@get call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val prefix = call.request.queryParameters["prefix"].orEmpty()
            call.respondJson("{\"keys\":[${store.listVault(login, prefix).joinToString(",") { jsonText(it) }}]}")
        }

        // ---- Session management ----
        get("/api/v1/sessions") {
            val login =
                store.auth(
                    call.request.headers[HttpHeaders.Authorization]
                        ?.removePrefix("Bearer ")
                        ?.trim(),
                )
                    ?: return@get call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val list =
                store.sessions.values
                    .filter {
                        it.login == login
                    }.joinToString(
                        ",",
                    ) { "{\"id\":${jsonText(it.id)},\"device\":${jsonText(it.deviceName)},\"lastSeenAt\":${it.lastSeenAt}}" }
            call.respondJson("{\"sessions\":[$list]}")
        }
        delete("/api/v1/sessions/{id}") {
            val login =
                store.auth(
                    call.request.headers[HttpHeaders.Authorization]
                        ?.removePrefix("Bearer ")
                        ?.trim(),
                )
                    ?: return@delete call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val id = call.parameters["id"].orEmpty()
            if (store.revokeSession(
                    login,
                    id,
                )
            ) {
                call.respondJson("{\"revoked\":true}")
            } else {
                call.respondJson("{\"error\":\"not found\"}", HttpStatusCode.NotFound)
            }
        }

        // ---- KOSync gateway (KOReader / Kindle / Kobo / PocketBook) ----
        post("/kosync/users/create") {
            val b = call.bodyObject() ?: return@post call.respondJson("{\"error\":\"bad json\"}", HttpStatusCode.BadRequest)
            val u = jstr(b, "username")
            val p = jstr(b, "password")
            if (u.isBlank() ||
                p.isBlank()
            ) {
                return@post call.respondJson("{\"error\":\"username/password required\"}", HttpStatusCode.BadRequest)
            }
            if (store.kosyncUsers.containsKey(u)) return@post call.respondJson("{\"error\":\"user exists\"}", HttpStatusCode.Conflict)
            store.kosyncUsers[u] = p
            store.persist()
            call.respondJson("{\"username\":${jsonText(u)}}", HttpStatusCode.Created)
        }
        get("/kosync/users/auth") {
            val u = call.request.headers["x-auth-user"].orEmpty()
            val k = call.request.headers["x-auth-key"].orEmpty()
            if (store.kosyncUsers[u] != null &&
                store.kosyncUsers[u] == k
            ) {
                call.respondJson("{\"authorized\":\"OK\"}")
            } else {
                call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            }
        }
        put("/kosync/sync") {
            val u = call.request.headers["x-auth-user"].orEmpty()
            val k = call.request.headers["x-auth-key"].orEmpty()
            if (store.kosyncUsers[u] == null ||
                store.kosyncUsers[u] != k
            ) {
                return@put call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            }
            val b = call.bodyObject() ?: return@put call.respondJson("{\"error\":\"bad json\"}", HttpStatusCode.BadRequest)
            val doc = jstr(b, "document")
            if (doc.isBlank()) return@put call.respondJson("{\"error\":\"document required\"}", HttpStatusCode.BadRequest)
            val p = KosyncProgress(doc, jstr(b, "progress"), jnum(b, "percentage"), jstr(b, "device"), jstr(b, "device_id"), store.now())
            store.kosyncProgress["$u:$doc"] = p
            store.persist()
            call.respondJson("{\"document\":${jsonText(doc)},\"timestamp\":${p.timestamp}}")
        }
        get("/kosync/sync") {
            val u = call.request.headers["x-auth-user"].orEmpty()
            val k = call.request.headers["x-auth-key"].orEmpty()
            if (store.kosyncUsers[u] == null ||
                store.kosyncUsers[u] != k
            ) {
                return@get call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            }
            val doc = call.request.queryParameters["document"].orEmpty()
            val p = store.kosyncProgress["$u:$doc"] ?: return@get call.respondJson("{\"error\":\"not found\"}", HttpStatusCode.NotFound)
            call.respondJson(
                "{\"document\":${jsonText(
                    p.document,
                )},\"progress\":${jsonText(
                    p.progress,
                )},\"percentage\":${p.percentage},\"device\":${jsonText(
                    p.device,
                )},\"device_id\":${jsonText(p.deviceId)},\"timestamp\":${p.timestamp}}",
            )
        }

        // ---- LAN Web-Reader & Wi-Fi transfer (feature #14) ----
        get("/api/health") { call.respondJson("{\"status\":\"ok\",\"name\":\"OmniRead LAN Web-Reader\"}") }
        post("/api/auth/login") {
            val b = call.bodyObject() ?: return@post call.respondJson("{\"error\":\"bad json\"}", HttpStatusCode.BadRequest)
            val tokens =
                store.login(jstr(b, "login").trim().lowercase(), jstr(b, "authProof"), "lan-web")
                    ?: return@post call.respondJson("{\"error\":\"invalid credentials\"}", HttpStatusCode.Unauthorized)
            call.respondJson("{\"token\":${jsonText(tokens.first)}}")
        }
        get("/api/books") {
            val login =
                store.auth(
                    call.request.headers["Authorization"]
                        ?.removePrefix("Bearer ")
                        ?.trim(),
                )
                    ?: return@get call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val list =
                store.books.values.joinToString(",") {
                    "{\"id\":${jsonText(
                        it.id,
                    )},\"title\":${jsonText(it.title)},\"author\":${jsonText(it.author)},\"format\":${jsonText(it.format)}}"
                }
            call.respondJson("{\"books\":[$list],\"reader\":${jsonText(login)}}")
        }
        post("/api/upload") {
            store.auth(
                call.request.headers["Authorization"]
                    ?.removePrefix("Bearer ")
                    ?.trim(),
            )
                ?: return@post call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val name = call.request.headers["X-Book-Title"] ?: "book.epub"
            val bytes = call.receiveText().toByteArray()
            if (bytes.isEmpty()) return@post call.respondJson("{\"error\":\"empty upload\"}", HttpStatusCode.BadRequest)
            val id =
                Base64
                    .getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes))
                    .take(16)
            store.books[id] = LanBook(id, name.substringBeforeLast('.'), "unknown", name.substringAfterLast('.', "epub"), bytes)
            store.persist()
            call.respondJson("{\"id\":${jsonText(id)}}", HttpStatusCode.Created)
        }
        get("/api/books/{id}/raw") {
            store.auth(
                call.request.headers["Authorization"]
                    ?.removePrefix("Bearer ")
                    ?.trim(),
            )
                ?: return@get call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val book =
                store.books[call.parameters["id"]] ?: return@get call.respondJson("{\"error\":\"not found\"}", HttpStatusCode.NotFound)
            call.respondBytes(book.bytes, ContentType.Application.OctetStream)
        }
        get("/api/books/{id}/file") {
            store.auth(
                call.request.headers["Authorization"]
                    ?.removePrefix("Bearer ")
                    ?.trim(),
            )
                ?: return@get call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val book =
                store.books[call.parameters["id"]] ?: return@get call.respondJson("{\"error\":\"not found\"}", HttpStatusCode.NotFound)
            call.respondText(String(book.bytes, Charsets.UTF_8), ContentType.Text.Plain)
        }
        put("/api/progress/{id}") {
            val login =
                store.auth(
                    call.request.headers["Authorization"]
                        ?.removePrefix("Bearer ")
                        ?.trim(),
                )
                    ?: return@put call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val id = call.parameters["id"].orEmpty()
            val body = call.receiveText()
            store.progress[id] = body
            store.persist()
            call.respondJson("{\"saved\":true,\"by\":${jsonText(login)}}")
        }
        // ---- LAN Web-Reader static app (feature #14) ----
        get("/") { call.respondText(resourceText("web/index.html"), ContentType.Text.Html) }
        get("/reader") { call.respondText(resourceText("web/index.html"), ContentType.Text.Html) }
        get("/reader.css") { call.respondText(resourceText("web/reader.css"), ContentType.Text.CSS) }
        get("/reader.js") { call.respondText(resourceText("web/reader.js"), ContentType.Text.JavaScript) }
        get("/foliate") { call.respondText(resourceText("web/foliate.html"), ContentType.Text.Html) }
        get("/foliate-reader.js") { call.respondText(resourceText("web/foliate-reader.js"), ContentType.Text.JavaScript) }
        get("/foliate/{name...}") {
            val name = call.parameters.getAll("name")?.joinToString("/").orEmpty()
            if (name.isBlank() || name.contains("..")) return@get call.respondText("bad path", status = HttpStatusCode.BadRequest)
            val ct =
                when {
                    name.endsWith(".js", true) -> ContentType.Text.JavaScript
                    name.endsWith(".css", true) -> ContentType.Text.CSS
                    name.endsWith(".json", true) -> ContentType.Application.Json
                    else -> ContentType.Text.Plain
                }
            call.respondText(resourceText("web/foliate/" + name), ct)
        }
        get("/api/progress/{id}") {
            store.auth(
                call.request.headers["Authorization"]
                    ?.removePrefix("Bearer ")
                    ?.trim(),
            )
                ?: return@get call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val id = call.parameters["id"].orEmpty()
            call.respondJson(store.progress[id] ?: "{}")
        }

        get("/api/notes") {
            store.auth(
                call.request.headers["Authorization"]
                    ?.removePrefix("Bearer ")
                    ?.trim(),
            )
                ?: return@get call.respondJson("{\"error\":\"unauthorized\"}", HttpStatusCode.Unauthorized)
            val id = call.request.queryParameters["bookId"].orEmpty()
            call.respondJson("{\"notes\":[${(store.notes[id] ?: emptyList()).joinToString(",")}]}")
        }
    }
}

fun main() {
    val port = System.getenv("OMNISYNC_PORT")?.toIntOrNull() ?: 8080
    val host = System.getenv("OMNISYNC_HOST") ?: "0.0.0.0"
    println(
        "OmniRead OmniSync Server listening on http://$host:$port (zero-knowledge vault, KOSync, LAN Web-Reader API, data=${System.getenv(
            "OMNISYNC_DATA",
        ) ?: "in-memory"})",
    )
    val store = OmniSyncStore()
    embeddedServer(CIO, port = port, host = host) { module(store) }.start(wait = true)
}
