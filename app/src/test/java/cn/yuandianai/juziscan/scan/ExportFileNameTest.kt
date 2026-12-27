package cn.yuandianai.juziscan.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ExportFileNameTest {
    @Test fun removesPathSeparatorsAndControlCharacters() {
        val result = sanitizeExportFileName("../folder\\scan\u0000:page?.pdf")
        assertFalse(result.contains('/'))
        assertFalse(result.contains('\\'))
        assertFalse(result.contains('\u0000'))
        assertEquals("_folder_scan__page_.pdf", result)
    }

    @Test fun blankNameGetsFallback() {
        assertTrueStartsWithFallback(sanitizeExportFileName(" .  "))
    }

    private fun assertTrueStartsWithFallback(value: String) {
        assertEquals(true, value.startsWith("二毛扫描_"))
    }
}
