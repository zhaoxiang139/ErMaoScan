package cn.yuandianai.juziscan.scan

import org.junit.Assert.assertTrue
import org.junit.Test

class DocxLayoutTest {
    @Test fun imageNeverExceedsPrintableA4Area() {
        val extent = DocxLayout.imageExtent(2480, 3508)
        assertTrue(extent.first <= DocxLayout.usableWidthEmu)
        assertTrue(extent.second <= DocxLayout.usableHeightEmu)
    }

    @Test fun imageAspectRatioIsPreserved() {
        val extent = DocxLayout.imageExtent(4000, 2000)
        assertTrue(kotlin.math.abs(extent.first.toDouble() / extent.second.toDouble() - 2.0) < 0.001)
    }

    @Test fun footerCanExtendPageWithoutShrinkingOriginalPrintableArea() {
        val noFooter = DocxLayout.imageExtent(2480, 3508)
        val withFooter = DocxLayout.imageExtent(2480, 3508 + 120, 576)
        assertTrue(withFooter.second > noFooter.second)
        assertTrue(withFooter.first <= DocxLayout.usableWidthEmu)
    }

    @Test fun invalidDimensionsAreRejected() {
        try {
            DocxLayout.imageExtent(0, 100)
            throw AssertionError("Expected invalid dimensions to fail")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
}
