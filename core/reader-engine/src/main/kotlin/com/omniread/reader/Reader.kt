package com.omniread.reader

import com.omniread.utility.BookDoctor
import com.omniread.utility.TextEncoding
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** Reader engine: all-format book parsing (EPUB, FB2/FB2.ZIP, PDF, TXT/MD, DOCX, CBZ). DJVU/MOBI/AZW3 go through native adapters in `full`. */
enum class BookFormat(
    val extensions: List<String>,
) {
    EPUB(listOf("epub")),
    FB2(listOf("fb2")),
    FB2_ZIP(listOf("fb2.zip", "fb2z")),
    PDF(listOf("pdf")),
    DJVU(listOf("djvu", "djv")),
    MOBI(listOf("mobi", "prc")),
    AZW3(listOf("azw3", "azw")),
    TXT(listOf("txt")),
    MARKDOWN(listOf("md", "markdown")),
    DOCX(listOf("docx")),
    CBZ(listOf("cbz")),
    CBR(listOf("cbr")),
    CBT(listOf("cbt")),
}

data class Chapter(
    val title: String,
    val text: String,
    val isHtml: Boolean = false,
)

data class BookDocument(
    val title: String,
    val author: String,
    val format: BookFormat,
    val chapters: List<Chapter>,
    val encoding: TextEncoding = TextEncoding.UTF8,
    val notes: List<String> = emptyList(),
) {
    val fullText: String get() = chapters.joinToString("\n\n") { it.text }
}

class UnsupportedFormatException(
    format: BookFormat,
    reason: String,
) : Exception("$format: $reason")

class BookParseException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

object FormatDetector {
    fun byFileName(name: String): BookFormat? {
        val n = name.lowercase()
        if (n.endsWith(".fb2.zip")) return BookFormat.FB2_ZIP
        val ext = n.substringAfterLast('.', "")
        return BookFormat.entries.firstOrNull { ext in it.extensions }
    }

    fun byMagic(
        name: String,
        bytes: ByteArray,
    ): BookFormat? {
        val head = String(bytes, 0, minOf(bytes.size, 8), StandardCharsets.ISO_8859_1)
        if (head.startsWith("%PDF-")) return BookFormat.PDF
        if (head.startsWith("AT&TFORM")) return BookFormat.DJVU
        if (bytes.size > 60 &&
            String(bytes, 60, minOf(8, bytes.size - 60), StandardCharsets.ISO_8859_1).startsWith("BOOKMOBI")
        ) {
            return if (byFileName(name) == BookFormat.AZW3) BookFormat.AZW3 else BookFormat.MOBI
        }
        if (bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            val byName = byFileName(name)
            if (byName != null) return byName
            val first = zipEntries(bytes).keys.firstOrNull()?.lowercase() ?: ""
            return when {
                first.contains("word/document.xml") -> BookFormat.DOCX
                first.endsWith(".fb2") -> BookFormat.FB2_ZIP
                else -> BookFormat.EPUB
            }
        }
        val textHead = String(bytes, 0, minOf(bytes.size, 512), StandardCharsets.ISO_8859_1).lowercase()
        if (textHead.contains("<fictionbook")) return BookFormat.FB2
        return byFileName(name)
    }

    internal fun zipEntries(
        bytes: ByteArray,
        maxEntryBytes: Int = 64 * 1024 * 1024,
    ): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                if (e.isDirectory) continue
                val buf = ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                while (true) {
                    val n = zin.read(chunk)
                    if (n <
                        0
                    ) {
                        break
                    }
                    if (buf.size() + n > maxEntryBytes) break
                    buf.write(chunk, 0, n)
                }
                out[e.name] = buf.toByteArray()
            }
        }
        return out
    }
}

object BookParser {
    private val parserFactory =
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
        }

    fun parse(
        fileName: String,
        bytes: ByteArray,
    ): BookDocument {
        val format =
            FormatDetector.byMagic(fileName, bytes) ?: throw UnsupportedFormatException(BookFormat.TXT, "unknown format for $fileName")
        return parse(format, bytes)
    }

    fun parse(
        format: BookFormat,
        bytes: ByteArray,
    ): BookDocument =
        when (format) {
            BookFormat.FB2 -> parseFb2(bytes)
            BookFormat.FB2_ZIP -> {
                val entries = FormatDetector.zipEntries(bytes)
                val (name, data) =
                    entries.entries.firstOrNull { it.key.lowercase().endsWith(".fb2") }
                        ?: throw BookParseException("FB2.ZIP has no .fb2 entry")
                val doc = parseFb2(data)
                doc.copy(notes = listOf("entry:$name"))
            }
            BookFormat.TXT, BookFormat.MARKDOWN -> parsePlain(bytes, format)
            BookFormat.DOCX -> parseDocx(bytes)
            BookFormat.EPUB -> parseEpub(bytes)
            BookFormat.PDF -> PdfTextExtractor.extract(bytes)
            BookFormat.CBZ, BookFormat.CBT -> parseComic(bytes, format)
            BookFormat.MOBI, BookFormat.AZW3 -> parseMobi(bytes, format)
            BookFormat.CBR -> parseCbr(bytes)
            BookFormat.DJVU ->
                throw UnsupportedFormatException(
                    format,
                    "decoded by the native full-flavor adapter (MuPDF/DjVuLibre); JVM core only detects the container",
                )
        }

    private fun decodeXmlAware(bytes: ByteArray): Pair<String, TextEncoding> {
        val declared = BookDoctor.declaredXmlEncoding(bytes)
        if (declared != null && declared.name().equals("windows-1251", true) || declared?.name().equals("KOI8-R", true) == true) {
            if (BookDoctor.declaredXmlEncoding(bytes) != null && !BookDoctor.isValidUtf8(bytes)) {
                val enc = if (declared!!.name().equals("KOI8-R", true)) TextEncoding.KOI8_R else TextEncoding.WINDOWS_1251
                return BookDoctor.decode(bytes, enc) to enc
            }
        }
        val (enc, _) = BookDoctor.detectEncoding(bytes)
        return BookDoctor.decode(bytes, enc) to enc
    }

    private fun parseXml(xml0: String): Element {
        val xml = BookDoctor.repairXml(xml0).trimStart('\uFEFF')
        // Drop the original XML declaration: the string is already decoded, so a stale encoding="windows-1251" would garble it again.
        val clean = xml.replace(Regex("^\\s*<\\?xml[^>]*\\?>"), "").replace(Regex("xmlns(:\\w+)?=\"[^\"]+\""), "")
        try {
            val db = parserFactory.newDocumentBuilder()
            db.setEntityResolver { _, _ -> InputSource(ByteArrayInputStream(ByteArray(0))) }
            return db.parse(InputSource(ByteArrayInputStream(clean.toByteArray(StandardCharsets.UTF_8)))).documentElement
        } catch (e: Exception) {
            throw BookParseException("XML parse failed: ${e.message}", e)
        }
    }

    private fun textOf(e: Element?): String =
        e
            ?.textContent
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()

    private fun children(
        e: Element,
        tag: String,
    ): List<Element> {
        val out = ArrayList<Element>()
        val nodes = e.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n is Element && n.tagName.equals(tag, true)) out += n
        }
        return out
    }

    fun parseFb2(bytes: ByteArray): BookDocument {
        val (xml, enc) = decodeXmlAware(bytes)
        val root = parseXml(xml)
        val bodies = children(root, "body")
        if (bodies.isEmpty()) throw BookParseException("FB2 has no <body>")
        val desc = children(root, "description").firstOrNull()
        val titleInfo = desc?.let { children(it, "title-info").firstOrNull() }
        val bookTitle = textOf(titleInfo?.let { children(it, "book-title").firstOrNull() }).ifEmpty { "Без названия" }
        val authorEl = titleInfo?.let { children(it, "author").firstOrNull() }
        val author =
            listOf("first-name", "middle-name", "last-name")
                .map {
                    textOf(
                        authorEl?.let { a ->
                            children(a, it).firstOrNull()
                        },
                    )
                }.filter { it.isNotEmpty() }
                .joinToString(" ")
        val chapters = ArrayList<Chapter>()
        for (body in bodies) {
            for (section in children(body, "section")) {
                // Flatten nested sections: each titled section becomes a chapter.
                val ownTitle = children(section, "title").firstOrNull()?.let { textOf(it) }.orEmpty()
                val paragraphs = ArrayList<String>()
                val nodes = section.childNodes
                for (i in 0 until nodes.length) {
                    val n = nodes.item(i)
                    if (n !is Element) continue
                    when (n.tagName.lowercase()) {
                        "p", "v", "subtitle", "cite", "text-author" -> textOf(n).takeIf { it.isNotEmpty() }?.let { paragraphs += it }
                        "poem" ->
                            children(n, "stanza").forEach { st ->
                                paragraphs +=
                                    children(st, "v").joinToString("\n") { textOf(it) }.takeIf { it.isNotBlank() } ?: return@forEach
                            }
                        "epigraph" -> paragraphs += children(n, "p").joinToString("\n") { textOf(it) }
                    }
                }
                if (paragraphs.isNotEmpty()) chapters += Chapter(ownTitle, paragraphs.joinToString("\n\n"))
                for (nested in children(section, "section")) {
                    val t = children(nested, "title").firstOrNull()?.let { textOf(it) }.orEmpty()
                    val ps = ArrayList<String>()
                    for (p in children(nested, "p")) textOf(p).takeIf { it.isNotEmpty() }?.let { ps += it }
                    if (ps.isNotEmpty()) chapters += Chapter(t, ps.joinToString("\n\n"))
                }
            }
        }
        if (chapters.isEmpty()) throw BookParseException("FB2 has no readable sections")
        return BookDocument(bookTitle, author, BookFormat.FB2, chapters, enc)
    }

    private fun parsePlain(
        bytes: ByteArray,
        format: BookFormat,
    ): BookDocument {
        val (enc, _) = BookDoctor.detectEncoding(bytes)
        val text = BookDoctor.decode(bytes, enc).replace("\r\n", "\n")
        val lines = text.lines()
        val title =
            lines
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?.removePrefix("# ")
                ?.take(120) ?: "Без названия"
        val chapters = ArrayList<Chapter>()
        var curTitle = title
        val cur = StringBuilder()
        val heading = Regex("^(#{1,3}\\s+.+|(?:Глава|Часть|Chapter|Part)\\s+[0-9IVXLC]+.*)$")

        fun flush() {
            if (cur.isNotBlank()) {
                chapters += Chapter(curTitle, cur.toString().trim())
                cur.setLength(0)
            }
        }
        var first = true
        for (line in lines) {
            val t = line.trim()
            if (!first &&
                heading.matches(t)
            ) {
                flush()
                curTitle = t.removePrefix("#").trim()
            } else if (!(first && t == title)) {
                cur.append(line).append('\n')
            }
            if (t.isNotEmpty()) first = false
        }
        flush()
        if (chapters.isEmpty()) chapters += Chapter(title, text)
        return BookDocument(title.removePrefix("#").trim(), "", format, chapters, enc)
    }

    private fun parseDocx(bytes: ByteArray): BookDocument {
        val entries = FormatDetector.zipEntries(bytes)
        val docXml =
            entries.entries.firstOrNull { it.key.equals("word/document.xml", true) }?.value
                ?: throw BookParseException("DOCX has no word/document.xml")
        val root = parseXml(String(docXml, StandardCharsets.UTF_8))
        val chapters = ArrayList<Chapter>()
        var curTitle = "Документ"
        var heading = ""
        val para = StringBuilder()
        val body = root.getElementsByTagName("w:body")
        val paragraphs = root.getElementsByTagName("w:p")
        for (i in 0 until paragraphs.length) {
            val p = paragraphs.item(i) as? Element ?: continue
            val texts = p.getElementsByTagName("w:t")
            val sb = StringBuilder()
            for (j in 0 until texts.length) sb.append(texts.item(j).textContent)
            val line = sb.toString().trim()
            if (line.isEmpty()) continue
            val style = (p.getElementsByTagName("w:pStyle").item(0) as? Element)?.getAttribute("w:val").orEmpty()
            if (style.startsWith("Heading", true) || style.startsWith("Заголовок", true)) {
                if (para.isNotBlank()) {
                    chapters += Chapter(heading.ifEmpty { curTitle }, para.toString().trim())
                }
                para.setLength(0)
                heading = line
                curTitle = line
            } else {
                para.append(line).append("\n\n")
            }
        }
        if (para.isNotBlank()) chapters += Chapter(heading.ifEmpty { curTitle }, para.toString().trim())
        if (chapters.isEmpty()) throw BookParseException("DOCX has no text")
        return BookDocument(chapters.first().title, "", BookFormat.DOCX, chapters)
    }

    private fun stripHtml(html: String): String =
        html
            .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?i)</p>|<br\\s*/?>|</h[1-6]>|</div>|</li>"), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace(
                "&nbsp;",
                " ",
            ).replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n\\s*\\n+"), "\n\n")
            .trim()

    private fun parseEpub(bytes: ByteArray): BookDocument {
        val entries = FormatDetector.zipEntries(bytes)
        val container =
            entries.entries.firstOrNull { it.key.equals("META-INF/container.xml", true) }?.value
                ?: throw BookParseException("EPUB has no container.xml")
        val opfPath =
            Regex("full-path=\"([^\"]+)\"").find(String(container, StandardCharsets.UTF_8))?.groupValues?.get(1)
                ?: throw BookParseException("EPUB container has no rootfile")
        val opfBytes =
            entries[opfPath] ?: entries.entries.firstOrNull { it.key.equals(opfPath, true) }?.value
                ?: throw BookParseException("EPUB OPF missing: $opfPath")
        val opf = parseXml(String(opfBytes, StandardCharsets.UTF_8))
        val base = opfPath.substringBeforeLast('/', "")
        val title = textOf(opf.getElementsByTagName("dc:title").item(0) as? Element).ifEmpty { "Без названия" }
        val creators = opf.getElementsByTagName("dc:creator")
        val author = (0 until creators.length).map { textOf(creators.item(it) as? Element) }.filter { it.isNotEmpty() }.joinToString(", ")
        val manifest = HashMap<String, String>()
        val items = opf.getElementsByTagName("item")
        for (i in 0 until items.length) {
            val e =
                items.item(i) as? Element ?: continue
            manifest[e.getAttribute("id")] = e.getAttribute("href")
        }
        val spineEl = opf.getElementsByTagName("spine").item(0) as? Element
        val refs = if (spineEl != null) spineEl.getElementsByTagName("itemref") else opf.getElementsByTagName("itemref")
        val chapters = ArrayList<Chapter>()
        for (i in 0 until refs.length) {
            val idref = (refs.item(i) as? Element)?.getAttribute("idref") ?: continue
            val href = manifest[idref] ?: continue
            val path = listOf(base, href.substringBefore('#')).filter { it.isNotEmpty() }.joinToString("/")
            val data = entries[path] ?: entries.entries.firstOrNull { it.key.equals(path, true) }?.value ?: continue
            val html = String(data, StandardCharsets.UTF_8)
            val heading =
                Regex("(?is)<h[1-3][^>]*>(.*?)</h[1-3]>")
                    .find(html)
                    ?.groupValues
                    ?.get(1)
                    ?.let { stripHtml(it) }
                    ?: Regex("(?is)<title[^>]*>(.*?)</title>")
                        .find(html)
                        ?.groupValues
                        ?.get(1)
                        ?.let { stripHtml(it) }
                    ?: "Глава ${chapters.size + 1}"
            val text = stripHtml(html)
            if (text.isNotEmpty()) chapters += Chapter(heading, text)
        }
        if (chapters.isEmpty()) throw BookParseException("EPUB spine has no readable content")
        return BookDocument(title, author, BookFormat.EPUB, chapters, notes = listOf("opf:$opfPath"))
    }

    private fun be16(
        b: ByteArray,
        o: Int,
    ): Int = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

    private fun be32(
        b: ByteArray,
        o: Int,
    ): Int =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or ((b[o + 2].toInt() and 0xFF) shl 8) or
            (b[o + 3].toInt() and 0xFF)

    private fun palmdocDecompress(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < data.size) {
            val c = data[i++].toInt() and 0xFF
            when {
                c == 0 -> out.write(0)
                c <= 8 -> {
                    for (j in 0 until c) if (i < data.size) out.write(data[i++].toInt())
                }
                c <= 0x7F -> out.write(c)
                c <= 0xBF -> {
                    if (i < data.size) {
                        val pair = (c shl 8) or (data[i++].toInt() and 0xFF)
                        val dist = (pair shr 3) and 0x7FF
                        val len = (pair and 7) + 3
                        for (k in 0 until len) {
                            val cur = out.toByteArray()
                            if (dist in 1..cur.size) out.write(cur[cur.size - dist].toInt())
                        }
                    }
                }
                else -> {
                    out.write(0x20)
                    out.write(c xor 0x80)
                }
            }
        }
        return out.toByteArray()
    }

    /** PalmDB/PalmDOC + MOBI/AZW3 (KF8) text extraction: compression 1/2, UTF-8/CP1252, EXTH title/author. */
    private fun parseMobi(
        bytes: ByteArray,
        format: BookFormat,
    ): BookDocument {
        if (bytes.size < 86) throw BookParseException("MOBI file too small")
        val type = String(bytes, 60, 8, StandardCharsets.ISO_8859_1)
        if (!type.startsWith("BOOKMOBI")) throw BookParseException("Not a MOBI/AZW3 PalmDB")
        val recCount = be16(bytes, 76)
        if (recCount < 2) throw BookParseException("MOBI has no records")
        val offsets = IntArray(recCount) { be32(bytes, 78 + it * 8).coerceIn(0, bytes.size) }

        fun record(i: Int): ByteArray {
            val s = offsets[i]
            val e = if (i + 1 < recCount) offsets[i + 1] else bytes.size
            if (e <= s) return ByteArray(0)
            return bytes.copyOfRange(s, e)
        }
        val rec0 = record(0)
        if (rec0.size < 16) throw BookParseException("MOBI record 0 truncated")
        val compression = be16(rec0, 0)
        val textLength = be32(rec0, 4)
        val textRecords = be16(rec0, 8).let { if (it in 1..recCount - 1) it else recCount - 1 }
        val mobiOff = 16
        val hasMobi = rec0.size >= mobiOff + 132 && String(rec0, mobiOff, 4, StandardCharsets.ISO_8859_1) == "MOBI"
        val encoding = if (hasMobi) be32(rec0, mobiOff + 12) else 1252
        val charset = if (encoding == 65001) StandardCharsets.UTF_8 else Charset.forName("windows-1252")
        var title = ""
        var author = ""
        if (hasMobi) {
            val mobiLen = be32(rec0, mobiOff + 4)
            val nameOff = be32(rec0, mobiOff + 84)
            val nameLen = be32(rec0, mobiOff + 88)
            if (nameOff > 0 && nameLen in 1..(rec0.size - nameOff)) title = String(rec0, nameOff, nameLen, charset).trim('\u0000', ' ')
            val exthFlags = be32(rec0, mobiOff + 128)
            if ((exthFlags and 0x40) != 0 && mobiLen > 0) {
                var p = mobiOff + mobiLen
                if (p + 12 <= rec0.size && String(rec0, p, 4, StandardCharsets.ISO_8859_1) == "EXTH") {
                    val count = be32(rec0, p + 8)
                    p += 12
                    for (k in 0 until count) {
                        if (p + 8 > rec0.size) break
                        val t = be32(rec0, p)
                        val len = be32(rec0, p + 4)
                        if (len < 8 || p + len > rec0.size) break
                        val data = String(rec0, p + 8, len - 8, charset).trim('\u0000')
                        if (t == 100 && author.isBlank()) author = data
                        if (t == 503 && title.isBlank()) title = data
                        p += len
                    }
                }
            }
        }
        val text = StringBuilder()
        for (i in 1..minOf(textRecords, recCount - 1)) {
            val raw = record(i)
            val data =
                when (compression) {
                    1 -> raw
                    2 -> palmdocDecompress(raw)
                    else -> throw UnsupportedFormatException(format, "unsupported MOBI compression $compression")
                }
            text.append(String(data, charset))
        }
        val html = if (textLength in 1..text.length) text.substring(0, textLength) else text.toString()
        if (html.isBlank()) throw BookParseException("MOBI has no text")
        val chunks = html.split(Regex("(?i)<mbp:pagebreak[^>]*/?>|<hr[^>]*>")).map { it.trim() }.filter { it.isNotEmpty() }
        val chapters = ArrayList<Chapter>()
        chunks.forEachIndexed { i, chunk ->
            val textBody = stripHtml(chunk)
            if (textBody.isNotBlank()) {
                val heading =
                    Regex(
                        "(?is)<h[1-3][^>]*>(.*?)</h[1-3]>",
                    ).find(chunk)?.groupValues?.get(1)?.let { stripHtml(it) }?.takeIf { it.isNotBlank() }
                        ?: "Глава ${i + 1}"
                chapters += Chapter(heading, textBody)
            }
        }
        if (chapters.isEmpty()) throw BookParseException("MOBI has no readable text")
        return BookDocument(title.ifBlank { "MOBI" }, author, format, chapters, notes = listOf("compression:$compression"))
    }

    /** CBR = RAR archive with comic images; extracted via junrar (pure Java) into a temp directory and indexed naturally. */
    private fun parseCbr(bytes: ByteArray): BookDocument {
        val archive = File.createTempFile("omniread-cbr-", ".cbr")
        val dir =
            java.nio.file.Files
                .createTempDirectory("omniread-cbr-")
                .toFile()
        try {
            archive.writeBytes(bytes)
            try {
                com.github.junrar.Junrar
                    .extract(archive, dir)
            } catch (e: Exception) {
                throw BookParseException("CBR extract failed: ${e.message}", e)
            }
            val names =
                dir
                    .walkTopDown()
                    .filter { it.isFile && Regex("\\.(png|jpe?g|webp|gif|bmp)$", RegexOption.IGNORE_CASE).containsMatchIn(it.name) }
                    .map { it.relativeTo(dir).path.replace('\\', '/') }
                    .sortedWith(
                        compareBy({ if (it.contains('/')) it.substringBeforeLast('/') else "" }, {
                            it.substringAfterLast('/').filter { c -> c.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE
                        }, { it }),
                    ).toList()
            if (names.isEmpty()) throw BookParseException("CBR archive has no images")
            return BookDocument(
                names.first().substringAfterLast('/'),
                "",
                BookFormat.CBR,
                names.mapIndexed {
                    i,
                    n,
                    ->
                    Chapter(n, "image:$n", isHtml = false)
                },
            )
        } finally {
            archive.delete()
            dir.deleteRecursively()
        }
    }

    private fun parseComic(
        bytes: ByteArray,
        format: BookFormat,
    ): BookDocument {
        val names =
            FormatDetector
                .zipEntries(
                    bytes,
                ).keys
                .filter { Regex("\\.(png|jpe?g|webp|gif|bmp)$", RegexOption.IGNORE_CASE).containsMatchIn(it) }
                .sortedWith(
                    compareBy({ if (it.contains('/')) it.substringBeforeLast('/') else "" }, {
                        it.substringAfterLast('/').filter { c -> c.isDigit() }.toIntOrNull()
                            ?: Int.MAX_VALUE
                    }, { it }),
                )
        if (names.isEmpty()) throw BookParseException("$format archive has no images")
        return BookDocument(
            names.first().substringAfterLast('/'),
            "",
            format,
            names.mapIndexed {
                i,
                n,
                ->
                Chapter(n, "image:$n", isHtml = false)
            },
        )
    }
}

/** Minimal PDF text-layer extraction (uncompressed + FlateDecode content streams); scanned PDFs are reported for OCR. */
object PdfTextExtractor {
    fun extract(bytes: ByteArray): BookDocument {
        val raw = String(bytes, StandardCharsets.ISO_8859_1)
        if (!raw.startsWith("%PDF-")) throw BookParseException("Not a PDF file")
        val streams =
            Regex("(?s)stream\\r?\\n(.*?)\\r?\\nendstream")
                .findAll(raw)
                .mapNotNull { m ->
                    val dictStart = raw.lastIndexOf("<<", m.range.first).coerceAtLeast(0)
                    val dict = raw.substring(dictStart, m.range.first)
                    val data = m.groupValues[1].toByteArray(StandardCharsets.ISO_8859_1)
                    if (dict.contains("FlateDecode")) {
                        try {
                            inflate(data)
                        } catch (_: Exception) {
                            null
                        }
                    } else {
                        data
                    }
                }.toList()
        val pieces = ArrayList<String>()
        for (s in streams) {
            val text = String(s, StandardCharsets.ISO_8859_1)
            if (!text.contains("BT") && !text.contains("Tj") && !text.contains("TJ")) continue
            val sb = StringBuilder()
            // Literal strings ( ... ) Tj and arrays [ (..) -12 (..) ] TJ
            Regex("(?s)\\((?:\\\\.|[^\\\\()])*\\)").findAll(text).forEach { mm -> sb.append(unescapePdf(mm.value)) }
            Regex("T\\*|Td|TD|ET").findAll(text).forEach { _ -> if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append('\n') }
            pieces += sb.toString()
        }
        val full =
            pieces
                .joinToString("\n")
                .replace(Regex("[ \\t]+"), " ")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
        if (full.length < 8) throw UnsupportedFormatException(BookFormat.PDF, "no text layer found (scanned PDF: offline OCR is required)")
        val title =
            Regex("/Title\\s*\\((.*?)\\)").find(raw)?.let { unescapePdf(it.groupValues[1]) }?.takeIf { it.isNotBlank() } ?: "PDF документ"
        val pages = full.split(Regex("\\n{2,}")).filter { it.isNotBlank() }.mapIndexed { i, t -> Chapter("Страница ${i + 1}", t) }
        return BookDocument(title, "", BookFormat.PDF, pages.ifEmpty { listOf(Chapter("PDF", full)) })
    }

    private fun inflate(data: ByteArray): ByteArray {
        val inf = Inflater()
        inf.setInput(data)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 && inf.needsInput()) break
            out.write(buf, 0, n)
        }
        inf.end()
        return out.toByteArray()
    }

    private fun unescapePdf(s: String): String {
        var t = s.removePrefix("(").removeSuffix(")")
        t =
            t.replace(Regex("\\\\([nrtbf()\\\\])")) { m ->
                when (m.groupValues[1]) {
                    "n" -> "\n"
                    "r" -> "\r"
                    "t" -> "\t"
                    "b" -> "\b"
                    "f" -> "\u000C"
                    else -> m.groupValues[1]
                }
            }
        // PDF text strings in simple fonts are often UTF-16BE with BOM (FEFF) or WinAnsi bytes.
        if (t.startsWith("\u00FE\u00FF")) return String(t.substring(2).toByteArray(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_16BE)
        return String(t.toByteArray(StandardCharsets.ISO_8859_1), Charset.forName("windows-1251")).let {
            if (t.any { c ->
                    c.code in
                        0xC0..0xFF
                }
            ) {
                it
            } else {
                t
            }
        }
    }
}

/** PDF/DJVU reflow: rebuilds flowing text from positioned text chunks (column-aware). */
object Reflow {
    data class Block(
        val x: Float,
        val y: Float,
        val width: Float,
        val text: String,
    )

    fun reflow(
        blocks: List<Block>,
        columnCount: Int = 1,
    ): String {
        if (blocks.isEmpty()) return ""
        if (columnCount <=
            1
        ) {
            return blocks.sortedWith(compareBy<Block> { (it.y / 6).toInt() }.thenBy { it.x }).joinToString("\n\n") { it.text.trim() }
        }
        val pageWidth = blocks.maxOf { it.x + it.width }.coerceAtLeast(1f)
        return blocks
            .groupBy { if (it.x + it.width / 2 < pageWidth / 2) 0 else 1 }
            .toSortedMap()
            .values
            .flatten()
            .sortedWith(compareBy<Block> { (it.y / 6).toInt() }.thenBy { it.x })
            .joinToString("\n\n") { it.text.trim() }
    }

    fun dehyphenate(text: String): String = text.replace(Regex("(\\p{L})-\\n(\\p{Ll})"), "$1$2")
}

/** Converts a parsed BookDocument into a valid EPUB3 archive (own ZIP writer, stored mimetype first). */
object BookWriter {
    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun toEpub(
        doc: BookDocument,
        title: String = doc.title,
        author: String = doc.author,
        language: String = "ru",
    ): ByteArray {
        val t = title.ifBlank { "Без названия" }
        val chapters = doc.chapters.ifEmpty { listOf(Chapter(t, "")) }
        val files = LinkedHashMap<String, ByteArray>()
        files["META-INF/container.xml"] =
            ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">" +
                "<rootfiles><rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>")
                .toByteArray(StandardCharsets.UTF_8)
        val manifest = StringBuilder()
        val spine = StringBuilder()
        val nav = StringBuilder()
        chapters.forEachIndexed { i, ch ->
            val n = i + 1
            val paras = ch.text.split(Regex("\\n\\s*\\n|\\n")).map { it.trim() }.filter { it.isNotEmpty() }
            val body = if (paras.isEmpty()) "<p></p>" else paras.joinToString("") { "<p>${esc(it)}</p>" }
            val heading = ch.title.ifBlank { "Глава $n" }
            val xhtml =
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<!DOCTYPE html>\n<html xmlns=\"http://www.w3.org/1999/xhtml\" xml:lang=\"$language\">" +
                "<head><meta charset=\"utf-8\"/><title>${esc(heading)}</title></head>" +
                "<body><h1>${esc(heading)}</h1>$body</body></html>"
            files["OEBPS/ch$n.xhtml"] = xhtml.toByteArray(StandardCharsets.UTF_8)
            manifest.append("<item id=\"ch$n\" href=\"ch$n.xhtml\" media-type=\"application/xhtml+xml\"/>")
            spine.append("<itemref idref=\"ch$n\"/>")
            nav.append("<li><a href=\"ch$n.xhtml\">${esc(heading)}</a></li>")
        }
        files["OEBPS/nav.xhtml"] =
            ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<!DOCTYPE html>\n<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\">" +
                "<head><title>Оглавление</title></head><body><nav epub:type=\"toc\"><h1>Оглавление</h1><ol>$nav</ol></nav></body></html>")
                .toByteArray(StandardCharsets.UTF_8)
        manifest.append("<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>")
        val modified = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.ROOT)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date())
        files["OEBPS/content.opf"] =
            ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"pub-id\">" +
                "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">" +
                "<dc:identifier id=\"pub-id\">urn:omniread:${Integer.toHexString(t.hashCode())}</dc:identifier>" +
                "<dc:title>${esc(t)}</dc:title><dc:creator>${esc(author)}</dc:creator><dc:language>$language</dc:language>" +
                "<meta property=\"dcterms:modified\">$modified</meta></metadata>" +
                "<manifest>$manifest</manifest><spine>$spine</spine></package>")
                .toByteArray(StandardCharsets.UTF_8)
        val bos = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bos).use { z ->
            val mime = "application/epub+zip".toByteArray(StandardCharsets.US_ASCII)
            val me = java.util.zip.ZipEntry("mimetype")
            me.method = java.util.zip.ZipEntry.STORED
            me.size = mime.size.toLong()
            me.compressedSize = mime.size.toLong()
            me.crc = java.util.zip.CRC32().apply { update(mime) }.value
            z.putNextEntry(me)
            z.write(mime)
            z.closeEntry()
            for ((name, data) in files) {
                z.putNextEntry(java.util.zip.ZipEntry(name))
                z.write(data)
                z.closeEntry()
            }
        }
        return bos.toByteArray()
    }
}
