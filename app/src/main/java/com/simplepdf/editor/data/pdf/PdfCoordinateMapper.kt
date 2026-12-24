package com.simplepdf.editor.data.pdf

import com.simplepdf.editor.domain.model.NormRect
import com.simplepdf.editor.domain.model.PageSizePt
import com.simplepdf.editor.domain.model.PdfRect

/**
 * Converts between raw PDF user-space coordinates (bottom-left origin, unrotated CropBox)
 * and Android visual page-space normalized coordinates (0f..1f, top-left origin, rotation applied).
 */
object PdfCoordinateMapper {

    fun normalizeRotation(rotation: Int): Int = ((rotation % 360) + 360) % 360

    fun toVisualPageSize(cropBox: PdfRect, rotation: Int): PageSizePt {
        val rot = normalizeRotation(rotation)
        return if (rot == 90 || rot == 270) {
            PageSizePt(
                visualWidthPt = cropBox.height,
                visualHeightPt = cropBox.width,
                rotation = rot
            )
        } else {
            PageSizePt(
                visualWidthPt = cropBox.width,
                visualHeightPt = cropBox.height,
                rotation = rot
            )
        }
    }

    fun pdfPointToNormalized(
        pdfX: Float,
        pdfY: Float,
        cropBox: PdfRect,
        rotation: Int
    ): Pair<Float, Float> {
        val w = cropBox.width.takeIf { it > 0f } ?: 1f
        val h = cropBox.height.takeIf { it > 0f } ?: 1f
        val u = (pdfX - cropBox.left) / w
        val v = (cropBox.top - pdfY) / h

        return when (normalizeRotation(rotation)) {
            90 -> (1f - v) to u
            180 -> (1f - u) to (1f - v)
            270 -> v to (1f - u)
            else -> u to v
        }
    }

    fun pdfRectToNormalized(
        pdfRect: PdfRect,
        cropBox: PdfRect,
        rotation: Int
    ): NormRect {
        val corners = listOf(
            pdfPointToNormalized(pdfRect.left, pdfRect.bottom, cropBox, rotation),
            pdfPointToNormalized(pdfRect.left, pdfRect.top, cropBox, rotation),
            pdfPointToNormalized(pdfRect.right, pdfRect.bottom, cropBox, rotation),
            pdfPointToNormalized(pdfRect.right, pdfRect.top, cropBox, rotation)
        )
        val minX = corners.minOf { it.first }.coerceIn(0f, 1f)
        val maxX = corners.maxOf { it.first }.coerceIn(0f, 1f)
        val minY = corners.minOf { it.second }.coerceIn(0f, 1f)
        val maxY = corners.maxOf { it.second }.coerceIn(0f, 1f)
        return NormRect(left = minX, top = minY, right = maxX, bottom = maxY)
    }

    fun normalizedPointToPdf(
        normX: Float,
        normY: Float,
        cropBox: PdfRect,
        rotation: Int
    ): Pair<Float, Float> {
        val (u, v) = when (normalizeRotation(rotation)) {
            90 -> normY to (1f - normX)
            180 -> (1f - normX) to (1f - normY)
            270 -> (1f - normY) to normX
            else -> normX to normY
        }
        val pdfX = cropBox.left + u * cropBox.width
        val pdfY = cropBox.top - v * cropBox.height
        return pdfX to pdfY
    }
}
