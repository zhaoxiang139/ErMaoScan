package cn.yuandianai.juziscan.scan

/** WordprocessingML page geometry for A4 portrait with half-inch margins. */
internal object DocxLayout {
    const val PAGE_WIDTH_TWIPS = 11_906
    const val PAGE_HEIGHT_TWIPS = 16_838
    const val MARGIN_TWIPS = 720
    private const val EMU_PER_TWIP = 635L

    val usableWidthEmu: Long = (PAGE_WIDTH_TWIPS - MARGIN_TWIPS * 2L) * EMU_PER_TWIP
    val usableHeightEmu: Long = (PAGE_HEIGHT_TWIPS - MARGIN_TWIPS * 2L) * EMU_PER_TWIP

    fun imageExtent(pixelWidth: Int, pixelHeight: Int, extraFooterTwips: Int = 0): Pair<Long, Long> {
        require(pixelWidth > 0 && pixelHeight > 0) { "DOCX 图片尺寸无效" }
        require(extraFooterTwips >= 0) { "DOCX 底部留白无效" }
        val pageUsableHeightEmu = (PAGE_HEIGHT_TWIPS + extraFooterTwips - MARGIN_TWIPS * 2L) * EMU_PER_TWIP
        val scale = minOf(
            usableWidthEmu.toDouble() / pixelWidth,
            pageUsableHeightEmu.toDouble() / pixelHeight
        )
        return Pair(
            (pixelWidth * scale).toLong().coerceAtLeast(1L),
            (pixelHeight * scale).toLong().coerceAtLeast(1L)
        )
    }
}
