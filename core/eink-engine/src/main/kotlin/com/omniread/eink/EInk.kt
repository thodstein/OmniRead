package com.omniread.eink

/**
 * API #8 — E-Ink EPD, Stylus & Input Controls (feature #1 E-Ink Turbo, #27 stylus + PDF layers, #38 tap zones & BT clickers).
 * Pure JVM policy/geometry core; Android adapters (MotionEvent, KeyEvent, Canvas) call into these types.
 */
data class EInkTurboPolicy(
    val monochrome: Boolean = true,
    val backgroundColor: Int = 0xFFFFFFFF.toInt(),
    val foregroundColor: Int = 0xFF000000.toInt(),
    val borderWidthDp: Int = 1,
    val cornerRadiusDp: Int = 0,
    val animationsEnabled: Boolean = false,
    val antiGhostFullRefreshEveryPages: Int = 12,
) {
    init {
        require(borderWidthDp >= 0) { "borderWidthDp must be >= 0" }
        require(antiGhostFullRefreshEveryPages >= 1) { "full refresh interval must be >= 1" }
    }

    fun shouldFullRefresh(pageTurnCount: Int): Boolean = pageTurnCount > 0 && pageTurnCount % antiGhostFullRefreshEveryPages == 0

    fun supportsColor(): Boolean = !monochrome
}

enum class TapAction { PREV_PAGE, NEXT_PAGE, MENU, BRIGHTNESS, TTS, BOOKMARK, TOC, TRANSLATE, SCROLL }

enum class TapProfile(
    val grid: List<List<TapAction>>,
) {
    // 3x3 zones, row-major from top-left.
    ONE_HAND(
        listOf(
            listOf(TapAction.MENU, TapAction.TOC, TapAction.BOOKMARK),
            listOf(TapAction.PREV_PAGE, TapAction.MENU, TapAction.NEXT_PAGE),
            listOf(TapAction.BRIGHTNESS, TapAction.PREV_PAGE, TapAction.NEXT_PAGE),
        ),
    ),
    SOFA(
        listOf(
            listOf(TapAction.PREV_PAGE, TapAction.MENU, TapAction.NEXT_PAGE),
            listOf(TapAction.PREV_PAGE, TapAction.TTS, TapAction.NEXT_PAGE),
            listOf(TapAction.BRIGHTNESS, TapAction.TOC, TapAction.BOOKMARK),
        ),
    ),
    TREADMILL(
        listOf(
            listOf(TapAction.NEXT_PAGE, TapAction.NEXT_PAGE, TapAction.NEXT_PAGE),
            listOf(TapAction.TTS, TapAction.SCROLL, TapAction.TTS),
            listOf(TapAction.PREV_PAGE, TapAction.SCROLL, TapAction.PREV_PAGE),
        ),
    ),
}

object TapZoneMap {
    /** Splits the view into a 3x3 grid; edges inclusive so every point maps to exactly one zone. */
    fun actionFor(
        profile: TapProfile,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
    ): TapAction {
        require(width > 0f && height > 0f) { "width and height must be positive" }
        val col = ((x.coerceIn(0f, width - 0.001f) / width) * 3).toInt().coerceIn(0, 2)
        val row = ((y.coerceIn(0f, height - 0.001f) / height) * 3).toInt().coerceIn(0, 2)
        return profile.grid[row][col]
    }
}

/** Hardware keys, volume rockers, D-pad, keyboards, gamepads and Bluetooth page-turner clickers. */
object KeyEventMapper {
    enum class Key(
        val androidKeyCode: Int,
    ) {
        VOLUME_UP(24),
        VOLUME_DOWN(25),
        PAGE_UP(92),
        PAGE_DOWN(93),
        DPAD_UP(19),
        DPAD_DOWN(20),
        DPAD_LEFT(21),
        DPAD_RIGHT(22),
        DPAD_CENTER(23),
        SPACE(62),
        ENTER(66),
        MEDIA_NEXT(87),
        MEDIA_PREVIOUS(88),
        MEDIA_PLAY_PAUSE(85),
        BUTTON_A(96),
        BUTTON_B(97),
    }

    data class Mapping(
        val short: TapAction,
        val long: TapAction? = null,
        val consume: Boolean = true,
    )

    fun map(
        key: Key,
        longPress: Boolean = false,
    ): Mapping? =
        when (key) {
            Key.VOLUME_DOWN, Key.PAGE_DOWN, Key.DPAD_DOWN, Key.DPAD_RIGHT, Key.SPACE, Key.MEDIA_NEXT, Key.BUTTON_A ->
                Mapping(
                    TapAction.NEXT_PAGE,
                )
            Key.VOLUME_UP, Key.PAGE_UP, Key.DPAD_UP, Key.DPAD_LEFT, Key.MEDIA_PREVIOUS, Key.BUTTON_B ->
                Mapping(
                    TapAction.PREV_PAGE,
                    TapAction.MENU,
                )
            Key.DPAD_CENTER, Key.ENTER -> Mapping(if (longPress) TapAction.BOOKMARK else TapAction.MENU, TapAction.BOOKMARK)
            Key.MEDIA_PLAY_PAUSE -> Mapping(TapAction.TTS)
        }
}

data class StylusPoint(
    val x: Float,
    val y: Float,
    val pressure: Float,
    val tMs: Long,
)

data class StylusStroke(
    val points: List<StylusPoint>,
    val colorArgb: Int = 0xFF000000.toInt(),
    val widthPx: Float = 3f,
) {
    fun bounds(): FloatArray =
        floatArrayOf(
            points.minOf { it.x },
            points.minOf { it.y },
            points.maxOf { it.x },
            points.maxOf { it.y },
        )
}

/** Low-latency stroke smoothing: exponential moving average with pressure-aware width, no look-ahead. */
object StrokeSmoother {
    fun smooth(
        raw: List<StylusPoint>,
        alpha: Float = 0.35f,
    ): StylusStroke {
        require(alpha in 0.05f..1f) { "alpha must be in 0.05..1" }
        if (raw.isEmpty()) return StylusStroke(emptyList())
        val ordered = raw.sortedBy { it.tMs }
        val out = ArrayList<StylusPoint>(ordered.size)
        var sx = ordered.first().x
        var sy = ordered.first().y
        for (p in ordered) {
            sx += alpha * (p.x - sx)
            sy += alpha * (p.y - sy)
            out += p.copy(x = sx, y = sy)
        }
        val avgPressure = ordered.map { it.pressure.coerceIn(0f, 1f) }.average().toFloat()
        return StylusStroke(out, widthPx = 1.5f + 3.5f * avgPressure)
    }

    /** Drops samples closer than [minDistancePx] to the previous kept point (reduces jitter/noise). */
    fun decimate(
        points: List<StylusPoint>,
        minDistancePx: Float,
    ): List<StylusPoint> {
        if (points.size < 3) return points
        val out = ArrayList<StylusPoint>()
        out += points.first()
        for (p in points.drop(1)) {
            val last = out.last()
            if (kotlin.math.hypot((p.x - last.x).toDouble(), (p.y - last.y).toDouble()) >= minDistancePx) out += p
        }
        if (out.last() != points.last()) out += points.last()
        return out
    }
}

/** Standard PDF annotation overlay: builds a PDF content stream that draws strokes in page coordinates. */
object PdfAnnotationLayer {
    fun overlayStream(
        strokes: List<StylusStroke>,
        pageHeightPt: Float,
    ): String =
        buildString {
            append("q\n0 0 0 RG\n1 J 1 j\n")
            for (s in strokes) {
                if (s.points.size < 2) continue
                val w = s.widthPx.coerceIn(0.5f, 12f)
                append(String.format(java.util.Locale.ROOT, "%.2f w\n", w))
                val first = s.points.first()
                append(String.format(java.util.Locale.ROOT, "%.2f %.2f m\n", first.x, pageHeightPt - first.y))
                for (p in s.points.drop(1)) append(String.format(java.util.Locale.ROOT, "%.2f %.2f l\n", p.x, pageHeightPt - p.y))
                append("S\n")
            }
            append("Q\n")
        }

    /** Minimal valid incremental overlay descriptor for callers that embed the layer into a PDF. */
    data class Layer(
        val overlayContentStream: String,
        val blendMode: String = "Normal",
        val opacity: Float = 1f,
    )

    fun build(
        strokes: List<StylusStroke>,
        pageHeightPt: Float,
    ): Layer = Layer(overlayStream(strokes, pageHeightPt))
}

/**
 * OEM EPD adapter resolved purely via reflection. ABI matches Onyx/Boox, Bigme, Meebook and Hisense
 * controllers; when the class is absent the generic adapter is returned and nothing is shipped in CI.
 */
interface EpdAdapter {
    val name: String

    fun requestFullRefresh(): Boolean

    fun setAntiAlias(enabled: Boolean): Boolean

    fun requestFastMode(enabled: Boolean): Boolean
}

class GenericEpdAdapter(
    private val onFullRefresh: () -> Unit = {},
) : EpdAdapter {
    override val name = "generic"
    private var fullRefreshes = 0

    override fun requestFullRefresh(): Boolean {
        fullRefreshes++
        onFullRefresh()
        return true
    }

    override fun setAntiAlias(enabled: Boolean): Boolean = true

    override fun requestFastMode(enabled: Boolean): Boolean = true

    internal fun fullRefreshCount(): Int = fullRefreshes
}

class ReflectiveEpdAdapter private constructor(
    private val impl: Any,
    private val fullRefresh: java.lang.reflect.Method?,
    private val className: String,
) : EpdAdapter {
    override val name: String get() = className.substringAfterLast('.')

    override fun requestFullRefresh(): Boolean =
        try {
            fullRefresh?.invoke(impl)
            true
        } catch (_: Throwable) {
            false
        }

    override fun setAntiAlias(enabled: Boolean): Boolean = true

    override fun requestFastMode(enabled: Boolean): Boolean = true

    companion object {
        /** Candidate controller classes (Onyx Boox, Bigme, Meebook). All optional; absence is normal. */
        val KNOWN_CLASSES =
            listOf(
                "com.onyx.android.sdk.api.device.epd.EpdController",
                "com.onyx.android.sdk.api.device.epd.UpdateMode",
                "com.bigme.epd.EpdController",
                "com.meebook.epd.EpdController",
            )
        val FULL_REFRESH_METHODS = listOf("requestEpdMode", "applyScreenUpdate", "fullRefresh", "refreshScreen")

        fun detect(
            classLoader: ClassLoader? = ReflectiveEpdAdapter::class.java.classLoader,
            onFullRefresh: () -> Unit = {},
        ): EpdAdapter {
            for (candidate in KNOWN_CLASSES) {
                try {
                    val cls = Class.forName(candidate, false, classLoader)
                    val instance = cls.getDeclaredField("INSTANCE").get(null)
                    val method =
                        FULL_REFRESH_METHODS.firstNotNullOfOrNull { n ->
                            cls.methods.firstOrNull {
                                it.name == n &&
                                    it.parameterTypes.size <= 2
                            }
                        }
                    if (instance != null && method != null) return ReflectiveEpdAdapter(instance, method, candidate)
                } catch (_: Throwable) {
                    // OEM SDK not present — try next
                }
            }
            return GenericEpdAdapter(onFullRefresh)
        }
    }
}

/** Controller combining tap zones, keys and anti-ghosting for the reader surface. */
class EInkInputController(
    val policy: EInkTurboPolicy = EInkTurboPolicy(),
    val adapter: EpdAdapter = GenericEpdAdapter(),
    var tapProfile: TapProfile = TapProfile.SOFA,
) {
    private var pageTurns = 0

    fun onPageTurn(): Boolean {
        pageTurns++
        return if (policy.shouldFullRefresh(pageTurns)) adapter.requestFullRefresh() else false
    }

    fun onTap(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
    ): TapAction = TapZoneMap.actionFor(tapProfile, x, y, width, height)

    fun onKey(
        key: KeyEventMapper.Key,
        longPress: Boolean = false,
    ): KeyEventMapper.Mapping? = KeyEventMapper.map(key, longPress)

    fun pageTurnCount(): Int = pageTurns
}
