#!/usr/bin/env kotlinc -script
// Validates OmniRead catalog assets: assets/catalogs/default_opds.json and book_sources.json.
// Offline structural validation is always performed; pass --online to probe HTTP(S) entries.
// Run: kotlinc -script tools/validate-catalogs.kts [-- --online]
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

val online = args.contains("--online")
val root = File(System.getProperty("user.dir"))
var failures = 0

fun fail(msg: String) {
    failures++
    println("FAIL $msg")
}

fun ok(msg: String) = println("OK   $msg")

// Minimal JSON reader (no external deps in .kts)
class Json(
    private val s: String,
) {
    private var i = 0

    fun parse(): Any? {
        skip()
        val v = value()
        skip()
        return v
    }

    private fun skip() {
        while (i < s.length && s[i].isWhitespace()) i++
    }

    private fun value(): Any? {
        skip()
        return when (s.getOrNull(i)) {
            '{' -> obj()
            '[' -> arr()
            '"' -> str()
            't' -> {
                i += 4
                true
            }
            'f' -> {
                i += 5
                false
            }
            'n' -> {
                i += 4
                null
            }
            else -> num()
        }
    }

    private fun obj(): Map<String, Any?> {
        val m = LinkedHashMap<String, Any?>()
        i++
        skip()
        if (s.getOrNull(i) == '}') {
            i++
            return m
        }
        while (true) {
            skip()
            val k = str()
            skip()
            i++
            val v = value()
            m[k] = v
            skip()
            if (s.getOrNull(i) ==
                ','
            ) {
                i++
                continue
            }
            i++
            break
        }
        return m
    }

    private fun arr(): List<Any?> {
        val l = ArrayList<Any?>()
        i++
        skip()
        if (s.getOrNull(i) == ']') {
            i++
            return l
        }
        while (true) {
            l.add(value())
            skip()
            if (s.getOrNull(i) == ',') {
                i++
                continue
            }
            i++
            break
        }
        return l
    }

    private fun str(): String {
        val b = StringBuilder()
        i++
        while (s[i] !=
            '"'
        ) {
            if (s[i] ==
                '\\'
            ) {
                i++
                when (s[i]) {
                    'n' -> b.append('\n')
                    't' -> b.append('\t')
                    'u' -> {
                        b.append(s.substring(i + 1, i + 5).toInt(16).toChar())
                        i +=
                            4
                    }
                    else -> b.append(s[i])
                }
            } else {
                b.append(s[i])
            }
            i++
        }
        i++
        return b.toString()
    }

    private fun num(): Any {
        val st = i
        while (i < s.length &&
            (s[i].isDigit() || s[i] in "-+.eE")
        ) {
            i++
        }
        val t = s.substring(st, i)
        return t.toLongOrNull() ?: t.toDouble()
    }
}

@Suppress("UNCHECKED_CAST")
fun parse(file: File): List<Map<String, Any?>> {
    if (!file.exists()) {
        fail("missing ${file.path}")
        return emptyList()
    }
    val v =
        try {
            Json(file.readText()).parse()
        } catch (
            e: Exception,
        ) {
            fail("invalid JSON in ${file.name}: ${e.message}")
            return emptyList()
        }
    return when (v) {
        is List<*> -> v.filterIsInstance<Map<String, Any?>>()
        is Map<*, *> -> listOf(v as Map<String, Any?>)
        else -> {
            fail("${file.name}: root must be array/object")
            emptyList()
        }
    }
}

fun httpStatus(url: String): Int =
    try {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        c.requestMethod = "HEAD"
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "OmniRead-catalog-validator/1.0")
        c.responseCode
    } catch (e: Exception) {
        -1
    }

val opds = parse(File(root, "assets/catalogs/default_opds.json"))
if (opds.isNotEmpty()) ok("default_opds.json: ${opds.size} entries")
for (c in opds) {
    val url = c["url"] as? String
    val name = c["name"] as? String
    val spec = c["opds"] as? String
    if (url.isNullOrBlank() || name.isNullOrBlank()) {
        fail("OPDS entry missing name/url: $c")
    } else if (!url.startsWith("https://") && !url.startsWith("http://")) {
        fail("OPDS entry $name has non-http url: $url")
    } else if (spec != null && spec !in listOf("1.2", "2.0")) {
        fail("OPDS entry $name has unknown version $spec")
    } else if (online) {
        val st = httpStatus(url)
        if (st in
            200..399
        ) {
            ok("$name -> HTTP $st")
        } else {
            fail("$name unreachable (HTTP $st) $url")
        }
    }
}
val sources = parse(File(root, "assets/catalogs/book_sources.json"))
if (sources.isNotEmpty()) ok("book_sources.json: ${sources.size} entries")
for (s in sources) {
    val url = s["bookSourceUrl"] as? String
    val name = s["bookSourceName"] as? String
    val rule = s["ruleSearch"] as? Map<*, *>
    val searchUrl = s["searchUrl"] as? String
    if (url.isNullOrBlank() || name.isNullOrBlank()) {
        fail("book source missing bookSourceName/bookSourceUrl: $s")
    } else if (searchUrl.isNullOrBlank() || rule == null) {
        fail("book source $name missing searchUrl/ruleSearch")
    } else if (online &&
        url.startsWith("http")
    ) {
        val st = httpStatus(url)
        if (st in
            200..399
        ) {
            ok("$name -> HTTP $st")
        } else {
            println("WARN $name HTTP $st (may be offline or requires POST)")
        }
    }
}
val hyphen = File(root, "assets/hyphenation")
if (hyphen.isDirectory &&
    (hyphen.listFiles()?.size ?: 0) > 0
) {
    ok("hyphenation: ${hyphen.listFiles()?.size} files")
} else {
    fail("assets/hyphenation is empty")
}
if (failures == 0) {
    println("validate-catalogs: PASS (${if (online) "online" else "offline"})")
    kotlin.system.exitProcess(0)
}
println("validate-catalogs: FAIL ($failures)")
kotlin.system.exitProcess(1)
