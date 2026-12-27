package com.omniread.eink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EInkContractTest {
    @Test fun `turbo policy is monochrome border 1dp zero radius zero animations`() {
        val p = EInkTurboPolicy()
        assertTrue(p.monochrome)
        assertEquals(0xFFFFFFFF.toInt(), p.backgroundColor)
        assertEquals(0xFF000000.toInt(), p.foregroundColor)
        assertEquals(1, p.borderWidthDp)
        assertEquals(0, p.cornerRadiusDp)
        assertFalse(p.animationsEnabled)
        assertFalse(p.supportsColor())
        assertFalse(p.shouldFullRefresh(3))
        assertTrue(p.shouldFullRefresh(12))
        assertTrue(p.shouldFullRefresh(24))
        assertFalse(p.shouldFullRefresh(0))
    }

    @Test fun `nine tap zones cover the surface and profiles differ`() {
        val w = 900f
        val h = 1800f
        val actions = mutableSetOf<TapAction>()
        for (row in 0..2) {
            for (col in 0..2) {
                actions += TapZoneMap.actionFor(TapProfile.SOFA, col * 300f + 150f, row * 600f + 300f, w, h)
            }
        }
        assertEquals(TapAction.NEXT_PAGE, TapZoneMap.actionFor(TapProfile.SOFA, 850f, 900f, w, h))
        assertEquals(TapAction.PREV_PAGE, TapZoneMap.actionFor(TapProfile.SOFA, 50f, 900f, w, h))
        assertEquals(TapAction.TTS, TapZoneMap.actionFor(TapProfile.SOFA, 450f, 900f, w, h))
        assertEquals(TapAction.SCROLL, TapZoneMap.actionFor(TapProfile.TREADMILL, 450f, 900f, w, h))
        // Edge coordinates are clamped into valid zones.
        assertEquals(TapAction.NEXT_PAGE, TapZoneMap.actionFor(TapProfile.SOFA, w, 0f, w, h))
        assertEquals(TapAction.PREV_PAGE, TapZoneMap.actionFor(TapProfile.SOFA, 0f, 0f, w, h))
        assertEquals(TapAction.TOC, TapZoneMap.actionFor(TapProfile.SOFA, 450f, 1500f, w, h))
        assertEquals(TapAction.BOOKMARK, TapZoneMap.actionFor(TapProfile.SOFA, w, h, w, h))
        assertTrue(actions.size >= 5)
    }

    @Test fun `keys map volume page dpad bt clickers and media`() {
        assertEquals(TapAction.NEXT_PAGE, KeyEventMapper.map(KeyEventMapper.Key.VOLUME_DOWN)?.short)
        assertEquals(TapAction.PREV_PAGE, KeyEventMapper.map(KeyEventMapper.Key.VOLUME_UP)?.short)
        assertEquals(TapAction.TTS, KeyEventMapper.map(KeyEventMapper.Key.MEDIA_PLAY_PAUSE)?.short)
        val longPress = KeyEventMapper.map(KeyEventMapper.Key.DPAD_CENTER, longPress = true)
        assertEquals(TapAction.BOOKMARK, longPress?.short)
        assertEquals(TapAction.BOOKMARK, longPress?.long)
        assertEquals(TapAction.NEXT_PAGE, KeyEventMapper.map(KeyEventMapper.Key.BUTTON_A)?.short)
        assertEquals(TapAction.PREV_PAGE, KeyEventMapper.map(KeyEventMapper.Key.BUTTON_B)?.short)
    }

    @Test fun `stylus smoothing keeps shape and decimation removes jitter`() {
        val raw = (0..20).map { i -> StylusPoint(i * 5f, (i % 2) * 0.5f, 0.5f, i * 8L) }
        val stroke = StrokeSmoother.smooth(raw)
        assertEquals(raw.size, stroke.points.size)
        assertTrue(stroke.points.zipWithNext().all { (a, b) -> b.tMs >= a.tMs })
        assertTrue(stroke.widthPx in 1.5f..5f)
        val b = stroke.bounds()
        assertTrue(b[2] >= b[0] && b[3] >= b[1])
        val decimated =
            StrokeSmoother.decimate(
                listOf(
                    StylusPoint(0f, 0f, 1f, 0),
                    StylusPoint(0.1f, 0f, 1f, 1),
                    StylusPoint(10f, 0f, 1f, 2),
                    StylusPoint(10.2f, 0f, 1f, 3),
                    StylusPoint(30f, 0f, 1f, 4),
                ),
                2f,
            )
        assertEquals(3, decimated.size)
        assertEquals(StylusPoint(30f, 0f, 1f, 4), decimated.last())
    }

    @Test fun `pdf overlay stream draws strokes in page coordinates`() {
        val stroke = StylusStroke(listOf(StylusPoint(10f, 20f, 0.8f, 0), StylusPoint(30f, 40f, 0.8f, 5)), widthPx = 4f)
        val stream = PdfAnnotationLayer.build(listOf(stroke, StylusStroke(emptyList())), pageHeightPt = 800f).overlayContentStream
        assertTrue(stream.startsWith("q\n"))
        assertTrue(stream.contains("4.00 w"))
        assertTrue(stream.contains("10.00 780.00 m"))
        assertTrue(stream.contains("30.00 760.00 l"))
        assertTrue(stream.trimEnd().endsWith("Q"))
    }

    @Test fun `epd adapter falls back to generic and counts anti ghost refreshes`() {
        val adapter = ReflectiveEpdAdapter.detect(onFullRefresh = {})
        assertEquals("generic", adapter.name)
        val controller = EInkInputController(EInkTurboPolicy(antiGhostFullRefreshEveryPages = 3), adapter)
        assertFalse(controller.onPageTurn())
        assertFalse(controller.onPageTurn())
        assertTrue(controller.onPageTurn())
        assertTrue(adapter is GenericEpdAdapter && adapter.fullRefreshCount() == 1)
        assertEquals(TapAction.NEXT_PAGE, controller.onTap(850f, 900f, 900f, 1800f))
        assertNotNull(controller.onKey(KeyEventMapper.Key.VOLUME_DOWN))
    }
}
