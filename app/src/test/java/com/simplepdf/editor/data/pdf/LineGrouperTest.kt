package com.simplepdf.editor.data.pdf

import com.simplepdf.editor.domain.model.PdfRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineGrouperTest {

    private val cropBox = PdfRect(0f, 0f, 600f, 800f)

    private fun token(ch: String, x: Float, y: Float, w: Float = 8f, fontSize: Float = 12f): GlyphToken {
        val pdfY = 800f - y
        return GlyphToken(
            unicode = ch,
            visualX = x,
            visualY = y,
            visualWidth = w,
            visualHeight = fontSize * 0.8f,
            pdfBaselineX = x,
            pdfBaselineY = pdfY,
            pdfBounds = PdfRect(x, pdfY - 3f, x + w, pdfY + fontSize * 0.85f),
            fontSizePt = fontSize,
            textAngleRad = 0f
        )
    }

    @Test
    fun groupsKoreanAndEnglishIntoSingleLine() {
        val tokens = listOf(
            token("안", 50f, 100f, 10f),
            token("녕", 60f, 100.5f, 10f),
            token("P", 76f, 100f, 7f), // small space gap -> inserts ' '
            token("D", 83f, 100f, 7f),
            token("F", 90f, 100f, 7f)
        )
        val lines = LineGrouper.groupTokensIntoLines(0, tokens, cropBox, 0)
        assertEquals(1, lines.size)
        assertEquals("안녕 PDF", lines.first().text)
    }

    @Test
    fun splitsMultiColumnTextOnLargeHorizontalGap() {
        val tokens = listOf(
            token("항", 50f, 120f, 10f),
            token("목", 60f, 120f, 10f),
            // Large gap (> 3 * 12pt = 36pt) -> separate table column
            token("금", 200f, 120f, 10f),
            token("액", 210f, 120f, 10f)
        )
        val lines = LineGrouper.groupTokensIntoLines(0, tokens, cropBox, 0)
        assertEquals(2, lines.size)
        assertEquals("항목", lines[0].text)
        assertEquals("금액", lines[1].text)
    }

    @Test
    fun emptyTokensReturnsEmptyLinesForScannedPdfDetection() {
        val lines = LineGrouper.groupTokensIntoLines(0, emptyList(), cropBox, 0)
        assertTrue(lines.isEmpty())
    }
}
