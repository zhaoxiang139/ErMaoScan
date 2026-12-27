package cn.yuandianai.juziscan.scan

import org.junit.Assert.assertTrue
import org.junit.Test

class BottomWatermarkLayoutTest {
    @Test fun footerHeightScalesWithDpi() {
        val at300 = BottomWatermarkLayout.footerHeightPx(300, 12f, 2f, 4f)
        val at600 = BottomWatermarkLayout.footerHeightPx(600, 12f, 2f, 4f)
        assertTrue(at300 > 0)
        assertTrue(kotlin.math.abs(at600 - at300 * 2) <= 1)
    }

    @Test fun footerHeightConvertsToPhysicalTwips() {
        val px = BottomWatermarkLayout.footerHeightPx(300, 12f, 2f, 4f)
        val twips = BottomWatermarkLayout.footerHeightTwips(300, px)
        assertTrue(twips > 0)
        assertTrue(kotlin.math.abs(twips - px * 4.8f) <= 1f)
    }

    @Test fun invalidFooterGeometryIsRejected() {
        try {
            BottomWatermarkLayout.footerHeightPx(300, 100f, 2f, 4f)
            throw AssertionError("Expected invalid font size to fail")
        } catch (_: IllegalArgumentException) { }
    }
}
