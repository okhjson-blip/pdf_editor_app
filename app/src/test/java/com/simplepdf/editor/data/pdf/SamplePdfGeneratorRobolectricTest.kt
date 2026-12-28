package com.simplepdf.editor.data.pdf

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.simplepdf.editor.data.storage.SafFileHelper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SamplePdfGeneratorRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
    }

    @Test
    fun samplePdfContainsEditableKoreanLinesAndIsExcludedFromRecentFiles() = runTest {
        val result = SamplePdfGenerator.createSamplePdf(context)
        assertTrue("Sample PDF generation failed: ${result.exceptionOrNull()}", result.isSuccess)

        val sampleFile = result.getOrThrow()
        assertTrue(sampleFile.exists())
        assertTrue("Sample PDF should be non-empty", sampleFile.length() > 0L)

        val extractor = PdfTextExtractor(sampleFile)
        val lines = extractor.extractPageLines(0)
        assertEquals("Expected 6 editable sample lines, got ${lines.map { it.text }}", 6, lines.size)
        assertTrue(lines.first().text.contains("간편 PDF 편집기 체험 문서"))

        assertFalse(
            "Sample PDF inside cacheDir must not be treated as persistable recent file",
            SafFileHelper.hasPersistableReadPermission(context, Uri.fromFile(sampleFile))
        )
    }
}
