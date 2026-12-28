package com.omniread.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest
import java.util.Base64

/**
 * API #5 (LAN Web-Reader contract surface) and API #6 (Decentralized Sync & Conflict Resolution):
 * HLC, LWW registers, OR-Set with tombstones, progress merger with "time machine", KOSync protocol helpers,
 * WebDAV client over an injectable transport, sync outbox.
 */

// ----- Hybrid Logical Clock -----

data class Hlc(
    val ts: Long,
    val counter: Int,
    val deviceId: String,
) : Comparable<Hlc> {
    override fun compareTo(other: Hlc): Int {
        val c = ts.compareTo(other.ts)
        if (c != 0) return c
        val c2 = counter.compareTo(other.counter)
        if (c2 != 0) return c2
        return deviceId.compareTo(other.deviceId)
    }

    override fun toString(): String = "$ts:$counter:$deviceId"

    companion object {
        fun parse(s: String): Hlc? {
            val p = s.split(':')
            if (p.size <
                3
            ) {
                return null
            }
            return Hlc(p[0].toLongOrNull() ?: return null, p[1].toIntOrNull() ?: return null, p.drop(2).joinToString(":"))
        }
    }
}

class HlcClock(
    val deviceId: String,
    private var last: Hlc = Hlc(0, 0, deviceId),
    private val wallClock: () -> Long = {
        System.currentTimeMillis()
    },
) {
    @Synchronized fun now(): Hlc {
        val wall = wallClock()
        last = if (wall > last.ts) Hlc(wall, 0, deviceId) else Hlc(last.ts, last.counter + 1, deviceId)
        return last
    }

    @Synchronized fun receive(remote: Hlc): Hlc {
        val wall = wallClock()
        val maxTs = maxOf(wall, last.ts, remote.ts)
        val counter =
            when {
                maxTs == last.ts && maxTs == remote.ts -> maxOf(last.counter, remote.counter) + 1
                maxTs == last.ts -> last.counter + 1
                maxTs == remote.ts -> remote.counter + 1
                else -> 0
            }
        last = Hlc(maxTs, counter, deviceId)
        return last
    }

    @Synchronized fun current(): Hlc = last
}

// ----- CRDT registers/sets -----

data class LwwRegister<T>(
    val value: T?,
    val hlc: Hlc,
) {
    fun merge(other: LwwRegister<T>): LwwRegister<T> = if (other.hlc > this.hlc) other else this
}

data class OrSet<T>(
    val adds: Map<T, Set<String>> = emptyMap(),
    val removals: Map<T, Set<String>> = emptyMap(),
) {
    private fun tag(h: Hlc) = h.toString()

    fun add(
        value: T,
        h: Hlc,
    ): OrSet<T> = copy(adds = adds + (value to (adds[value] ?: emptySet()) + tag(h)))

    fun remove(
        value: T,
        h: Hlc,
    ): OrSet<T> = copy(removals = removals + (value to (removals[value] ?: emptySet()) + tag(h)))
    /** Observed-remove: tombstones every add tag currently visible for [value]. */
    fun remove(value: T): OrSet<T> = copy(removals = removals + (value to ((removals[value] ?: emptySet()) + (adds[value] ?: emptySet()))))

    fun contains(value: T): Boolean = ((adds[value] ?: emptySet()) - (removals[value] ?: emptySet())).isNotEmpty()

    fun elements(): Set<T> = adds.keys.filter { contains(it) }.toSet()

    /** Add-wins merge: tombstones only cancel observed add tags; concurrent adds on other devices survive. */
    fun merge(other: OrSet<T>): OrSet<T> {
        val keys = adds.keys + other.adds.keys + removals.keys + other.removals.keys
        return OrSet(
            adds = keys.associateWith { (adds[it] ?: emptySet()) + (other.adds[it] ?: emptySet()) },
            removals = keys.associateWith { (removals[it] ?: emptySet()) + (other.removals[it] ?: emptySet()) },
        )
    }
}

// ----- Reading progress merge with 20-step time machine -----

data class ReadingPosition(
    val bookId: String,
    val percent: Float,
    val cfi: String = "",
    val paragraph: Int = 0,
    val anchor32: String = "",
    val updatedAt: Long = 0L,
    val deviceId: String = "",
)

data class ProgressConflict(
    val local: ReadingPosition,
    val remote: ReadingPosition,
    val message: String,
)

data class ProgressMergeResult(
    val chosen: ReadingPosition,
    val autoAdvanced: Boolean,
    val conflict: ProgressConflict? = null,
    val history: List<ReadingPosition> = emptyList(),
)

object ProgressMerger {
    const val FORWARD_THRESHOLD = 0.005f // 0.5%
    const val HISTORY_LIMIT = 20

    fun merge(
        local: ReadingPosition,
        remote: ReadingPosition,
        history: List<ReadingPosition> = emptyList(),
    ): ProgressMergeResult {
        require(local.bookId == remote.bookId) { "positions belong to different books" }
        val base = history.takeLast(HISTORY_LIMIT)

        fun older(
            a: ReadingPosition,
            b: ReadingPosition,
        ) = listOf(a, b).minByOrNull { it.updatedAt }!!
        if (local.updatedAt == remote.updatedAt && local.percent == remote.percent && local.cfi == remote.cfi) {
            return ProgressMergeResult(local, autoAdvanced = false, history = base)
        }
        val localActive = local.updatedAt > 0 && remote.updatedAt > 0 && kotlin.math.abs(local.updatedAt - remote.updatedAt) < 10 * 60_000L
        val delta = remote.percent - local.percent
        // Both devices actively read offline in different places -> ask the reader.
        if (localActive &&
            kotlin.math.abs(delta) > FORWARD_THRESHOLD &&
            local.cfi != remote.cfi &&
            local.cfi.isNotEmpty() &&
            remote.cfi.isNotEmpty() &&
            local.percent < 0.995f &&
            remote.percent < 0.995f
        ) {
            // Only a conflict if neither is a strict continuation (same anchor / paragraph overlap is unknown); conservative: conflict when both moved recently.
            return ProgressMergeResult(
                local,
                autoAdvanced = false,
                conflict =
                    ProgressConflict(
                        local,
                        remote,
                        "На ${remote.deviceId.ifEmpty { "другом устройстве" }}: ${(remote.percent * 100).toInt()}%. Перейти или остаться?",
                    ),
                history = base,
            )
        }
        val forward =
            if (remote.percent >
                local.percent + FORWARD_THRESHOLD
            ) {
                remote
            } else if (local.percent >
                remote.percent + FORWARD_THRESHOLD
            ) {
                local
            } else if (local.updatedAt >= remote.updatedAt) {
                local
            } else {
                remote
            }
        val auto = forward === remote && remote.percent > local.percent + FORWARD_THRESHOLD && local.percent > 0f
        val kept = (base + older(local, remote)).distinctBy { it.percent to it.cfi }.takeLast(HISTORY_LIMIT)
        return ProgressMergeResult(forward, autoAdvanced = auto, history = kept)
    }

    /** Time-machine: jump back to a previous position, pushing the current one onto the stack. */
    fun jumpBack(
        current: ReadingPosition,
        history: List<ReadingPosition>,
        index: Int,
    ): Pair<ReadingPosition, List<ReadingPosition>> {
        if (index !in history.indices) return current to history
        val target = history[index]
        val newHistory = (history.filterIndexed { i, _ -> i != index } + current).takeLast(HISTORY_LIMIT)
        return target to newHistory
    }
}

// ----- KOSync (KOReader) protocol -----

object KosyncProtocol {
    fun md5Hex(password: String): String =
        MessageDigest.getInstance("MD5").digest(password.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    data class AuthBody(
        val username: String,
        val password: String,
    )

    data class ProgressBody(
        val document: String,
        val progress: String,
        val percentage: Double,
        val device: String,
        val deviceId: String,
    )

    fun toJson(b: ProgressBody): String =
        "{\"document\":\"${esc(
            b.document,
        )}\",\"progress\":\"${esc(
            b.progress,
        )}\",\"percentage\":${b.percentage},\"device\":\"${esc(b.device)}\",\"device_id\":\"${esc(b.deviceId)}\"}"

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    const val PATH_USERS_CREATE = "/users/create"
    const val PATH_USERS_AUTH = "/users/auth"
    const val PATH_SYNC = "/sync"
}

// ----- WebDAV minimal client -----

data class HttpResult(
    val code: Int,
    val body: ByteArray = ByteArray(0),
    val headers: Map<String, String> = emptyMap(),
)

interface HttpTransport {
    fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
    ): HttpResult
}

class WebDavClient(
    private val baseUrl: String,
    private val username: String,
    private val password: String,
    private val transport: HttpTransport,
) {
    private fun auth(): String = "Basic " + Base64.getEncoder().encodeToString("$username:$password".toByteArray(Charsets.UTF_8))

    private fun url(path: String) = baseUrl.trimEnd('/') + "/" + path.trimStart('/')

    fun propfind(path: String): List<String> {
        val r = transport.request("PROPFIND", url(path), mapOf("Authorization" to auth(), "Depth" to "1"))
        if (r.code !in 200..299) throw IllegalStateException("PROPFIND $path failed: HTTP ${r.code}")
        return Regex("<D:href>([^<]+)</D:href>|<href>([^<]+)</href>", RegexOption.IGNORE_CASE)
            .findAll(String(r.body, Charsets.UTF_8))
            .map {
                it.groupValues[1].ifEmpty { it.groupValues[2] }
            }.toList()
    }

    fun get(path: String): ByteArray? {
        val r = transport.request("GET", url(path), mapOf("Authorization" to auth()))
        return if (r.code ==
            404
        ) {
            null
        } else if (r.code in 200..299) {
            r.body
        } else {
            throw IllegalStateException("GET $path failed: HTTP ${r.code}")
        }
    }

    fun put(
        path: String,
        bytes: ByteArray,
    ): Boolean =
        transport.request("PUT", url(path), mapOf("Authorization" to auth(), "Content-Type" to "application/octet-stream"), bytes).code in
            200..299

    fun mkcol(path: String): Boolean = transport.request("MKCOL", url(path), mapOf("Authorization" to auth())).code in 200..299

    fun delete(path: String): Boolean = transport.request("DELETE", url(path), mapOf("Authorization" to auth())).code in 200..299
}

// ----- Offline outbox -----

enum class OutboxOp { PROGRESS, NOTE_UPSERT, NOTE_DELETE, BOOK_UPLOAD }

data class OutboxItem(
    val id: Long,
    val op: OutboxOp,
    val payloadJson: String,
    val attempts: Int = 0,
    val nextAttemptAt: Long = 0L,
    val createdAt: Long,
)

class SyncOutbox(
    private var nextId: Long = 1,
) {
    private val items = ArrayList<OutboxItem>()

    fun enqueue(
        op: OutboxOp,
        payloadJson: String,
        nowMs: Long,
    ): OutboxItem =
        OutboxItem(nextId++, op, payloadJson, 0, nowMs, nowMs).also {
            items +=
                it
        }

    fun due(
        nowMs: Long,
        limit: Int = 50,
    ): List<OutboxItem> = items.filter { it.nextAttemptAt <= nowMs }.take(limit)

    fun markSuccess(id: Long) {
        items.removeAll { it.id == id }
    }

    fun markFailure(
        id: Long,
        nowMs: Long,
    ): OutboxItem? {
        val idx = items.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val cur = items[idx]
        val updated =
            cur.copy(
                attempts = cur.attempts + 1,
                nextAttemptAt =
                    nowMs + (1000L shl minOf(cur.attempts, 10)),
            )
        items[idx] = updated
        return updated
    }

    fun size(): Int = items.size

    fun snapshot(): List<OutboxItem> = items.toList()

    fun restore(saved: List<OutboxItem>) {
        items.clear()
        items.addAll(saved)
        nextId = (saved.maxOfOrNull { it.id } ?: 0L) + 1
    }
}

// ----- LAN Web-Reader shared models (server routes live in server/omnisync-server) -----

object LanApi {
    const val HEALTH = "/api/health"
    const val LOGIN = "/api/auth/login"
    const val BOOKS = "/api/books"
    const val UPLOAD = "/api/upload"
    const val PROGRESS = "/api/progress"
    const val NOTES = "/api/notes"
    const val WS_SYNC = "/ws/sync"

    fun bookFile(id: String) = "$BOOKS/$id/file"

    fun progress(bookId: String) = "$PROGRESS/$bookId"
}

class SessionStore(
    private val ttlMs: Long = 12 * 3600_000L,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private data class Session(
        val token: String,
        val login: String,
        val expiresAt: Long,
    )

    private val sessions = HashMap<String, Session>()
    private val rng = java.security.SecureRandom()

    @Synchronized fun issue(login: String): String {
        val bytes = ByteArray(24)
        rng.nextBytes(bytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        sessions[token] = Session(token, login, clock() + ttlMs)
        return token
    }

    @Synchronized fun validate(token: String?): String? {
        val s =
            sessions[token] ?: return null
        if (s.expiresAt < clock()) {
            sessions.remove(token)
            return null
        }
        return s.login
    }

    @Synchronized fun revoke(token: String) {
        sessions.remove(token)
    }

    @Synchronized fun revokeAll(login: String) {
        sessions.entries.removeIf { it.value.login == login }
    }

    @Synchronized fun activeCount(): Int = sessions.size
}

val syncJson = Json { ignoreUnknownKeys = true }

fun parseJsonObject(s: String): JsonObject = syncJson.parseToJsonElement(s).jsonObject

fun JsonObject.str(k: String): String = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()

fun JsonObject.dbl(k: String): Double = (this[k] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: 0.0

fun JsonObject.strOrNull(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull

@Suppress("unused")
private fun JsonObject.prim(k: String) = this[k]?.jsonPrimitive
