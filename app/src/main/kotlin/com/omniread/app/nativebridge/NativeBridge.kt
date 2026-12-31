package com.omniread.app.nativebridge

/**
 * JNI bridge to libomniread_native.so (NDK C++). Falls back to identical Kotlin implementations when the
 * native library is unavailable (host unit tests / unsupported ABI) so callers never crash.
 */
object NativeBridge {
    private val loaded: Boolean =
        runCatching {
            System.loadLibrary("omniread_native")
            true
        }.getOrDefault(false)

    val isAvailable: Boolean get() = loaded

    private external fun version(): String

    private external fun murmur3(
        data: ByteArray,
        seed: Int,
    ): Int

    private external fun cosine(
        a: FloatArray,
        b: FloatArray,
    ): Float

    fun nativeVersion(): String =
        if (loaded) runCatching { version() }.getOrDefault("omniread-native (fallback)") else "JVM-fallback (libomniread_native.so missing)"

    fun hash32(
        data: ByteArray,
        seed: Int = 0x9747b28c.toInt(),
    ): Int = if (loaded) runCatching { murmur3(data, seed) }.getOrElse { jvmMurmur3(data, seed) } else jvmMurmur3(data, seed)

    fun cosineSimilarity(
        a: FloatArray,
        b: FloatArray,
    ): Float = if (loaded) runCatching { cosine(a, b) }.getOrElse { jvmCosine(a, b) } else jvmCosine(a, b)

    private fun rotl32(
        x: Int,
        r: Int,
    ): Int = (x shl r) or (x ushr (32 - r))

    @Suppress("MagicNumber")
    private fun jvmMurmur3(
        data: ByteArray,
        seed: Int,
    ): Int {
        val c1 = 0xcc9e2d51.toInt()
        val c2 = 0x1b873593
        var h1 = seed
        val nblocks = data.size / 4
        for (i in 0 until nblocks) {
            val o = i * 4
            var k1 =
                (data[o].toInt() and 0xFF) or ((data[o + 1].toInt() and 0xFF) shl 8) or
                    ((data[o + 2].toInt() and 0xFF) shl 16) or ((data[o + 3].toInt() and 0xFF) shl 24)
            k1 *= c1
            k1 = rotl32(k1, 15)
            k1 *= c2
            h1 = h1 xor k1
            h1 = rotl32(h1, 13)
            h1 = h1 * 5 + 0xe6546b64.toInt()
        }
        val tail = nblocks * 4
        var k1 = 0
        when (data.size and 3) {
            3 -> {
                k1 = k1 xor ((data[tail + 2].toInt() and 0xFF) shl 16)
                k1 = k1 xor ((data[tail + 1].toInt() and 0xFF) shl 8)
                k1 = k1 xor (data[tail].toInt() and 0xFF)
                k1 *= c1
                k1 = rotl32(k1, 15)
                k1 *= c2
                h1 = h1 xor k1
            }
            2 -> {
                k1 = k1 xor ((data[tail + 1].toInt() and 0xFF) shl 8)
                k1 = k1 xor (data[tail].toInt() and 0xFF)
                k1 *= c1
                k1 = rotl32(k1, 15)
                k1 *= c2
                h1 = h1 xor k1
            }
            1 -> {
                k1 = k1 xor (data[tail].toInt() and 0xFF)
                k1 *= c1
                k1 = rotl32(k1, 15)
                k1 *= c2
                h1 = h1 xor k1
            }
        }
        h1 = h1 xor data.size
        h1 = h1 xor (h1 ushr 16)
        h1 *= 0x85ebca6b.toInt()
        h1 = h1 xor (h1 ushr 13)
        h1 *= 0xc2b2ae35.toInt()
        h1 = h1 xor (h1 ushr 16)
        return h1
    }

    private fun jvmCosine(
        a: FloatArray,
        b: FloatArray,
    ): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0.0
        var sa = 0.0
        var sb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            sa += a[i] * a[i]
            sb += b[i] * b[i]
        }
        if (sa == 0.0 || sb == 0.0) return 0f
        return (dot / (kotlin.math.sqrt(sa) * kotlin.math.sqrt(sb))).toFloat()
    }
}
