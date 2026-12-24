package com.simplepdf.editor.data.pdf

import com.simplepdf.editor.domain.model.EditableTextLine
import com.simplepdf.editor.domain.model.PdfRect
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure Kotlin representation of a single extracted glyph token for unit-testable line grouping.
 */
data class GlyphToken(
    val unicode: String,
    /** Visual X position (pt, left-to-right on display page). */
    val visualX: Float,
    /** Visual Y baseline position (pt, top-to-bottom on display page). */
    val visualY: Float,
    val visualWidth: Float,
    val visualHeight: Float,
    /** Raw PDF user-space baseline origin. */
    val pdfBaselineX: Float,
    val pdfBaselineY: Float,
    /** Raw PDF user-space bounding box of this glyph. */
    val pdfBounds: PdfRect,
    val fontSizePt: Float,
    val textAngleRad: Float
)

/**
 * Groups raw glyph tokens into clean single-line editable units, splitting multi-column layouts
 * when horizontal gaps exceed a column threshold.
 */
object LineGrouper {

    private const val Y_TOLERANCE_FACTOR = 0.45f
    private const val COLUMN_GAP_FACTOR = 3.0f
    private const val SPACE_GAP_FACTOR = 0.28f

    fun groupTokensIntoLines(
        pageIndex: Int,
        tokens: List<GlyphToken>,
        cropBox: PdfRect,
        rotation: Int
    ): List<EditableTextLine> {
        val visible = tokens.filter { it.unicode.isNotEmpty() && !it.unicode.all { ch -> ch == '\r' || ch == '\n' } }
        if (visible.isEmpty()) return emptyList()

        // Sort top-to-bottom by visual baseline, then left-to-right
        val sorted = visible.sortedWith(compareBy<GlyphToken>({ it.visualY }, { it.visualX }))

        // Step 1: Bucket into horizontal rows by visualY tolerance
        val rawRows = mutableListOf<MutableList<GlyphToken>>()
        for (token in sorted) {
            val matchingRow = rawRows.lastOrNull { row ->
                val avgY = row.map { it.visualY }.average().toFloat()
                val avgFont = row.map { it.fontSizePt }.average().toFloat().coerceAtLeast(6f)
                abs(token.visualY - avgY) <= avgFont * Y_TOLERANCE_FACTOR
            }
            if (matchingRow != null) {
                matchingRow.add(token)
            } else {
                rawRows.add(mutableListOf(token))
            }
        }

        // Step 2: Within each row, sort left-to-right and split columns on large horizontal gaps
        val result = mutableListOf<EditableTextLine>()
        var lineCounter = 0

        for (row in rawRows) {
            row.sortBy { it.visualX }
            val segments = splitRowIntoSegments(row)
            for (segment in segments) {
                val builtText = reconstructLineText(segment).trim()
                if (builtText.isEmpty()) continue

                val first = segment.first()
                val medianFontSize = segment.map { it.fontSizePt }
                    .sorted()
                    .let { it[it.size / 2] }
                    .coerceIn(6f, 96f)

                var minLeft = Float.POSITIVE_INFINITY
                var minBottom = Float.POSITIVE_INFINITY
                var maxRight = Float.NEGATIVE_INFINITY
                var maxTop = Float.NEGATIVE_INFINITY
                for (g in segment) {
                    minLeft = min(minLeft, g.pdfBounds.left)
                    minBottom = min(minBottom, g.pdfBounds.bottom)
                    maxRight = max(maxRight, g.pdfBounds.right)
                    maxTop = max(maxTop, g.pdfBounds.top)
                }

                val pdfBounds = PdfRect(
                    left = minLeft,
                    bottom = minBottom,
                    right = maxRight,
                    top = maxTop
                )
                val normalizedBounds = PdfCoordinateMapper.pdfRectToNormalized(
                    pdfRect = pdfBounds,
                    cropBox = cropBox,
                    rotation = rotation
                )

                val availableWidth = computeAvailableWidthPt(
                    baselineX = first.pdfBaselineX,
                    baselineY = first.pdfBaselineY,
                    angleRad = first.textAngleRad,
                    cropBox = cropBox,
                    fallbackLineWidth = max(pdfBounds.width, pdfBounds.height)
                )

                result.add(
                    EditableTextLine(
                        id = "p${pageIndex}_l${lineCounter++}",
                        pageIndex = pageIndex,
                        text = builtText,
                        pdfBounds = pdfBounds,
                        normalizedBounds = normalizedBounds,
                        baselinePdfX = first.pdfBaselineX,
                        baselinePdfY = first.pdfBaselineY,
                        textAngleRad = first.textAngleRad,
                        fontSizePt = medianFontSize,
                        maxAvailableWidthPt = availableWidth
                    )
                )
            }
        }

        return result
    }

    private fun splitRowIntoSegments(sortedRow: List<GlyphToken>): List<List<GlyphToken>> {
        if (sortedRow.isEmpty()) return emptyList()
        val segments = mutableListOf<MutableList<GlyphToken>>()
        var current = mutableListOf(sortedRow.first())
        segments.add(current)

        for (i in 1 until sortedRow.size) {
            val prev = sortedRow[i - 1]
            val curr = sortedRow[i]
            val gap = curr.visualX - (prev.visualX + prev.visualWidth)
            val fontRef = max(prev.fontSizePt, curr.fontSizePt).coerceAtLeast(6f)
            if (gap > fontRef * COLUMN_GAP_FACTOR) {
                current = mutableListOf(curr)
                segments.add(current)
            } else {
                current.add(curr)
            }
        }
        return segments
    }

    private fun reconstructLineText(segment: List<GlyphToken>): String {
        val sb = StringBuilder()
        for (i in segment.indices) {
            val curr = segment[i]
            if (i > 0) {
                val prev = segment[i - 1]
                val gap = curr.visualX - (prev.visualX + prev.visualWidth)
                val spaceThreshold = max(prev.fontSizePt, curr.fontSizePt).coerceAtLeast(6f) * SPACE_GAP_FACTOR
                if (gap > spaceThreshold && !sb.endsWith(" ") && !curr.unicode.startsWith(" ")) {
                    sb.append(' ')
                }
            }
            sb.append(curr.unicode)
        }
        return sb.toString()
    }

    private fun computeAvailableWidthPt(
        baselineX: Float,
        baselineY: Float,
        angleRad: Float,
        cropBox: PdfRect,
        fallbackLineWidth: Float
    ): Float {
        val dx = cos(angleRad.toDouble()).toFloat()
        val dy = sin(angleRad.toDouble()).toFloat()
        val margin = 12f
        val dist = when {
            dx > 0.7f -> (cropBox.right - margin) - baselineX
            dx < -0.7f -> baselineX - (cropBox.left + margin)
            dy > 0.7f -> (cropBox.top - margin) - baselineY
            dy < -0.7f -> baselineY - (cropBox.bottom + margin)
            else -> fallbackLineWidth
        }
        return max(dist, fallbackLineWidth).coerceAtLeast(24f)
    }
}
