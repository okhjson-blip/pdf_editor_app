package com.simplepdf.editor.data.pdf

import com.simplepdf.editor.domain.model.EditableTextLine
import com.simplepdf.editor.domain.model.PdfRect
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Extracts editable single-line text blocks from a decrypted PDF using PDFBox-Android's
 * [PDFTextStripper] and [LineGrouper].
 */
class PdfTextExtractor(
    private val pdfFile: File
) {
    private val cache = ConcurrentHashMap<Int, List<EditableTextLine>>()
    private val extractMutex = Mutex()

    suspend fun extractPageLines(pageIndex: Int): List<EditableTextLine> = withContext(Dispatchers.IO) {
        cache[pageIndex]?.let { return@withContext it }

        extractMutex.withLock {
            cache[pageIndex]?.let { return@withLock it }
            PDDocument.load(pdfFile).use { doc ->
                if (pageIndex !in 0 until doc.numberOfPages) return@use emptyList()
                val lines = extractFromOpenDocument(doc, pageIndex)
                cache[pageIndex] = lines
                lines
            }
        }
    }

    suspend fun extractAllPages(pageCount: Int): Map<Int, List<EditableTextLine>> = withContext(Dispatchers.IO) {
        extractMutex.withLock {
            val missing = (0 until pageCount).filter { !cache.containsKey(it) }
            if (missing.isNotEmpty()) {
                PDDocument.load(pdfFile).use { doc ->
                    for (pageIndex in missing) {
                        if (pageIndex in 0 until doc.numberOfPages) {
                            cache[pageIndex] = extractFromOpenDocument(doc, pageIndex)
                        }
                    }
                }
            }
            (0 until pageCount).associateWith { cache[it].orEmpty() }
        }
    }

    fun clearCache() {
        cache.clear()
    }

    internal fun extractFromOpenDocument(doc: PDDocument, pageIndex: Int): List<EditableTextLine> {
        val page = doc.getPage(pageIndex)
        val box = page.cropBox ?: page.mediaBox
        val cropRect = PdfRect(
            left = box.lowerLeftX,
            bottom = box.lowerLeftY,
            right = box.upperRightX,
            top = box.upperRightY
        )
        val rotation = PdfCoordinateMapper.normalizeRotation(page.rotation)
        val tokens = mutableListOf<GlyphToken>()

        val stripper = object : PDFTextStripper() {
            override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                if (textPositions == null) return
                for (tp in textPositions) {
                    val unicode = tp.unicode ?: continue
                    if (unicode.isEmpty()) continue

                    val tm = tp.textMatrix
                    val tx = tm.translateX
                    val ty = tm.translateY
                    val angleRad = atan2(tm.shearY.toDouble(), tm.scaleX.toDouble()).toFloat()

                    val effectiveFontSize = resolveFontSizePt(tp)
                    val advWidth = tp.widthDirAdj.coerceAtLeast(effectiveFontSize * 0.25f)
                    val ascent = max(tp.heightDir * 1.15f, effectiveFontSize * 0.85f)
                    val descent = effectiveFontSize * 0.25f

                    val pdfBounds = computeGlyphPdfBounds(
                        originX = tx,
                        originY = ty,
                        angleRad = angleRad,
                        width = advWidth,
                        ascent = ascent,
                        descent = descent
                    )

                    tokens.add(
                        GlyphToken(
                            unicode = unicode,
                            visualX = tp.xDirAdj,
                            visualY = tp.yDirAdj,
                            visualWidth = tp.widthDirAdj.coerceAtLeast(0f),
                            visualHeight = tp.heightDir.coerceAtLeast(effectiveFontSize * 0.7f),
                            pdfBaselineX = tx,
                            pdfBaselineY = ty,
                            pdfBounds = pdfBounds,
                            fontSizePt = effectiveFontSize,
                            textAngleRad = angleRad
                        )
                    )
                }
            }
        }
        stripper.startPage = pageIndex + 1
        stripper.endPage = pageIndex + 1
        stripper.sortByPosition = true
        stripper.getText(doc)

        return LineGrouper.groupTokensIntoLines(
            pageIndex = pageIndex,
            tokens = tokens,
            cropBox = cropRect,
            rotation = rotation
        )
    }

    private fun resolveFontSizePt(tp: TextPosition): Float {
        val tm = tp.textMatrix
        val matrixScale = hypot(tm.scaleX.toDouble(), tm.shearY.toDouble()).toFloat()
        val rawPt = tp.fontSizeInPt
        val scaled = if (rawPt in 4f..144f) {
            rawPt
        } else if (tp.fontSize > 0f && matrixScale > 0f) {
            tp.fontSize * matrixScale
        } else {
            tp.heightDir * 1.35f
        }
        return scaled.coerceIn(6f, 96f)
    }

    private fun computeGlyphPdfBounds(
        originX: Float,
        originY: Float,
        angleRad: Float,
        width: Float,
        ascent: Float,
        descent: Float
    ): PdfRect {
        val c = cos(angleRad.toDouble()).toFloat()
        val s = sin(angleRad.toDouble()).toFloat()
        // Local glyph rectangle corners: (0, -descent), (width, -descent), (0, ascent), (width, ascent)
        val localCorners = arrayOf(
            0f to -descent,
            width to -descent,
            0f to ascent,
            width to ascent
        )
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        for ((lx, ly) in localCorners) {
            val px = originX + lx * c - ly * s
            val py = originY + lx * s + ly * c
            minX = min(minX, px)
            maxX = max(maxX, px)
            minY = min(minY, py)
            maxY = max(maxY, py)
        }
        return PdfRect(left = minX, bottom = minY, right = maxX, top = maxY)
    }
}
