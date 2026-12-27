package cn.yuandianai.juziscan.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrRecognizerTest {
    @Test
    fun smallImage_usesOneFullFrameTile() {
        assertEquals(listOf(OcrTile(0, 0, 1200, 900)), buildOcrTiles(1200, 900))
    }

    @Test
    fun largeLandscapeImage_tilesCoverFullWidthAndHeightWithOverlap() {
        val width = 3600
        val height = 2200
        val tiles = buildOcrTiles(width, height)
        assertTrue(tiles.size > 1)
        assertEquals(0, tiles.minOf { it.left })
        assertEquals(0, tiles.minOf { it.top })
        assertEquals(width, tiles.maxOf { it.left + it.width })
        assertEquals(height, tiles.maxOf { it.top + it.height })
        assertTrue(tiles.all { it.width <= 1600 && it.height <= 1600 })
        assertTrue(tiles.any { a -> tiles.any { b -> a !== b &&
            a.top == b.top && kotlin.math.abs(a.left - b.left) < a.width } })
    }

    @Test
    fun largePortraitImage_coversBottomEdge() {
        val tiles = buildOcrTiles(900, 5000)
        assertEquals(5000, tiles.maxOf { it.top + it.height })
        assertEquals(0, tiles.minOf { it.left })
        assertEquals(900, tiles.maxOf { it.left + it.width })
    }

    @Test
    fun overlappingTiles_removeOnlyContiguousDuplicateLines() {
        assertEquals("第一行\n第二行\n第三行", mergeOverlappingOcrText(
            listOf("第一行\n第二行", "第二行\n第三行")
        ))
        assertEquals("标题\n内容\n标题", mergeOverlappingOcrText(
            listOf("标题\n内容", "标题")
        ))
    }
    @Test
    fun multiColumnTiles_mergeHorizontalAndVerticalSeams() {
        val tiles = listOf(
            OcrTile(0, 0, 1600, 1600), OcrTile(1200, 0, 1600, 1600),
            OcrTile(0, 1200, 1600, 1600), OcrTile(1200, 1200, 1600, 1600)
        )
        val text = mergeOcrTileTexts(
            tiles,
            listOf(
                "标题\n第一行", "第一行\n第二行",
                "第二行\n第三行", "第三行\n第四行"
            )
        )
        assertEquals("标题\n第一行\n第二行\n第三行\n第四行", text)
    }

}
