package com.omniread.app.nativebridge

import java.io.Closeable
import java.io.File

/** JNI bindings to libomniread_sqlitevec.so (SQLite amalgamation + sqlite-vec). */
object NativeVecBridge {
    val loaded: Boolean =
        runCatching {
            System.loadLibrary("omniread_sqlitevec")
            true
        }.getOrDefault(false)

    external fun sqliteVersion(): String

    external fun vecVersion(): String

    external fun open(
        path: String,
        dims: Int,
    ): Long

    external fun put(
        handle: Long,
        id: Int,
        vector: FloatArray,
    ): Boolean

    external fun search(
        handle: Long,
        vector: FloatArray,
        k: Int,
    ): FloatArray

    external fun count(handle: Long): Int

    external fun remove(
        handle: Long,
        id: Int,
    ): Boolean

    external fun close(handle: Long)

    fun sqliteVersionSafe(): String = if (loaded) runCatching { sqliteVersion() }.getOrDefault("n/a") else "n/a"

    fun vecVersionSafe(): String = if (loaded) runCatching { vecVersion() }.getOrDefault("n/a") else "n/a"
}

/** Persistent vector index backed by native SQLite + vec0 virtual table. */
class NativeVecIndex private constructor(
    private var handle: Long,
    val dimensions: Int,
) : Closeable {
    val isOpen: Boolean get() = handle != 0L

    fun upsert(
        id: Int,
        vector: FloatArray,
    ): Boolean {
        val h = handle
        return h != 0L && NativeVecBridge.loaded && runCatching { NativeVecBridge.put(h, id, vector) }.getOrDefault(false)
    }

    /** Returns pairs (id, distance) ordered by ascending vector distance. */
    fun search(
        vector: FloatArray,
        k: Int = 5,
    ): List<Pair<Int, Float>> {
        val h = handle
        if (h == 0L || !NativeVecBridge.loaded) return emptyList()
        val raw = runCatching { NativeVecBridge.search(h, vector, k) }.getOrDefault(FloatArray(0))
        val out = ArrayList<Pair<Int, Float>>(raw.size / 2)
        var i = 0
        while (i + 1 < raw.size) {
            out += raw[i].toInt() to raw[i + 1]
            i += 2
        }
        return out
    }

    fun count(): Int = handle.takeIf { NativeVecBridge.loaded }?.let { runCatching { NativeVecBridge.count(it) }.getOrDefault(0) } ?: 0

    fun remove(id: Int): Boolean =
        handle.takeIf { NativeVecBridge.loaded }?.let { runCatching { NativeVecBridge.remove(it, id) }.getOrDefault(false) } ?: false

    override fun close() {
        val h = handle
        handle = 0L
        if (h != 0L && NativeVecBridge.loaded) runCatching { NativeVecBridge.close(h) }
    }

    companion object {
        fun open(
            file: File,
            dimensions: Int = 64,
        ): NativeVecIndex? {
            if (!NativeVecBridge.loaded) return null
            file.parentFile?.mkdirs()
            val handle = runCatching { NativeVecBridge.open(file.absolutePath, dimensions) }.getOrDefault(0L)
            return if (handle != 0L) NativeVecIndex(handle, dimensions) else null
        }
    }
}
