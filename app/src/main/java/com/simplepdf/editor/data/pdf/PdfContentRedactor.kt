package com.simplepdf.editor.data.pdf

import com.simplepdf.editor.domain.model.PdfRect
import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.state.Concatenate
import com.tom_roush.pdfbox.contentstream.operator.state.Restore
import com.tom_roush.pdfbox.contentstream.operator.state.Save
import com.tom_roush.pdfbox.contentstream.operator.state.SetGraphicsStateParameters
import com.tom_roush.pdfbox.contentstream.operator.state.SetMatrix
import com.tom_roush.pdfbox.contentstream.operator.text.BeginText
import com.tom_roush.pdfbox.contentstream.operator.text.EndText
import com.tom_roush.pdfbox.contentstream.operator.text.MoveText
import com.tom_roush.pdfbox.contentstream.operator.text.MoveTextSetLeading
import com.tom_roush.pdfbox.contentstream.operator.text.NextLine
import com.tom_roush.pdfbox.contentstream.operator.text.SetCharSpacing
import com.tom_roush.pdfbox.contentstream.operator.text.SetFontAndSize
import com.tom_roush.pdfbox.contentstream.operator.text.SetTextHorizontalScaling
import com.tom_roush.pdfbox.contentstream.operator.text.SetTextLeading
import com.tom_roush.pdfbox.contentstream.operator.text.SetTextRenderingMode
import com.tom_roush.pdfbox.contentstream.operator.text.SetTextRise
import com.tom_roush.pdfbox.contentstream.operator.text.SetWordSpacing
import com.tom_roush.pdfbox.contentstream.operator.text.ShowText
import com.tom_roush.pdfbox.contentstream.operator.text.ShowTextAdjusted
import com.tom_roush.pdfbox.contentstream.operator.text.ShowTextLine
import com.tom_roush.pdfbox.contentstream.operator.text.ShowTextLineAndSpace
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.util.Matrix
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Safely strips text-drawing operators (Tj, TJ, ', ") whose rendered glyphs fall inside
 * patched line bounding boxes, replacing each removed operator with its exact horizontal
 * text-matrix displacement (`[-advance] TJ`) so subsequent text positions and line leading
 * remain completely intact.
 */
object PdfContentRedactor {

    private val TEXT_SHOW_OPS = setOf("Tj", "TJ", "'", "\"")

    fun redactTextInBounds(
        document: PDDocument,
        page: PDPage,
        targetRegions: List<PdfRect>
    ): Boolean {
        if (targetRegions.isEmpty()) return false
        return runCatching {
            val engine = RedactingStreamEngine(targetRegions)
            engine.processPage(page)
            if (!engine.removedAny) return@runCatching false

            val updatedStream = PDStream(document)
            updatedStream.createOutputStream().use { out ->
                ContentStreamWriter(out).writeTokens(engine.outputTokens)
            }
            page.setContents(updatedStream)
            true
        }.getOrDefault(false)
    }

    private class RedactingStreamEngine(
        private val targetRegions: List<PdfRect>
    ) : PDFStreamEngine() {

        val outputTokens = mutableListOf<Any>()
        var removedAny: Boolean = false
            private set

        private var reentrantDepth = 0

        init {
            // Graphics state & CTM (DrawObject intentionally omitted so Form XObjects pass through untouched)
            addOperator(Concatenate())
            addOperator(Restore())
            addOperator(Save())
            addOperator(SetGraphicsStateParameters())
            addOperator(SetMatrix())
            // Text object & positioning
            addOperator(BeginText())
            addOperator(EndText())
            addOperator(MoveText())
            addOperator(MoveTextSetLeading())
            addOperator(NextLine())
            addOperator(SetCharSpacing())
            addOperator(SetFontAndSize())
            addOperator(SetTextHorizontalScaling())
            addOperator(SetTextLeading())
            addOperator(SetTextRenderingMode())
            addOperator(SetTextRise())
            addOperator(SetWordSpacing())
            // Text showing
            addOperator(ShowText())
            addOperator(ShowTextAdjusted())
            addOperator(ShowTextLine())
            addOperator(ShowTextLineAndSpace())
        }

        override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
            // Avoid duplicating nested synthetic calls (e.g., ' calling T* + Tj internally)
            if (reentrantDepth > 0) {
                super.processOperator(operator, operands)
                return
            }

            reentrantDepth++
            try {
                val opName = operator.name
                if (opName in TEXT_SHOW_OPS && textMatrix != null) {
                    handleTextShowOperator(operator, operands)
                } else {
                    super.processOperator(operator, operands)
                    outputTokens.addAll(operands)
                    outputTokens.add(operator)
                }
            } finally {
                reentrantDepth--
            }
        }

        private fun handleTextShowOperator(
            operator: Operator,
            operands: MutableList<COSBase>
        ) {
            val opName = operator.name
            val ctm = graphicsState.currentTransformationMatrix.clone()

            if (opName == "'" || opName == "\"") {
                super.processOperator(operator, operands)
                val lineStart = textLineMatrix.clone()
                val mAfter = textMatrix.clone()
                val trmStart = lineStart.multiply(ctm)
                val trmAfter = mAfter.multiply(ctm)

                if (overlapsAnyTarget(trmStart.translateX, trmStart.translateY, trmAfter.translateX, trmAfter.translateY)) {
                    removedAny = true
                    if (opName == "\"" && operands.size >= 2) {
                        outputTokens.add(operands[0])
                        outputTokens.add(Operator.getOperator("Tw"))
                        outputTokens.add(operands[1])
                        outputTokens.add(Operator.getOperator("Tc"))
                    }
                    outputTokens.add(Operator.getOperator("T*"))
                    emitHorizontalAdvance(lineStart, mAfter)
                    return
                }
                outputTokens.addAll(operands)
                outputTokens.add(operator)
                return
            }

            val mBefore = textMatrix.clone()
            val trmBefore = mBefore.multiply(ctm)

            super.processOperator(operator, operands)

            val mAfter = textMatrix.clone()
            val trmAfter = mAfter.multiply(ctm)

            if (overlapsAnyTarget(trmBefore.translateX, trmBefore.translateY, trmAfter.translateX, trmAfter.translateY)) {
                removedAny = true
                emitHorizontalAdvance(mBefore, mAfter)
            } else {
                outputTokens.addAll(operands)
                outputTokens.add(operator)
            }
        }

        private fun overlapsAnyTarget(x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
            val segLeft = min(x0, x1)
            val segRight = max(x0, x1)
            val segBottom = min(y0, y1)
            val segTop = max(y0, y1)
            val midX = (x0 + x1) / 2f
            val midY = (y0 + y1) / 2f

            for (region in targetRegions) {
                val tolY = max(region.height * 0.35f, 3f)
                val tolX = 3f
                val midInside = midX in (region.left - tolX)..(region.right + tolX) &&
                    midY in (region.bottom - tolY)..(region.top + tolY)
                if (midInside) return true

                val horizOverlap = min(segRight, region.right + tolX) - max(segLeft, region.left - tolX)
                val vertNear = segTop >= (region.bottom - tolY) && segBottom <= (region.top + tolY)
                val segWidth = abs(x1 - x0)
                if (vertNear && segWidth > 0.5f && horizOverlap / segWidth > 0.5f) {
                    return true
                }
            }
            return false
        }

        private fun emitHorizontalAdvance(mBefore: Matrix, mAfter: Matrix) {
            val dx = mAfter.translateX - mBefore.translateX
            val dy = mAfter.translateY - mBefore.translateY
            val scale = hypot(mBefore.scaleX.toDouble(), mBefore.shearY.toDouble()).toFloat()
            if (scale <= 1e-4f) return

            val txLocal = (dx * mBefore.scaleX + dy * mBefore.shearY) / (scale * scale)
            val fontSize = graphicsState.textState.fontSize
            val horizScale = graphicsState.textState.horizontalScaling / 100f
            val denom = fontSize * horizScale
            if (abs(txLocal) < 0.01f || abs(denom) < 1e-4f) return

            val tjDisplacement = (-txLocal * 1000f) / denom
            val array = COSArray().apply { add(COSFloat(tjDisplacement)) }
            outputTokens.add(array)
            outputTokens.add(Operator.getOperator("TJ"))
        }
    }
}
