package cn.yuandianai.juziscan.scan

import org.junit.Assert.assertEquals
import org.junit.Test

class ExportResolutionTest {
    @Test fun a4PortraitUsesRequestedRasterDensity() {
        assertEquals(ExportRasterSize(2480, 3508), a4RasterSize(300, false))
        assertEquals(ExportRasterSize(4960, 7016), a4RasterSize(600, false))
    }

    @Test fun a4LandscapeSwapsDimensions() {
        assertEquals(ExportRasterSize(3508, 2480), a4RasterSize(300, true))
        assertEquals(ExportRasterSize(7016, 4960), a4RasterSize(600, true))
    }
}
