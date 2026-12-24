package com.simplepdf.editor.ui.viewer

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.simplepdf.editor.data.pdf.PdfTextWriter
import com.simplepdf.editor.domain.model.EditableTextLine
import com.simplepdf.editor.domain.model.PageSizePt
import com.simplepdf.editor.domain.model.SearchMatch
import com.simplepdf.editor.domain.model.TextEditPatch

@Composable
fun PdfPageItem(
    pageIndex: Int,
    pageSize: PageSizePt,
    renderGeneration: Int,
    lines: List<EditableTextLine>,
    patches: Map<String, TextEditPatch>,
    searchMatches: List<SearchMatch>,
    activeSearchLineId: String?,
    isEditMode: Boolean,
    renderPage: suspend (Int, Int) -> Bitmap?,
    onLineTapped: (EditableTextLine, Bitmap?) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val nanumTypeface = remember(context) {
        runCatching { Typeface.createFromAsset(context.assets, PdfTextWriter.FONT_ASSET_PATH) }
            .getOrDefault(Typeface.SANS_SERIF)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shadowElevation = 2.dp,
        color = Color.White
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(pageSize.aspectRatio)
                .background(Color.White)
        ) {
            val widthPx = with(density) { maxWidth.toPx().toInt().coerceAtLeast(360) }
            // Render at ~1.5x viewport width for crisp zoom without triggering OOM
            val targetRenderWidth = (widthPx * 1.5f).toInt().coerceIn(720, 1600)

            var bitmap by remember(pageIndex, renderGeneration) { mutableStateOf<Bitmap?>(null) }

            LaunchedEffect(pageIndex, renderGeneration, targetRenderWidth) {
                bitmap = renderPage(pageIndex, targetRenderWidth)
            }

            val currentBitmap = bitmap
            if (currentBitmap == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                Image(
                    bitmap = currentBitmap.asImageBitmap(),
                    contentDescription = "${pageIndex + 1}페이지",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Interactive overlay for search highlights, edit-mode outlines, and live edit preview
            val tapModifier = if (isEditMode && lines.isNotEmpty()) {
                Modifier.pointerInput(lines, currentBitmap) {
                    detectTapGestures { offset ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val normX = offset.x / w
                        val normY = offset.y / h

                        // Hit test with generous touch padding for phone fingers
                        val hit = lines.firstOrNull { line ->
                            line.normalizedBounds.contains(normX, normY, padX = 0.015f, padY = 0.012f)
                        } ?: lines.minByOrNull { line ->
                            val cx = (line.normalizedBounds.left + line.normalizedBounds.right) / 2f
                            val cy = (line.normalizedBounds.top + line.normalizedBounds.bottom) / 2f
                            val dx = (normX - cx)
                            val dy = (normY - cy) * 2.5f
                            dx * dx + dy * dy
                        }?.takeIf { candidate ->
                            val cy = (candidate.normalizedBounds.top + candidate.normalizedBounds.bottom) / 2f
                            kotlin.math.abs(normY - cy) < 0.035f
                        }

                        if (hit != null) {
                            onLineTapped(hit, currentBitmap)
                        }
                    }
                }
            } else {
                Modifier
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .then(tapModifier)
            ) {
                val cw = size.width
                val ch = size.height
                val ptToPx = if (pageSize.visualWidthPt > 0f) cw / pageSize.visualWidthPt else 1f
                val dashedStroke = Stroke(
                    width = 1.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                )

                // 1. Live preview of patched/deleted lines
                for (line in lines) {
                    val patch = patches[line.id] ?: continue
                    val b = line.normalizedBounds
                    val padPx = (line.fontSizePt * ptToPx * 0.14f).coerceIn(1.5f, 6f)
                    val rectLeft = (b.left * cw - padPx).coerceAtLeast(0f)
                    val rectTop = (b.top * ch - padPx).coerceAtLeast(0f)
                    val rectWidth = (b.width * cw + padPx * 2f).coerceAtMost(cw - rectLeft)
                    val rectHeight = (b.height * ch + padPx * 2f).coerceAtMost(ch - rectTop)

                    drawRect(
                        color = Color(patch.bgColorArgb),
                        topLeft = Offset(rectLeft, rectTop),
                        size = Size(rectWidth, rectHeight)
                    )

                    if (!patch.isDeleted && patch.newText.isNotBlank()) {
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            typeface = nanumTypeface
                            color = patch.textColorArgb
                            textSize = (patch.fontSizePt * ptToPx).coerceIn(8f, 180f)
                        }
                        val maxPx = (line.maxAvailableWidthPt * ptToPx).coerceAtLeast(rectWidth)
                        val measured = paint.measureText(patch.newText)
                        if (measured > maxPx && measured > 0f) {
                            paint.textSize = (paint.textSize * (maxPx / measured)).coerceAtLeast(8f)
                        }
                        val baselineY = b.bottom * ch - (b.height * ch * 0.18f)
                        drawContext.canvas.nativeCanvas.drawText(
                            patch.newText,
                            b.left * cw,
                            baselineY,
                            paint
                        )
                    }
                }

                // 2. Search match highlights
                for (match in searchMatches) {
                    val b = match.normalizedBounds
                    val isCurrent = match.lineId == activeSearchLineId
                    drawRect(
                        color = if (isCurrent) Color(0x88FF9800) else Color(0x66FFEB3B),
                        topLeft = Offset(b.left * cw, b.top * ch),
                        size = Size(b.width * cw, b.height * ch)
                    )
                    if (isCurrent) {
                        drawRect(
                            color = Color(0xFFE65100),
                            topLeft = Offset(b.left * cw, b.top * ch),
                            size = Size(b.width * cw, b.height * ch),
                            style = Stroke(width = 3f)
                        )
                    }
                }

                // 3. Edit-mode line bounding boxes
                if (isEditMode) {
                    for (line in lines) {
                        val b = line.normalizedBounds
                        val isEdited = patches.containsKey(line.id)
                        val strokeColor = if (isEdited) Color(0xFF1A56DB) else Color(0x702563EB)
                        drawRect(
                            color = strokeColor,
                            topLeft = Offset(b.left * cw, b.top * ch),
                            size = Size(b.width * cw, b.height * ch),
                            style = if (isEdited) Stroke(width = 2.5f) else dashedStroke
                        )
                    }
                }
            }
        }
    }
}
