package com.omniread.updater

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** API #7 — GitHub Releases Updater & Models Mirror. Pure JVM core (usable on Android and in tests). */

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val contentType: String,
)

data class ReleaseInfo(
    val tagName: String,
    val name: String,
    val notes: String,
    val publishedAt: String,
    val prerelease: Boolean,
    val draft: Boolean,
    val htmlUrl: String,
    val assets: List<ReleaseAsset>,
)

data class HttpResponse(
    val code: Int,
    val headers: Map<String, String>,
    val body: ByteArray = ByteArray(0),
) {
    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
}

interface HttpTransport {
    fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponse

    fun download(
        url: String,
        headers: Map<String, String> = emptyMap(),
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> },
    ): ByteArray
}

/** HttpURLConnection-based transport: works on Android (all API levels) and on the JVM. */
class JdkHttpTransport(
    private val timeoutMs: Int = 20_000,
) : HttpTransport {
    private fun open(
        url: String,
        headers: Map<String, String>,
    ): HttpURLConnection {
        var current = URL(url)
        repeat(5) {
            val c = current.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.setRequestProperty("User-Agent", "OmniRead-Updater/1.0 (+https://github.com/thodstein/OmniRead)")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: return c
                current = URL(current, loc)
                c.disconnect()
                return@repeat
            }
            return c
        }
        error("Too many redirects for $url")
    }

    override fun get(
        url: String,
        headers: Map<String, String>,
    ): HttpResponse {
        val c = open(url, headers)
        return try {
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.use { it.readBytes() } ?: ByteArray(0)
            val hs: Map<String, String> =
                c.headerFields.entries.filter { it.key != null }.associate {
                    it.key to
                        it.value.joinToString(
                            ", ",
                        )
                }
            HttpResponse(code, hs, body)
        } finally {
            c.disconnect()
        }
    }

    override fun download(
        url: String,
        headers: Map<String, String>,
        onProgress: (Long, Long) -> Unit,
    ): ByteArray {
        val c = open(url, headers)
        return try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode} while downloading $url")
            val total = c.contentLengthLong
            val out = java.io.ByteArrayOutputStream(if (total in 1..Int.MAX_VALUE) total.toInt() else 8192)
            c.inputStream.use { input -> copy(input, out, total, onProgress) }
            out.toByteArray()
        } finally {
            c.disconnect()
        }
    }
}

internal fun copy(
    input: InputStream,
    out: java.io.OutputStream,
    total: Long,
    onProgress: (Long, Long) -> Unit,
) {
    val buf = ByteArray(64 * 1024)
    var done = 0L
    var lastReport = 0L
    while (true) {
        val n = input.read(buf)
        if (n < 0) break
        out.write(buf, 0, n)
        done += n
        if (done - lastReport >= 256 * 1024 || done == total) {
            onProgress(done, total)
            lastReport = done
        }
    }
    onProgress(done, total)
}

object GitHubReleasesClient {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    private const val API = "https://api.github.com"

    fun latestRelease(
        transport: HttpTransport,
        owner: String,
        repo: String,
        etag: String? = null,
    ): Pair<ReleaseInfo?, String?> {
        val headers =
            buildMap {
                put("Accept", "application/vnd.github+json")
                put("X-GitHub-Api-Version", "2022-11-28")
                if (!etag.isNullOrBlank()) put("If-None-Match", etag)
            }
        val resp = transport.get("$API/repos/$owner/$repo/releases/latest", headers)
        if (resp.code == 304) return null to etag
        if (resp.code != 200) error("GitHub Releases API returned HTTP ${resp.code}")
        val obj = json.parseToJsonElement(resp.body.decodeToString()).jsonObject
        return parseRelease(obj) to resp.header("ETag")
    }

    fun releaseByTag(
        transport: HttpTransport,
        owner: String,
        repo: String,
        tag: String,
    ): ReleaseInfo {
        val resp = transport.get("$API/repos/$owner/$repo/releases/tags/$tag", mapOf("Accept" to "application/vnd.github+json"))
        if (resp.code != 200) error("GitHub Releases API returned HTTP ${resp.code} for tag $tag")
        return parseRelease(json.parseToJsonElement(resp.body.decodeToString()).jsonObject)
    }

    fun parseRelease(obj: JsonObject): ReleaseInfo =
        ReleaseInfo(
            tagName = obj["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            notes = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            publishedAt = obj["published_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            prerelease = obj["prerelease"]?.jsonPrimitive?.booleanOrNull ?: false,
            draft = obj["draft"]?.jsonPrimitive?.booleanOrNull ?: false,
            htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            assets =
                (obj["assets"] as? JsonArray)?.mapNotNull { a ->
                    val o = a as? JsonObject ?: return@mapNotNull null
                    val asset =
                        ReleaseAsset(
                            name = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            downloadUrl = o["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            sizeBytes = o["size"]?.jsonPrimitive?.longOrNull ?: 0L,
                            contentType = o["content_type"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        )
                    asset.takeIf { it.name.isNotEmpty() && it.downloadUrl.startsWith("https://") }
                } ?: emptyList(),
        )
}

// ---------------------------------------------------------------------------------------------
// Versions
// ---------------------------------------------------------------------------------------------

data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        val core = compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })
        if (core != 0) return core
        if (preRelease == null && other.preRelease == null) return 0
        if (preRelease == null) return 1
        if (other.preRelease == null) return -1
        val a = preRelease.split('.')
        val b = other.preRelease.split('.')
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrNull(i) ?: return -1
            val y = b.getOrNull(i) ?: return 1
            val xn = x.toIntOrNull()
            val yn = y.toIntOrNull()
            val c =
                when {
                    xn != null && yn != null -> xn.compareTo(yn)
                    xn != null -> -1
                    yn != null -> 1
                    else -> x.compareTo(y)
                }
            if (c != 0) return c
        }
        return 0
    }

    override fun toString(): String = "$major.$minor.$patch" + (preRelease?.let { "-$it" } ?: "")

    companion object {
        private val RE = Regex("""^v?(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.-]+))?""")

        fun parse(text: String): SemVer? {
            val m = RE.find(text.trim()) ?: return null
            return SemVer(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt(), m.groupValues[4].ifEmpty { null })
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Asset selection
// ---------------------------------------------------------------------------------------------

enum class Edition { FULL, EINK_LITE }

enum class Abi { ARM64_V8A, ARMEABI_V7A, X86_64, UNIVERSAL }

object AssetSelector {
    const val APK_ARM64 = "OmniRead-arm64-v8a.apk"
    const val APK_EINK_LITE = "OmniRead-eink-lite.apk"
    const val APK_UNIVERSAL = "OmniRead-universal.apk"
    const val SUMS = "SHA256SUMS.txt"

    fun selectApk(
        assets: List<ReleaseAsset>,
        edition: Edition,
        abi: Abi,
    ): ReleaseAsset? {
        val preferred =
            when {
                edition == Edition.EINK_LITE -> listOf(APK_EINK_LITE, APK_UNIVERSAL)
                abi == Abi.ARM64_V8A -> listOf(APK_ARM64, APK_UNIVERSAL)
                abi == Abi.UNIVERSAL -> listOf(APK_UNIVERSAL, APK_ARM64)
                else -> listOf(APK_UNIVERSAL)
            }
        for (name in preferred) assets.firstOrNull { it.name == name }?.let { return it }
        return assets.firstOrNull { it.name.startsWith("OmniRead-") && it.name.endsWith(".apk") }
    }

    fun selectSums(assets: List<ReleaseAsset>): ReleaseAsset? = assets.firstOrNull { it.name == SUMS }
}

// ---------------------------------------------------------------------------------------------
// Checksums, verification, checking, downloading
// ---------------------------------------------------------------------------------------------

object Sha256 {
    fun hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun hex(file: File): String =
        file.inputStream().use { input ->
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }

    fun matches(
        expectedHex: String,
        actualHex: String,
    ): Boolean {
        val a = expectedHex.trim().lowercase().toByteArray()
        val b = actualHex.trim().lowercase().toByteArray()
        return a.size == b.size && MessageDigest.isEqual(a, b)
    }

    /** Parses sha256sum output: "<64 hex>  <filename>" per line; ignores comments/blank lines. */
    fun parseSumsFile(text: String): Map<String, String> =
        text
            .lineSequence()
            .mapNotNull { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@mapNotNull null
                val m = Regex("""^([0-9a-fA-F]{64})\s+\*?(.+)$""").find(line) ?: return@mapNotNull null
                m.groupValues[2].trim().removePrefix("./") to m.groupValues[1].lowercase()
            }.toMap()
}

sealed interface UpdateStatus {
    data object UpToDate : UpdateStatus

    data class Available(
        val release: ReleaseInfo,
        val apk: ReleaseAsset,
        val sums: ReleaseAsset?,
        val newVersion: SemVer,
    ) : UpdateStatus

    data class Failed(
        val message: String,
    ) : UpdateStatus
}

class UpdateChecker(
    private val transport: HttpTransport,
    private val owner: String = "thodstein",
    private val repo: String = "OmniRead",
    private val currentVersion: String,
    private val edition: Edition = Edition.FULL,
    private val abi: Abi = Abi.ARM64_V8A,
    private val allowPrerelease: Boolean = false,
) {
    fun check(etag: String? = null): Pair<UpdateStatus, String?> {
        return try {
            val fetched =
                GitHubReleasesClient.latestRelease(transport, owner, repo, etag)
                    ?: return UpdateStatus.UpToDate to etag
            val release = fetched.first ?: return UpdateStatus.UpToDate to etag
            val newEtag = fetched.second
            if (release.draft) return UpdateStatus.UpToDate to newEtag
            val current = SemVer.parse(currentVersion) ?: return UpdateStatus.Failed("Bad current version: $currentVersion") to newEtag
            val candidate = SemVer.parse(release.tagName) ?: return UpdateStatus.Failed("Bad release tag: ${release.tagName}") to newEtag
            if (candidate <= current) return UpdateStatus.UpToDate to newEtag
            if (release.prerelease && !allowPrerelease && current.preRelease == null) return UpdateStatus.UpToDate to newEtag
            val apk =
                AssetSelector.selectApk(release.assets, edition, abi)
                    ?: return UpdateStatus.Failed("No APK asset for $edition/$abi in ${release.tagName}") to newEtag
            val sums = AssetSelector.selectSums(release.assets)
            UpdateStatus.Available(release, apk, sums, candidate) to newEtag
        } catch (e: Exception) {
            UpdateStatus.Failed(e.message ?: e.javaClass.simpleName) to etag
        }
    }
}

/** Verifies APK signing certificate fingerprint. Android impl uses PackageManager; JVM impl can delegate to apksigner. */
fun interface CertificateVerifier {
    /** Returns lowercase hex SHA-256 of the signing certificate, or null when unavailable. */
    fun sha256Fingerprint(apk: ByteArray): String?
}

data class DownloadedUpdate(
    val file: File,
    val sha256: String,
    val verified: Boolean,
)

class UpdateDownloader(
    private val transport: HttpTransport,
) {
    /**
     * Downloads [apk] with progress, resolves expected SHA-256 from [sums] (when present) and verifies the bytes.
     * Returns DownloadedUpdate(verified=false) when no checksum is published — caller must refuse to install.
     */
    fun download(
        apk: ReleaseAsset,
        sums: ReleaseAsset?,
        target: File,
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> },
    ): DownloadedUpdate {
        val expected: String? =
            sums?.let { s ->
                val text = transport.download(s.downloadUrl).decodeToString()
                Sha256.parseSumsFile(text)[apk.name]
            }
        val bytes = transport.download(apk.downloadUrl, onProgress = onProgress)
        target.parentFile?.mkdirs()
        FileOutputStream(target).use { it.write(bytes) }
        val actual = Sha256.hex(bytes)
        return DownloadedUpdate(target, actual, expected != null && Sha256.matches(expected, actual))
    }
}

/** Models mirror: resolves `models-v1` release assets and verifies SHA-256 from assets/models_manifest.json. */
data class ModelArtifact(
    val id: String,
    val file: String,
    val sha256: String,
    val bytes: Long,
    val license: String,
    val flavor: String,
)

class ModelsMirrorClient(
    private val transport: HttpTransport,
    private val owner: String = "thodstein",
    private val repo: String = "OmniRead",
    private val tag: String = "models-v1",
) {
    fun mirrorAssets(): List<ReleaseAsset> = GitHubReleasesClient.releaseByTag(transport, owner, repo, tag).assets

    fun resolve(
        artifact: ModelArtifact,
        assets: List<ReleaseAsset> = mirrorAssets(),
    ): ReleaseAsset? =
        assets.firstOrNull {
            it.name ==
                artifact.file
        }

    fun verify(
        artifact: ModelArtifact,
        data: ByteArray,
    ): Boolean = artifact.sha256.length == 64 && Sha256.matches(artifact.sha256, Sha256.hex(data))
}
