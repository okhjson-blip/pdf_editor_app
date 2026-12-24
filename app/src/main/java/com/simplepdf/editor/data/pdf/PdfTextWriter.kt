package com.simplepdf.editor.data.pdf

import android.content.Context
import android.graphics.Color
import com.simplepdf.editor.domain.model.TextEditPatch
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Applies non-destructive line edit patches to a PDF by masking the original bounding box
 * with its sampled background color and writing updated text with an embedded subset Korean/Latin TTF font.
 */
class PdfTextWriter(
    private val context: Context
) {
    suspend fun writePatchedPdf(
        sourcePdf: File,
        outputPdf: File,
        patches: Collection<TextEditPatch>
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val patchesByPage = patches.groupBy { it.pageIndex }
            PDDocument.load(sourcePdf).use { doc ->
                val font = context.assets.open(FONT_ASSET_PATH).use { stream ->
                    // embedSubset = true prevents multi-MB font bloat while supporting full Hangul + Latin
                    PDType0Font.load(doc, stream, true)
                }

                for ((pageIndex, pagePatches) in patchesByPage) {
                    if (pageIndex !in 0 until doc.numberOfPages) continue
                    val page = doc.getPage(pageIndex)

                    // 1) Strip original text operators inside edited line bounds so copy/paste,
                    //    search, and future re-edits do not contain ghost text from old lines.
                    PdfContentRedactor.redactTextInBounds(
                        document = doc,
                        page = page,
                        targetRegions = pagePatches.map { it.originalLine.pdfBounds }
                    )

                    // 2) Mask background (fallback for Form XObjects) and render updated text.
                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true // resetContext = true guarantees clean unrotated PDF user space
                    ).use { cs ->
                        for (patch in pagePatches) {
                            applyPatch(cs, font, patch)
                        }
                    }
                }

                outputPdf.parentFile?.mkdirs()
                doc.save(outputPdf)
            }

            // Integrity check: ensure the saved PDF re-opens cleanly before returning
            PDDocument.load(outputPdf).use { verified ->
                require(verified.numberOfPages > 0) { "저장된 PDF 페이지가 비어 있습니다." }
            }
            outputPdf
        }
    }

    private fun applyPatch(
        cs: PDPageContentStream,
        font: PDType0Font,
        patch: TextEditPatch
    ) {
        val line = patch.originalLine
        val bounds = line.pdfBounds
        val pad = (line.fontSizePt * 0.14f).coerceIn(1f, 3.5f)

        // 1. Cover original line area cleanly with sampled background color
        val bg = patch.bgColorArgb
        cs.saveGraphicsState()
        cs.setNonStrokingColor(
            Color.red(bg) / 255f,
            Color.green(bg) / 255f,
            Color.blue(bg) / 255f
        )
        cs.addRect(
            bounds.left - pad,
            bounds.bottom - pad,
            bounds.width + pad * 2f,
            bounds.height + pad * 2f
        )
        cs.fill()
        cs.restoreGraphicsState()

        if (patch.isDeleted || patch.newText.isBlank()) return

        // 2. Sanitize unsupported control characters and fit text within page bounds
        val safeText = sanitizeTextForFont(font, patch.newText)
        if (safeText.isBlank()) return

        val fittedFontSize = fitFontSizeToWidth(
            font = font,
            text = safeText,
            desiredSizePt = patch.fontSizePt,
            maxWidthPt = line.maxAvailableWidthPt
        )

        val fg = patch.textColorArgb
        cs.saveGraphicsState()
        cs.beginText()
        cs.setFont(font, fittedFontSize)
        cs.setNonStrokingColor(
            Color.red(fg) / 255f,
            Color.green(fg) / 255f,
            Color.blue(fg) / 255f
        )
        cs.setTextMatrix(
            Matrix.getRotateInstance(
                line.textAngleRad.toDouble(),
                line.baselinePdfX,
                line.baselinePdfY
            )
        )
        cs.showText(safeText)
        cs.endText()
        cs.restoreGraphicsState()
    }

    private fun fitFontSizeToWidth(
        font: PDType0Font,
        text: String,
        desiredSizePt: Float,
        maxWidthPt: Float
    ): Float {
        val clampedDesired = desiredSizePt.coerceIn(6f, 96f)
        val rawWidthAt1Pt = runCatching { font.getStringWidth(text) / 1000f }.getOrDefault(0f)
        if (rawWidthAt1Pt <= 0f || maxWidthPt <= 0f) return clampedDesired
        val projectedWidth = rawWidthAt1Pt * clampedDesired
        return if (projectedWidth > maxWidthPt) {
            (maxWidthPt / rawWidthAt1Pt).coerceAtLeast(6f)
        } else {
            clampedDesired
        }
    }

    private fun sanitizeTextForFont(font: PDType0Font, text: String): String {
        val cleaned = text.replace("\r", " ").replace("\n", " ").replace("\t", " ")
        val sb = StringBuilder(cleaned.length)
        for (ch in cleaned) {
            if (ch.code < 0x20) continue
            val encodable = runCatching {
                font.encode(ch.toString())
                true
            }.getOrDefault(false)
            if (encodable) {
                sb.append(ch)
            } else {
                sb.append(' ')
            }
        }
        return sb.toString()
    }

    companion object {
        const val FONT_ASSET_PATH = "fonts/NanumGothic-Regular.ttf"
    }
}
