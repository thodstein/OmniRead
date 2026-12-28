package com.omniread.search

import kotlin.math.sqrt

/**
 * API #11 — Local Semantic Vector & Entity Index: deterministic hashing embedder (JVM fallback for the shared
 * ONNX Runtime e5-small embedder), cosine vector index (sqlite-vec `vec0` equivalent on JVM), BM25-lite FTS,
 * Reciprocal Rank Fusion hybrid search, spoiler-free glossary/book-map, Readwise-style memory digest, cross-links.
 */

// ----- Embeddings -----

fun interface Embedder {
    fun embed(text: String): FloatArray
}

/**
 * Signed feature-hashing embedder: stable across JVM runs (FNV-1a, not String.hashCode), word unigrams + char
 * trigrams, L2-normalized. Good enough for offline semantic-ish retrieval in tests and as an ONNX-less fallback.
 */
class HashingEmbedder(
    private val dimensions: Int = 128,
) : Embedder {
    override fun embed(text: String): FloatArray {
        val v = FloatArray(dimensions)
        val tokens = Regex("[\\p{L}\\p{N}]+").findAll(text.lowercase().replace('ё', 'е')).map { it.value }.toList()
        for (tok in tokens) {
            add(v, tok, 1.0f)
            for (i in 0..tok.length - 3) add(v, "##" + tok.substring(i, i + 3), 0.35f)
        }
        for (i in 0 until tokens.size - 1) add(v, tokens[i] + "_" + tokens[i + 1], 0.8f)
        var norm = 0.0
        for (x in v) norm += x * x
        norm = sqrt(norm)
        if (norm > 0) for (i in v.indices) v[i] = (v[i] / norm).toFloat()
        return v
    }

    private fun add(
        v: FloatArray,
        feature: String,
        weight: Float,
    ) {
        var h = 0x811C9DC5.toInt()
        for (ch in feature) {
            h = h xor ch.code
            h *= 0x01000193
        }
        val bucket = (h and 0x7FFFFFFF) % dimensions
        val sign = if ((h ushr 31) == 0) 1f else -1f
        v[bucket] += sign * weight
    }

    companion object {
        fun cosine(
            a: FloatArray,
            b: FloatArray,
        ): Float {
            if (a.size != b.size || a.isEmpty()) return 0f
            var dot = 0.0
            var na = 0.0
            var nb = 0.0
            for (i in a.indices) {
                dot += a[i] * b[i]
                na += a[i] * a[i]
                nb += b[i] * b[i]
            }
            if (na == 0.0 || nb == 0.0) return 0f
            return (dot / (sqrt(na) * sqrt(nb))).toFloat()
        }
    }
}

// ----- Vector index -----

data class ScoredId(
    val id: String,
    val score: Float,
)

class VectorIndex(
    private val embedder: Embedder,
) {
    private val vectors = LinkedHashMap<String, FloatArray>()
    private val texts = LinkedHashMap<String, String>()

    fun upsert(
        id: String,
        text: String,
    ) {
        texts[id] = text
        vectors[id] = embedder.embed(text)
    }

    fun upsertVector(
        id: String,
        vector: FloatArray,
    ) {
        vectors[id] = vector
    }

    fun remove(id: String) {
        vectors.remove(id)
        texts.remove(id)
    }

    fun size(): Int = vectors.size

    fun textOf(id: String): String? = texts[id]

    fun search(
        query: String,
        k: Int = 5,
    ): List<ScoredId> = searchVector(embedder.embed(query), k)

    fun searchVector(
        q: FloatArray,
        k: Int = 5,
    ): List<ScoredId> =
        vectors.entries
            .map { ScoredId(it.key, HashingEmbedder.cosine(q, it.value)) }
            .sortedWith(compareByDescending<ScoredId> { it.score }.thenBy { it.id })
            .take(k)

    fun similar(
        id: String,
        k: Int = 5,
    ): List<ScoredId> {
        val v =
            vectors[id] ?: return emptyList()
        return searchVector(v, k + 1).filter { it.id != id }.take(k)
    }
}

// ----- Lexical FTS (BM25-lite) -----

class LexicalIndex {
    private val docs = LinkedHashMap<String, List<String>>() // id -> tokens
    private val df = HashMap<String, Int>()

    private fun tokenize(text: String): List<String> =
        Regex("[\\p{L}\\p{N}]+")
            .findAll(text.lowercase().replace('ё', 'е'))
            .map {
                it.value
            }.toList()

    fun upsert(
        id: String,
        text: String,
    ) {
        docs.remove(id)?.let { old ->
            old.toSet().forEach { t ->
                df[t] = (df[t] ?: 1) - 1
                if (df[t] == 0) df.remove(t)
            }
        }
        val toks = tokenize(text)
        docs[id] = toks
        toks.toSet().forEach { t -> df[t] = (df[t] ?: 0) + 1 }
    }

    fun remove(id: String) {
        val old =
            docs.remove(id) ?: return
        old.toSet().forEach { t ->
            df[t] = (df[t] ?: 1) - 1
            if (df[t] == 0) df.remove(t)
        }
    }

    fun size(): Int = docs.size

    fun search(
        query: String,
        k: Int = 5,
    ): List<ScoredId> {
        val q = tokenize(query)
        if (q.isEmpty() || docs.isEmpty()) return emptyList()
        val n = docs.size.toDouble()
        val avgdl = docs.values.sumOf { it.size }.toDouble() / n
        val k1 = 1.5
        val b = 0.75
        return docs.entries
            .map { (id, toks) ->
                val tf = toks.groupingBy { it }.eachCount()
                var score = 0.0
                for (term in q.distinct()) {
                    val f = tf[term] ?: 0
                    if (f == 0) continue
                    val dfi = (df[term] ?: 0).toDouble()
                    if (dfi == 0.0) continue
                    val idf = kotlin.math.ln(1 + (n - dfi + 0.5) / (dfi + 0.5))
                    score += idf * (f * (k1 + 1)) / (f + k1 * (1 - b + b * toks.size / avgdl))
                }
                ScoredId(id, score.toFloat())
            }.filter { it.score > 0f }
            .sortedWith(compareByDescending<ScoredId> { it.score }.thenBy { it.id })
            .take(k)
    }
}

/** Reciprocal Rank Fusion of vector and lexical rankings: score = Σ 1/(rrfK + rank). */
class HybridSearch(
    private val vectors: VectorIndex,
    private val lexical: LexicalIndex,
    private val rrfK: Int = 60,
) {
    fun upsert(
        id: String,
        text: String,
    ) {
        vectors.upsert(id, text)
        lexical.upsert(id, text)
    }

    fun remove(id: String) {
        vectors.remove(id)
        lexical.remove(id)
    }

    fun search(
        query: String,
        k: Int = 5,
        candidatePool: Int = 50,
    ): List<ScoredId> {
        val fused = HashMap<String, Double>()
        vectors.search(query, candidatePool).forEachIndexed { rank, s -> fused.merge(s.id, 1.0 / (rrfK + rank + 1), Double::plus) }
        lexical.search(query, candidatePool).forEachIndexed { rank, s -> fused.merge(s.id, 1.0 / (rrfK + rank + 1), Double::plus) }
        return fused.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Double>> {
                    it.value
                }.thenBy { it.key },
            ).take(k)
            .map { ScoredId(it.key, it.value.toFloat()) }
    }
}

// ----- Spoiler-free glossary & book map -----

data class EntityMention(
    val name: String,
    val offset: Int,
)

data class GlossaryEntity(
    val name: String,
    val kind: String,
    val aliases: List<String>,
    val firstOffset: Int,
    val mentions: List<Int> = listOf(firstOffset),
)

object EntityExtractor {
    private val capitalized = Regex("(?U)\\b[А-ЯЁA-Z][а-яёa-z]{2,}(?:\\s+[А-ЯЁA-Z][а-яёa-z]{2,})?\\b")
    private val stop =
        setOf(
            "Глава",
            "Часть",
            "Пролог",
            "Эпилог",
            "Он",
            "Она",
            "Оно",
            "Они",
            "Но",
            "Как",
            "Что",
            "Это",
            "Когда",
            "Если",
            "Так",
            "Там",
            "Тогда",
            "Потом",
            "Только",
            "Даже",
            "Уже",
            "Ещё",
            "Было",
            "Были",
            "Был",
            "Была",
            "The",
            "And",
            "But",
            "For",
            "With",
            "Chapter",
        )

    /** Frequency-based candidate entities (proper-noun-like tokens) with first offset and mention positions. */
    fun extract(
        text: String,
        maxEntities: Int = 60,
    ): List<GlossaryEntity> {
        val map = LinkedHashMap<String, MutableList<Int>>()
        for (m in capitalized.findAll(text)) {
            val name = m.value.trim()
            if (name in stop) continue
            map.getOrPut(name) { ArrayList() }.add(m.range.first)
        }
        return map.entries
            .filter {
                it.value.size >= 2
            }.sortedWith(
                compareByDescending<Map.Entry<String, MutableList<Int>>> { it.value.size }.thenBy { it.value.first() },
            ).take(maxEntities)
            .map { GlossaryEntity(it.key, "character", emptyList(), it.value.first(), it.value.sorted()) }
    }
}

object SpoilerFilter {
    /**
     * Glossary strictly limited to what the reader has already seen: only entities whose first mention is at or
     * before [currentOffset]; mention lists are truncated to <= currentOffset. Names first appearing later never leak.
     */
    fun glossary(
        entities: List<GlossaryEntity>,
        currentOffset: Int,
    ): List<GlossaryEntity> =
        entities
            .filter { it.firstOffset <= currentOffset }
            .map { e ->
                e.copy(mentions = e.mentions.filter { it <= currentOffset }.ifEmpty { listOf(e.firstOffset) })
            }.sortedByDescending { it.mentions.size }

    /** Chapter map (titles) only for chapters that start at or before the reading position. */
    fun bookMap(
        chapters: List<Pair<String, Int>>,
        currentOffset: Int,
    ): List<Pair<String, Int>> =
        chapters.filter {
            it.second <=
                currentOffset
        }
}

// ----- Memory digest (Readwise analog) -----

data class DigestNote(
    val id: String,
    val text: String,
    val bookTitle: String,
    val createdAt: Long,
    val rating: Int = 0,
    val isVoice: Boolean = false,
)

object MemoryDigest {
    /**
     * Deterministic top-N for the daily digest: favours highly rated, fresh, substantive highlights/voice notes.
     * score = rating*2 + min(len,200)/100 + recency bonus (0..3 by age in days) + voice bonus.
     */
    fun top(
        notes: List<DigestNote>,
        nowMs: Long,
        n: Int = 5,
    ): List<DigestNote> {
        fun score(x: DigestNote): Double {
            val days = ((nowMs - x.createdAt).coerceAtLeast(0)) / 86_400_000.0
            val recency = (3.0 - days / 3.0).coerceIn(0.0, 3.0)
            return x.rating * 2.0 + minOf(x.text.length, 200) / 100.0 + recency + (if (x.isVoice) 0.3 else 0.0)
        }
        return notes.distinctBy { it.id }.sortedWith(compareByDescending<DigestNote> { score(it) }.thenBy { it.id }).take(n)
    }
}

// ----- Cross-links between notes/books (feature #29) -----

data class CrossLink(
    val from: String,
    val to: String,
    val reason: String,
    val createdAt: Long = 0L,
)

class CrossLinkIndex {
    private val links = LinkedHashMap<Pair<String, String>, CrossLink>()

    fun link(
        from: String,
        to: String,
        reason: String,
        createdAt: Long = 0L,
    ): Boolean {
        if (from == to) return false
        val key = from to to
        if (links.containsKey(key)) return false
        links[key] = CrossLink(from, to, reason, createdAt)
        return true
    }

    fun unlink(
        from: String,
        to: String,
    ) {
        links.remove(from to to)
    }

    fun outgoing(noteId: String): List<CrossLink> = links.values.filter { it.from == noteId }

    fun backlinks(targetId: String): List<CrossLink> = links.values.filter { it.to == targetId }

    fun all(): List<CrossLink> = links.values.toList()

    fun size(): Int = links.size

    /** Links notes that share a keyword (case-insensitive) across different books. */
    fun autoLinkByKeyword(
        notes: List<Pair<String, String>>,
        keywords: List<String>,
    ): Int {
        var added = 0
        val kw = keywords.map { it.lowercase() }
        for (i in notes.indices) {
            for (j in notes.indices) {
                if (i != j) {
                    val hit =
                        kw.firstOrNull { notes[i].second.lowercase().contains(it) && notes[j].second.lowercase().contains(it) } ?: continue
                    if (link(notes[i].first, notes[j].first, "keyword:$hit")) added++
                }
            }
        }
        return added
    }
}
