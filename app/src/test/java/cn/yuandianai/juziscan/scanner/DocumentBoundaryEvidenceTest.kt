package cn.yuandianai.juziscan.scanner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentBoundaryEvidenceTest {
    @Test
    fun consistentBoundaryAcrossOffsetsIsAccepted() {
        assertTrue(DocumentBoundaryEvidence.isSupported(floatArrayOf(26f, 31f, 35f)))
    }

    @Test
    fun isolatedTextureLineIsRejected() {
        assertFalse(DocumentBoundaryEvidence.isSupported(floatArrayOf(0f, 42f, 1f)))
    }

    @Test
    fun weakLowContrastEdgeIsRejected() {
        assertFalse(DocumentBoundaryEvidence.isSupported(floatArrayOf(10f, 13f, 16f)))
    }

    @Test
    fun twoConsistentOffsetsCanSupportAnUnevenEdge() {
        assertTrue(DocumentBoundaryEvidence.isSupported(floatArrayOf(24f, 16f, 8f)))
    }

    @Test
    fun insufficientSamplesAreRejected() {
        assertFalse(DocumentBoundaryEvidence.isSupported(floatArrayOf(40f)))
    }

    @Test
    fun orderedConvexDocumentQuadIsAccepted() {
        assertTrue(DocumentBoundaryEvidence.isValidQuad(listOf(
            0.12f to 0.10f, 0.88f to 0.14f, 0.84f to 0.90f, 0.10f to 0.86f
        )))
    }

    @Test
    fun crossedOrConcaveQuadIsRejected() {
        assertFalse(DocumentBoundaryEvidence.isValidQuad(listOf(
            0.10f to 0.10f, 0.90f to 0.90f, 0.90f to 0.10f, 0.10f to 0.90f
        )))
    }

    @Test
    fun duplicateOrOutOfBoundsCornerIsRejected() {
        assertFalse(DocumentBoundaryEvidence.isValidQuad(listOf(
            0.10f to 0.10f, 0.90f to 0.10f, 0.90f to 0.90f, 0.10f to 0.10f
        )))
        assertFalse(DocumentBoundaryEvidence.isValidQuad(listOf(
            -0.01f to 0.10f, 0.90f to 0.10f, 0.90f to 0.90f, 0.10f to 0.90f
        )))
    }
}
