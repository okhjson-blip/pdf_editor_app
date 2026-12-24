package com.simplepdf.editor.data.pdf

import com.simplepdf.editor.domain.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfCoordinateMapperTest {

    private val cropBox = PdfRect(left = 10f, bottom = 20f, right = 610f, top = 820f) // 600 x 800

    @Test
    fun roundTripAllRotations() {
        val pdfX = 160f // u = 150 / 600 = 0.25
        val pdfY = 620f // v = (820 - 620) / 800 = 0.25

        for (rotation in listOf(0, 90, 180, 270)) {
            val (nx, ny) = PdfCoordinateMapper.pdfPointToNormalized(pdfX, pdfY, cropBox, rotation)
            val (rx, ry) = PdfCoordinateMapper.normalizedPointToPdf(nx, ny, cropBox, rotation)
            assertEquals("X mismatch at rot=$rotation", pdfX, rx, 0.01f)
            assertEquals("Y mismatch at rot=$rotation", pdfY, ry, 0.01f)
        }
    }

    @Test
    fun visualPageSizeSwapsFor90And270() {
        val s0 = PdfCoordinateMapper.toVisualPageSize(cropBox, 0)
        assertEquals(600f, s0.visualWidthPt, 0.01f)
        assertEquals(800f, s0.visualHeightPt, 0.01f)

        val s90 = PdfCoordinateMapper.toVisualPageSize(cropBox, 90)
        assertEquals(800f, s90.visualWidthPt, 0.01f)
        assertEquals(600f, s90.visualHeightPt, 0.01f)

        val s270 = PdfCoordinateMapper.toVisualPageSize(cropBox, 270)
        assertEquals(800f, s270.visualWidthPt, 0.01f)
        assertEquals(600f, s270.visualHeightPt, 0.01f)
    }

    @Test
    fun rotation90MovesBottomLeftToTopLeft() {
        // Bottom-left of unrotated cropBox (10, 20) should map to visual top-left (0, 0) at /Rotate 90
        val (nx, ny) = PdfCoordinateMapper.pdfPointToNormalized(10f, 20f, cropBox, 90)
        assertEquals(0f, nx, 0.001f)
        assertEquals(0f, ny, 0.001f)
    }
}
