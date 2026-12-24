package com.simplepdf.editor.domain.model

import kotlinx.serialization.Serializable

/**
 * Raw PDF user-space rectangle in points (bottom-left origin).
 */
data class PdfRect(
    val left: Float,
    val bottom: Float,
    val right: Float,
    val top: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (top - bottom).coerceAtLeast(0f)
}

/**
 * Visual page-space normalized rectangle (0f..1f, top-left origin).
 */
data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    fun contains(normX: Float, normY: Float, padX: Float = 0f, padY: Float = 0f): Boolean {
        return normX in (left - padX)..(right + padX) &&
            normY in (top - padY)..(bottom + padY)
    }
}

/**
 * Visual page dimensions in points (already swapped when page rotation is 90 or 270).
 */
data class PageSizePt(
    val visualWidthPt: Float,
    val visualHeightPt: Float,
    val rotation: Int
) {
    val aspectRatio: Float
        get() = if (visualHeightPt > 0f) visualWidthPt / visualHeightPt else 0.707f
}

/**
 * A single editable line of text extracted from a PDF page.
 */
data class EditableTextLine(
    val id: String,
    val pageIndex: Int,
    val text: String,
    val pdfBounds: PdfRect,
    val normalizedBounds: NormRect,
    val baselinePdfX: Float,
    val baselinePdfY: Float,
    val textAngleRad: Float,
    val fontSizePt: Float,
    val maxAvailableWidthPt: Float,
    val estimatedTextColorArgb: Int = DEFAULT_TEXT_COLOR,
    val estimatedBgColorArgb: Int = DEFAULT_BG_COLOR
) {
    companion object {
        const val DEFAULT_TEXT_COLOR: Int = 0xFF1A1A1A.toInt()
        const val DEFAULT_BG_COLOR: Int = 0xFFFFFFFF.toInt()
    }
}

/**
 * Non-destructive edit patch applied on top of an [EditableTextLine].
 */
data class TextEditPatch(
    val lineId: String,
    val pageIndex: Int,
    val originalLine: EditableTextLine,
    val newText: String,
    val isDeleted: Boolean = false,
    val fontSizePt: Float = originalLine.fontSizePt,
    val textColorArgb: Int = originalLine.estimatedTextColorArgb,
    val bgColorArgb: Int = originalLine.estimatedBgColorArgb
)

/**
 * Search result referencing a matched text line on a specific page.
 */
data class SearchMatch(
    val pageIndex: Int,
    val lineId: String,
    val normalizedBounds: NormRect,
    val previewText: String
)

/**
 * Metadata for an opened PDF session.
 */
data class PdfDocumentInfo(
    val sourceUri: String,
    val displayName: String,
    val pageCount: Int,
    val isEncrypted: Boolean,
    val canOverwriteOriginal: Boolean,
    val pageSizes: List<PageSizePt>
)

@Serializable
data class RecentFileItem(
    val uriString: String,
    val displayName: String,
    val lastOpenedEpochMs: Long,
    val pageCount: Int
)
