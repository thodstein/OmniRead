package com.omniread.catalog

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** API #1 — Unified Book Catalog: OPDS 1.2/2.0, Legado JSON sources, .inpx index, mirrors, DoH, Series Radar. */

class CatalogParseException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class SourceUnavailableException(
    message: String,
) : Exception(message)

data class CatalogEntry(
    val title: String,
    val author: String = "",
    val id: String = "",
    val href: String = "",
    val format: String = "",
    val coverUrl: String = "",
    val series: String = "",
)

data class CatalogFeed(
    val title: String,
    val entries: List<CatalogEntry>,
    val nextUrl: String? = null,
    val searchTemplate: String? = null,
    val opdsVersion: String = "1.2",
)

object OpdsParser {
    private fun resolve(
        base: String,
        href: String,
    ): String =
        when {
            href.startsWith("http://") || href.startsWith("https://") -> href
            href.startsWith("/") -> {
                val m = Regex("^(https?://[^/]+)").find(base) ?: return href
                m.groupValues[1] + href
            }
            else -> base.substringBeforeLast('/', "") + "/" + href
        }

    fun parse(
        bytes: ByteArray,
        baseUrl: String,
    ): CatalogFeed {
        val text = String(bytes, StandardCharsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return if (text.startsWith("{")) parseOpds2(text, baseUrl) else parseAtom(bytes, baseUrl)
    }

    private fun parseAtom(
        bytes: ByteArray,
        baseUrl: String,
    ): CatalogFeed {
        try {
            val f =
                DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = false
                    isExpandEntityReferences = false
                }
            val db = f.newDocumentBuilder()
            db.setEntityResolver { _, _ -> org.xml.sax.InputSource(ByteArrayInputStream(ByteArray(0))) }
            val root = db.parse(ByteArrayInputStream(bytes)).documentElement
            val feedTitle =
                root
                    .getElementsByTagName("title")
                    .item(0)
                    ?.textContent
                    ?.trim()
                    .orEmpty()
            val entries = ArrayList<CatalogEntry>()
            val nl = root.getElementsByTagName("entry")
            for (i in 0 until nl.length) {
                val e = nl.item(i) as? Element ?: continue
                val links = e.getElementsByTagName("link")
                var href = ""
                var type = ""
                var cover = ""
                for (j in 0 until links.length) {
                    val l = links.item(j) as? Element ?: continue
                    val rel = l.getAttribute("rel")
                    val t = l.getAttribute("type")
                    val h = l.getAttribute("href")
                    if (rel == "http://opds-spec.org/image" ||
                        rel == "http://opds-spec.org/image/thumbnail"
                    ) {
                        if (cover.isEmpty()) cover = resolve(baseUrl, h)
                    } else if (t.contains("opds_catalog") || rel == "subsection") { // navigation entry
                    } else if (href.isEmpty() &&
                        h.isNotEmpty() &&
                        (
                            t.contains("epub") ||
                                t.contains("fb2") ||
                                t.contains("pdf") ||
                                t.contains("text/html") ||
                                t.contains("application/atom") ||
                                t.isEmpty()
                        )
                    ) {
                        href = resolve(baseUrl, h)
                        type = t
                    }
                }
                if (href.isEmpty()) {
                    for (j in 0 until links.length) {
                        val l =
                            links.item(j) as? Element ?: continue
                        if (l.getAttribute("href").isNotEmpty()) {
                            href =
                                resolve(baseUrl, l.getAttribute("href"))
                            type = l.getAttribute("type")
                            break
                        }
                    }
                }
                val title = directText(e, "title")
                val authorEl = e.getElementsByTagName("author").item(0) as? Element
                val author = authorEl?.let { directText(it, "name") }.orEmpty()
                val id = directText(e, "id")
                entries += CatalogEntry(title, author, id, href, normalizeFormat(type, href), cover)
            }
            val feedLinks = root.getElementsByTagName("link")
            var next: String? = null
            var search: String? = null
            for (j in 0 until feedLinks.length) {
                val l = feedLinks.item(j) as? Element ?: continue
                if (l.parentNode == root) {
                    when (l.getAttribute("rel")) {
                        "next" -> next = resolve(baseUrl, l.getAttribute("href"))
                        "search" -> search = resolve(baseUrl, l.getAttribute("href"))
                    }
                }
            }
            return CatalogFeed(feedTitle, entries, next, search, "1.2")
        } catch (e: Exception) {
            throw CatalogParseException("OPDS 1.2 parse failed: ${e.message}", e)
        }
    }

    private fun directText(
        parent: Element,
        tag: String,
    ): String {
        val nl = parent.childNodes
        for (i in 0 until nl.length) {
            val n = nl.item(i)
            if (n is Element &&
                n.tagName.equals(tag, true)
            ) {
                return n.textContent
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    .orEmpty()
            }
        }
        return ""
    }

    private fun normalizeFormat(
        type: String,
        href: String,
    ): String =
        when {
            type.contains("epub") -> "EPUB"
            type.contains("fb2") -> "FB2"
            type.contains("pdf") -> "PDF"
            type.contains("zip") -> "ZIP"
            href.lowercase().endsWith(".epub") -> "EPUB"
            href.lowercase().endsWith(".fb2") -> "FB2"
            href.lowercase().endsWith(".pdf") -> "PDF"
            type.contains("opds_catalog") || type.contains("opds-catalog") -> "NAVIGATION"
            else -> type.substringAfterLast('/')
        }

    private fun parseOpds2(
        text: String,
        baseUrl: String,
    ): CatalogFeed {
        try {
            val root = Json.parseToJsonElement(text).jsonObject
            val title =
                (root["metadata"] as? JsonObject)
                    ?.get("title")
                    ?.let {
                        (it as? JsonPrimitive)?.contentOrNull
                            ?: (it as? JsonObject)?.get("en")?.let { (it as? JsonPrimitive)?.contentOrNull }
                    }.orEmpty()
            val links = (root["links"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
            val next = links.firstOrNull { it.str("rel") == "next" }?.str("href")?.let { resolve(baseUrl, it) }
            val search = links.firstOrNull { it.str("rel") == "search" }?.str("href")?.let { resolve(baseUrl, it) }
            val entries =
                (root["publications"] as? JsonArray)
                    ?.mapNotNull { p ->
                        val o = p as? JsonObject ?: return@mapNotNull null
                        val md = o["metadata"] as? JsonObject ?: JsonObject(emptyMap())
                        val et =
                            (md["title"] as? JsonPrimitive)?.contentOrNull
                                ?: ((md["title"] as? JsonObject)?.values?.firstOrNull() as? JsonPrimitive)?.contentOrNull.orEmpty()
                        val author =
                            (
                                ((md["author"] as? JsonPrimitive)?.contentOrNull)
                                    ?: ((md["author"] as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull
                                    ?: ((md["author"] as? JsonArray)?.firstOrNull() as? JsonObject)?.str("name")
                            ).orEmpty()
                        val plinks = (o["links"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                        val acq =
                            plinks.firstOrNull { l ->
                                l.str("rel").contains("acquisition") ||
                                    l.str("type").contains("epub") ||
                                    l.str("type").contains("fb2")
                            }
                                ?: plinks.firstOrNull()
                        val img = plinks.firstOrNull { it.str("rel").contains("image") }
                        CatalogEntry(
                            et,
                            author,
                            (md["identifier"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                            acq
                                ?.str("href")
                                ?.let {
                                    resolve(baseUrl, it)
                                }.orEmpty(),
                            normalizeFormat(acq?.str("type").orEmpty(), acq?.str("href").orEmpty()),
                            img
                                ?.str("href")
                                ?.let {
                                    resolve(baseUrl, it)
                                }.orEmpty(),
                        )
                    }.orEmpty()
            return CatalogFeed(title, entries, next, search, "2.0")
        } catch (e: Exception) {
            throw CatalogParseException("OPDS 2.0 parse failed: ${e.message}", e)
        }
    }

    private fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
}

// ---------------------------------------------------------------------------------------------
// Legado JSON Book Sources
// ---------------------------------------------------------------------------------------------

data class LegadoRuleSearch(
    val bookList: String,
    val name: String,
    val author: String,
    val bookUrl: String,
    val coverUrl: String,
)

data class LegadoBookSource(
    val bookSourceName: String,
    val bookSourceUrl: String,
    val bookSourceGroup: String,
    val enabled: Boolean,
    val searchUrl: String,
    val ruleSearch: LegadoRuleSearch,
    val raw: String,
)

object LegadoSourceParser {
    fun parse(json: String): LegadoBookSource {
        val o =
            try {
                Json.parseToJsonElement(json).jsonObject
            } catch (
                e: Exception,
            ) {
                throw CatalogParseException("Legado JSON parse failed: ${e.message}", e)
            }
        val name = o["bookSourceName"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val url = o["bookSourceUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val searchUrl = o["searchUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val rs = o["ruleSearch"] as? JsonObject ?: throw CatalogParseException("Legado source '$name' has no ruleSearch")
        if (name.isBlank() ||
            url.isBlank() ||
            searchUrl.isBlank()
        ) {
            throw CatalogParseException("Legado source missing bookSourceName/bookSourceUrl/searchUrl")
        }
        val rule =
            LegadoRuleSearch(
                bookList = rs["bookList"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                name = rs["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                author = rs["author"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                bookUrl = rs["bookUrl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                coverUrl = rs["coverUrl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        return LegadoBookSource(
            name,
            url,
            o["bookSourceGroup"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            o["enabled"]?.jsonPrimitive?.booleanOrNull ?: true,
            searchUrl,
            rule,
            json,
        )
    }

    /** Builds the search URL for a keyword and page. Supports {{key}}/{{page}} (Legado) and %s-style single placeholder. */
    fun buildSearchUrl(
        source: LegadoBookSource,
        key: String,
        page: Int = 1,
    ): String {
        val encoded = java.net.URLEncoder.encode(key, "UTF-8")
        val enc = if (source.searchUrl.contains("%s")) source.searchUrl else source.searchUrl
        var out = enc.replace("{{key}}", encoded).replace("{{searchKey}}", encoded).replace("{{page}}", page.toString())
        if (out.contains("%s")) {
            out = out.replace("%s", encoded)
        } else if (out == source.searchUrl &&
            !source.searchUrl.contains("{{key}}") &&
            !source.searchUrl.contains("%s") &&
            source.ruleSearch.name.isEmpty()
        ) {
            out = out + encoded
        } else if (out == source.searchUrl && !source.searchUrl.contains("{{key}}") && !source.searchUrl.contains("%s")) {
            out = out + encoded
        }
        return out
    }
}

data class LegadoSearchResult(
    val name: String,
    val author: String = "",
    val bookUrl: String = "",
    val coverUrl: String = "",
    val sourceName: String = "",
)

object LegadoRuleEngine {
    /** Applies a tiny selector subset used by ruleSearch: "css" or "css@href" / "css@src" against simple HTML. */
    fun extract(
        html: String,
        rule: String,
    ): List<String> {
        if (rule.isBlank()) return emptyList()
        val attr = if (rule.contains('@')) rule.substringAfterLast('@') else null
        val css = rule.substringBeforeLast('@', rule).trim()
        val tag = css.substringBefore('.').substringBefore('#').substringBefore(':').trim()
        val cls = if (css.contains('.')) css.substringAfter('.').substringBefore('.').substringBefore('#').substringBefore(':').trim() else ""
        val tagPattern = if (tag.isEmpty() || tag == "*") "[a-zA-Z][a-zA-Z0-9]*" else Regex.escape(tag)
        val isVoid = tag.lowercase() in setOf("img", "br", "hr", "meta", "link", "input", "source")
        val re = Regex("(?is)<(" + tagPattern + ")\\b([^>]*)>(.*?)</\\1>")
        val voidRe = Regex("(?is)<(" + tagPattern + ")\\b([^>]*?)/?>")
        val out = ArrayList<String>()
        val matches =
            if (isVoid) {
                voidRe.findAll(html).map { arrayOf(it.groupValues[1], it.groupValues[2], "") }
            } else {
                re.findAll(html).map { arrayOf(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
            }
        for (m in matches) {
            val attrs = m[1]
            val inner = m[2]
            if (cls.isNotEmpty()) {
                val classAttr = Regex("(?i)class\\s*=\\s*[\"']([^\"']*)[\"']").find(attrs)?.groupValues?.get(1).orEmpty()
                if (cls !in classAttr.split(Regex("\\s+"))) continue
            }
            out +=
                if (attr != null) {
                    Regex("(?i)" + Regex.escape(attr) + "\\s*=\\s*[\"']([^\"']*)[\"']")
                        .find(attrs)
                        ?.groupValues
                        ?.get(1)
                        .orEmpty()
                } else {
                    inner.replace(Regex("<[^>]+>"), "").trim()
                }
        }
        return out.filter { it.isNotEmpty() }
    }

    /** Splits an HTML search-results page into blocks by bookList (tag + optional .class) and applies ruleSearch fields. */
    fun search(
        html: String,
        source: LegadoBookSource,
        baseUrl: String = source.bookSourceUrl,
    ): List<LegadoSearchResult> {
        val blocks = blocks(html, source.ruleSearch.bookList)
        val out = LinkedHashMap<String, LegadoSearchResult>()
        for (b in blocks) {
            val name = pick(b, source.ruleSearch.name).ifBlank { pick(b, "a") }
            if (name.isBlank()) continue
            val author = pick(b, source.ruleSearch.author)
            val rawUrl = pick(b, source.ruleSearch.bookUrl).ifBlank { pick(b, "a@href") }
            val cover = pick(b, source.ruleSearch.coverUrl).ifBlank { pick(b, "img@src") }
            val url = resolveUrl(baseUrl, rawUrl)
            val res = LegadoSearchResult(name.trim(), author.trim(), url, resolveUrl(baseUrl, cover), source.bookSourceName)
            out.putIfAbsent(res.name + "|" + res.bookUrl, res)
        }
        return out.values.toList()
    }

    private fun pick(block: String, rule: String): String = if (rule.isBlank()) "" else extract(block, rule).firstOrNull { it.isNotBlank() }.orEmpty()

    private fun blocks(html: String, selector: String): List<String> {
        val sel = selector.trim()
        if (sel.isEmpty()) return listOf(html)
        val tag = sel.substringBefore('.').substringBefore('#').substringBefore(':').ifBlank { "li" }
        val cls = if (sel.contains('.')) sel.substringAfter('.').substringBefore('.').substringBefore(':').trim() else ""
        val re = Regex("(?is)<" + tag + "\\b([^>]*)>(.*?)</" + tag + ">")
        return re.findAll(html).mapNotNull { m ->
            if (cls.isEmpty()) return@mapNotNull m.value
            val attrs = m.groupValues[1]
            val classAttr = Regex("(?i)class\\s*=\\s*[\"']([^\"']*)[\"']").find(attrs)?.groupValues?.get(1).orEmpty()
            if (cls in classAttr.split(Regex("\\s+"))) m.value else null
        }.toList()
    }

    private fun resolveUrl(base: String, href: String): String {
        if (href.isBlank()) return ""
        if (href.startsWith("http://") || href.startsWith("https://")) return href
        return try { java.net.URI(base).resolve(href).toString() } catch (_: Exception) { href }
    }

    private fun classTags(selector: String): List<String> {
        val cls = selector.substringAfter('.', "")
        if (cls.isEmpty()) return listOf(selector.substringBefore('.').ifEmpty { "a" })
        return listOf("li", "div", "a", "span", "h1", "h2", "h3", "p")
    }
}

// ---------------------------------------------------------------------------------------------
// .inpx index (600k+ books): zip of *.inp, UTF-8 lines with \u0004-separated fields
// ---------------------------------------------------------------------------------------------

data class InpxRecord(
    val author: String,
    val genre: String,
    val title: String,
    val series: String,
    val seriesNo: String,
    val file: String,
    val libId: String,
    val deleted: Boolean = false,
) {
    val key: String get() = "$author::$title"
}

object InpxIndex {
    fun parseInp(text: String): List<InpxRecord> =
        text
            .lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val f = line.split('\u0004')
                if (f.size < 6) return@mapNotNull null
                InpxRecord(
                    author = f.getOrElse(0) { "" }.trim(),
                    genre = f.getOrElse(1) { "" }.trim(),
                    title = f.getOrElse(2) { "" }.trim(),
                    series = f.getOrElse(3) { "" }.trim(),
                    seriesNo = f.getOrElse(4) { "" }.trim(),
                    file = f.getOrElse(5) { "" }.trim(),
                    libId = f.getOrElse(6) { "" }.trim(), deleted = f.getOrElse(7) { "" }.trim() == "1" || f.getOrElse(12) { "" }.trim() == "1",
)
            }.toList()

    /** Reads .inp members from an .inpx zip (streaming over entries, skipping unknown files). */
    fun parseInpxZip(
        zipBytes: ByteArray,
        maxEntries: Int = 200_000,
    ): List<InpxRecord> {
        val out = ArrayList<InpxRecord>()
        var count = 0
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                if (e.isDirectory || !e.name.lowercase().endsWith(".inp")) continue
                val bos = ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = zin.read(buf)
                    if (n < 0) break
                    bos.write(buf, 0, n)
                }
                for (r in parseInp(String(bos.toByteArray(), StandardCharsets.UTF_8))) {
                    out += r
                    count++
                    if (count >=
                        maxEntries
                    ) {
                        return out
                    }
                }
            }
        }
        return out
    }

    fun search(
        records: List<InpxRecord>,
        query: String,
        limit: Int = 50,
    ): List<InpxRecord> {
        val tokens = query.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()
        return records
            .asSequence()
            .filter { !it.deleted }
            .filter { r ->
                val hay = (r.author + " " + r.title + " " + r.series + " " + r.genre).lowercase()
                tokens.all { hay.contains(it) }
            }.take(limit)
            .toList()
    }
}

// ---------------------------------------------------------------------------------------------
// Mirror resolver + Series Radar + DoH
// ---------------------------------------------------------------------------------------------

class MirrorResolver(
    private val maxFailures: Int = 2,
    private val cooldownMs: Long = 60_000,
) {
    private val failures = HashMap<String, Int>()
    private val blockedUntil = HashMap<String, Long>()

    @Synchronized
    fun next(
        mirrors: List<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        if (mirrors.isEmpty()) throw SourceUnavailableException("No mirrors configured")
        val available = mirrors.filter { (blockedUntil[it] ?: 0L) <= nowMs }
        if (available.isEmpty()) throw SourceUnavailableException("All mirrors are cooling down")
        return available.minByOrNull { failures[it] ?: 0 } ?: available.first()
    }

    @Synchronized
    fun recordFailure(
        url: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val n = (failures[url] ?: 0) + 1
        failures[url] = n
        if (n >= maxFailures) blockedUntil[url] = nowMs + cooldownMs
    }

    @Synchronized
    fun recordSuccess(url: String) {
        failures[url] = 0
        blockedUntil.remove(url)
    }

    @Synchronized
    fun health(url: String): Int = failures[url] ?: 0
}

data class RadarEvent(
    val sourceUrl: String,
    val bookUrl: String,
    val title: String,
    val author: String,
    val reason: String,
)

object SeriesRadar {
    /** Diffs new entries against known keys; reports new books of watched authors or series, or new chapters (same bookUrl). */
    fun diff(
        sourceUrl: String,
        knownKeys: Set<String>,
        knownBookUrls: Set<String>,
        entries: List<CatalogEntry>,
        watchAuthors: Set<String>,
        watchSeries: Set<String>,
    ): List<RadarEvent> {
        val events = ArrayList<RadarEvent>()
        for (e in entries) {
            val key = (e.author.lowercase() + "::" + e.title.lowercase()).trim()
            if (key in knownKeys) continue
            val authorWatch = watchAuthors.any { it.isNotBlank() && e.author.lowercase().contains(it.lowercase()) }
            val seriesWatch =
                watchSeries.any {
                    it.isNotBlank() &&
                        (e.series.lowercase().contains(it.lowercase()) || e.title.lowercase().contains(it.lowercase()))
                }
            val chapterUpdate = e.href.isNotBlank() && e.href in knownBookUrls && e.title.isNotBlank()
            if (authorWatch || seriesWatch || chapterUpdate) {
                events +=
                    RadarEvent(
                        sourceUrl,
                        e.href,
                        e.title,
                        e.author,
                        when {
                            chapterUpdate -> "new-chapter"
                            authorWatch -> "watched-author"
                            else -> "watched-series"
                        },
                    )
            }
        }
        return events
    }
}

/** RFC 8484 DNS-over-HTTPS wire format helper (application/dns-message). */
object DohCodec {
    const val MIME = "application/dns-message"
    const val CLOUDFLARE = "https://cloudflare-dns.com/dns-query"
    const val QUAD9 = "https://dns.quad9.net/dns-query"
    const val TYPE_A = 1
    const val TYPE_AAAA = 28

    fun buildQuery(
        host: String,
        type: Int = TYPE_A,
        id: Int = 0,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write((id shr 8) and 0xFF)
        out.write(id and 0xFF)
        out.write(0x01)
        out.write(0x00) // standard query, recursion desired
        out.write(0)
        out.write(1) // QDCOUNT=1
        out.write(0)
        out.write(0)
        out.write(0)
        out.write(0)
        out.write(0)
        out.write(0)
        for (label in host.trimEnd('.').split('.')) {
            val b = label.toByteArray(StandardCharsets.US_ASCII)
            require(b.size in 1..63) { "invalid DNS label: $label" }
            out.write(b.size)
            out.write(b)
        }
        out.write(0)
        out.write((type shr 8) and 0xFF)
        out.write(type and 0xFF)
        out.write(0)
        out.write(1) // IN
        return out.toByteArray()
    }

    /** Minimal parser: returns A/AAAA rdata as strings; handles name compression pointers. */
    fun parseAnswers(msg: ByteArray): List<String> {
        if (msg.size < 12) return emptyList()
        val qd = u16(msg, 4)
        val an = u16(msg, 6)
        var pos = 12

        fun skipName(p0: Int): Int {
            var p = p0
            while (p <
                msg.size
            ) {
                val len =
                    msg[p].toInt() and 0xFF
                if (len == 0) return p + 1
                if (len and 0xC0 == 0xC0) return p + 2
                p += 1 + len
            }
            return p
        }
        repeat(qd) { pos = skipName(pos) + 4 }
        val answers = ArrayList<String>()
        repeat(an) {
            if (pos >= msg.size) return answers
            pos = skipName(pos)
            if (pos + 10 > msg.size) return answers
            val type = u16(msg, pos)
            val ttl = u16(msg, pos + 4)
            val rdlen = u16(msg, pos + 8)
            pos += 10
            if (pos + rdlen > msg.size) return answers
            when (type) {
                1 -> if (rdlen == 4) answers += (0..3).joinToString(".") { (msg[pos + it].toInt() and 0xFF).toString() }
                28 -> if (rdlen == 16) answers += (0 until 16 step 2).joinToString(":") { "%x".format(u16(msg, pos + it)) }
            }
            pos += rdlen
            if (ttl == 0 && false) Unit
        }
        return answers
    }

    private fun u16(
        b: ByteArray,
        i: Int,
    ): Int = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
}

/** Query-string GET form used by some DoH servers: ?dns=<base64url> */
fun DohCodec.toGetUrl(
    query: ByteArray,
    endpoint: String = CLOUDFLARE,
): String =
    endpoint + "?dns=" +
        java.util.Base64
            .getUrlEncoder()
            .withoutPadding()
            .encodeToString(query)
