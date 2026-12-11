package com.workcamera

import org.junit.Assert.assertEquals
import org.junit.Test

/** v2.1 變焦三檔：範圍夾取與按鈕標示。 */
class ZoomTest {

    @Test
    fun clampWithinRange() {
        assertEquals(1.0f, Zoom.clampZoom(1.0f, 0.6f, 10f), 0.001f)
        assertEquals(0.6f, Zoom.clampZoom(0.6f, 0.6f, 10f), 0.001f)
        assertEquals(2.0f, Zoom.clampZoom(2.0f, 0.6f, 10f), 0.001f)
    }

    @Test
    fun clampBelowMin() {
        // 邏輯相機不支援 0.6x（最小 1.0x）時，0.6x 夾到 1.0x，不閃退。
        assertEquals(1.0f, Zoom.clampZoom(0.6f, 1.0f, 10f), 0.001f)
    }

    @Test
    fun clampAboveMax() {
        // 最大只有 1.8x 時，2.0x 夾到 1.8x。
        assertEquals(1.8f, Zoom.clampZoom(2.0f, 0.6f, 1.8f), 0.001f)
    }

    @Test
    fun labels() {
        assertEquals("0.6x", Zoom.label(0.6f))
        assertEquals("1.0x", Zoom.label(1.0f))
        assertEquals("2.0x", Zoom.label(2.0f))
    }

    @Test
    fun levelsAreThree() {
        assertEquals(listOf(0.6f, 1.0f, 2.0f), Zoom.LEVELS)
    }
}
