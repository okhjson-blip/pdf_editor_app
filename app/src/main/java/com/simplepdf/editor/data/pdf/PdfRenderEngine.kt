package com.simplepdf.editor.data.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.simplepdf.editor.domain.model.EditableTextLine
import com.simplepdf.editor.domain.model.NormRect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Thread-safe wrapper around Android's native [PdfRenderer] with a memory-bounded [LruCache].
 * Serializes all openPage/render/close calls via a [Mutex] to prevent IllegalStateException.
 */
class PdfRenderEngine(
    pdfFile: File
) {
    private val mutex = Mutex()
    private val fileDescriptor: ParcelFileDescriptor =
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer: PdfRenderer = PdfRenderer(fileDescriptor)

    @Volatile
    private var closed = false

    val pageCount: Int get() = renderer.pageCount

    private val bitmapCache: LruCache<String, Bitmap> = run {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        val cacheKb = (maxKb / 6).coerceIn(16 * 1024, 96 * 1024)
        object : LruCache<String, Bitmap>(cacheKb) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (closed || pageIndex !in 0 until pageCount) return@withContext null
        val safeWidth = targetWidthPx.coerceIn(320, MAX_RENDER_WIDTH_PX)
        val cacheKey = "$pageIndex:$safeWidth"

        bitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        mutex.withLock {
            if (closed) return@withLock null
            bitmapCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return@withLock cached
            }

            renderer.openPage(pageIndex).use { page ->
                val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
                val targetHeight = (safeWidth * aspect).roundToInt().coerceIn(320, MAX_RENDER_HEIGHT_PX)
                val bitmap = Bitmap.createBitmap(safeWidth, targetHeight, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmapCache.put(cacheKey, bitmap)
                bitmap
            }
        }
    }

    /**
     * Estimates the actual background color (around border) and foreground text color (contrasting pixels)
     * of a text line directly from the rendered page bitmap.
     */
    fun sampleLineColors(bitmap: Bitmap, bounds: NormRect): Pair<Int, Int> {
        if (bitmap.isRecycled || bitmap.width < 4 || bitmap.height < 4) {
            return EditableTextLine.DEFAULT_TEXT_COLOR to EditableTextLine.DEFAULT_BG_COLOR
        }

        val left = (bounds.left * bitmap.width).roundToInt().coerceIn(0, bitmap.width - 1)
        val right = (bounds.right * bitmap.width).roundToInt().coerceIn(left, bitmap.width - 1)
        val top = (bounds.top * bitmap.height).roundToInt().coerceIn(0, bitmap.height - 1)
        val bottom = (bounds.bottom * bitmap.height).roundToInt().coerceIn(top, bitmap.height - 1)

        // 1) Sample border pixels 2px outside the box for background color
        val bgSamples = mutableListOf<Int>()
        val stepX = ((right - left) / 12).coerceAtLeast(1)
        val yAbove = (top - 2).coerceAtLeast(0)
        val yBelow = (bottom + 2).coerceAtMost(bitmap.height - 1)
        var x = left
        while (x <= right) {
            bgSamples.add(bitmap.getPixel(x, yAbove))
            bgSamples.add(bitmap.getPixel(x, yBelow))
            x += stepX
        }
        val bgColor = dominantQuantizedColor(bgSamples) ?: EditableTextLine.DEFAULT_BG_COLOR

        // 2) Sample interior pixels with highest contrast from background for text color
        val fgSamples = mutableListOf<Int>()
        val innerStepX = ((right - left) / 28).coerceAtLeast(1)
        val innerStepY = ((bottom - top) / 8).coerceAtLeast(1)
        var py = top
        while (py <= bottom) {
            var px = left
            while (px <= right) {
                val pixel = bitmap.getPixel(px, py)
                if (colorDistance(pixel, bgColor) > 70) {
                    fgSamples.add(pixel)
                }
                px += innerStepX
            }
            py += innerStepY
        }
        val textColor = dominantQuantizedColor(fgSamples) ?: EditableTextLine.DEFAULT_TEXT_COLOR
        return textColor to bgColor
    }

    suspend fun close() {
        mutex.withLock {
            if (closed) return@withLock
            closed = true
            bitmapCache.evictAll()
            runCatching { renderer.close() }
            runCatching { fileDescriptor.close() }
        }
    }

    fun closeAsync(scope: CoroutineScope) {
        scope.launch {
            close()
        }
    }

    private fun dominantQuantizedColor(pixels: List<Int>): Int? {
        if (pixels.isEmpty()) return null
        val buckets = HashMap<Int, MutableList<Int>>()
        for (p in pixels) {
            val r = Color.red(p) and 0xF0
            val g = Color.green(p) and 0xF0
            val b = Color.blue(p) and 0xF0
            val key = (r shl 16) or (g shl 8) or b
            buckets.getOrPut(key) { mutableListOf() }.add(p)
        }
        val best = buckets.maxByOrNull { it.value.size }?.value ?: return null
        val avgR = best.map { Color.red(it) }.average().roundToInt().coerceIn(0, 255)
        val avgG = best.map { Color.green(it) }.average().roundToInt().coerceIn(0, 255)
        val avgB = best.map { Color.blue(it) }.average().roundToInt().coerceIn(0, 255)
        return Color.argb(255, avgR, avgG, avgB)
    }

    private fun colorDistance(c1: Int, c2: Int): Int {
        return abs(Color.red(c1) - Color.red(c2)) +
            abs(Color.green(c1) - Color.green(c2)) +
            abs(Color.blue(c1) - Color.blue(c2))
    }

    companion object {
        private const val MAX_RENDER_WIDTH_PX = 1800
        private const val MAX_RENDER_HEIGHT_PX = 3200
    }
}
