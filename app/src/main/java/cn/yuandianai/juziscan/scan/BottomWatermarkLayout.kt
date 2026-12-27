package cn.yuandianai.juziscan.scan

/** Geometry shared by bitmap, PDF and DOCX footer-watermark exporters. */
internal object BottomWatermarkLayout {
    fun footerHeightPx(dpi: Int, fontSizePt: Float, verticalPaddingMm: Float, bottomPaddingMm: Float): Int {
        require(dpi == 300 || dpi == 600)
        require(fontSizePt.isFinite() && fontSizePt in 4f..72f)
        require(verticalPaddingMm.isFinite() && verticalPaddingMm in 0f..30f)
        require(bottomPaddingMm.isFinite() && bottomPaddingMm in 0f..50f)
        val textPx = fontSizePt * dpi / 72f
        val verticalPx = verticalPaddingMm * dpi / 25.4f
        val bottomPx = bottomPaddingMm * dpi / 25.4f
        return kotlin.math.ceil(textPx + verticalPx * 2f + bottomPx).toInt().coerceAtLeast(1)
    }

    fun footerHeightTwips(dpi: Int, footerHeightPx: Int): Int {
        require(dpi == 300 || dpi == 600)
        require(footerHeightPx >= 0)
        // 1 inch = 1440 twips.
        return kotlin.math.round(footerHeightPx * 1440.0 / dpi).toInt()
    }
}
