package com.simplepdf.editor.data.pdf

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.simplepdf.editor.domain.model.TextEditPatch
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfRoundTripRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
    }

    private fun createSampleKoreanPdf(target: File, password: String? = null) {
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val font = context.assets.open(PdfTextWriter.FONT_ASSET_PATH).use { stream ->
                PDType0Font.load(doc, stream, true)
            }
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(font, 14f)
                cs.newLineAtOffset(72f, 750f)
                cs.showText("안녕하세요 테스트 문서입니다")
                cs.endText()

                cs.beginText()
                cs.setFont(font, 12f)
                cs.newLineAtOffset(72f, 720f)
                cs.showText("두번째 줄 금액 10000원")
                cs.endText()
            }
            if (password != null) {
                val policy = StandardProtectionPolicy(password, password, AccessPermission())
                policy.encryptionKeyLength = 128
                doc.protect(policy)
            }
            doc.save(target)
        }
    }

    @Test
    fun extractEditAndSaveKoreanPdfRoundTrip() = runTest {
        val tempDir = File(context.cacheDir, "roundtrip_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val sourcePdf = File(tempDir, "sample.pdf")
        val outputPdf = File(tempDir, "edited.pdf")
        createSampleKoreanPdf(sourcePdf)

        val extractor = PdfTextExtractor(sourcePdf)
        val lines = extractor.extractPageLines(0)
        assertEquals(2, lines.size)
        assertTrue(lines[0].text.contains("안녕하세요"))
        assertTrue(lines[1].text.contains("10000원"))

        val patch = TextEditPatch(
            lineId = lines[1].id,
            pageIndex = 0,
            originalLine = lines[1],
            newText = "두번째 줄 금액 25000원 수정완료",
            isDeleted = false,
            fontSizePt = 12f,
            textColorArgb = 0xFF1D4ED8.toInt(),
            bgColorArgb = 0xFFFFFFFF.toInt()
        )

        val writer = PdfTextWriter(context)
        val result = writer.writePatchedPdf(sourcePdf, outputPdf, listOf(patch))
        assertTrue("writePatchedPdf failed: ${result.exceptionOrNull()}", result.isSuccess)
        assertTrue(outputPdf.exists())
        // Subset embedding keeps edited Korean PDF tiny (well under 500KB)
        assertTrue("Output PDF unexpectedly bloated: ${outputPdf.length()} bytes", outputPdf.length() < 500_000L)

        PDDocument.load(outputPdf).use { reloaded ->
            assertEquals(1, reloaded.numberOfPages)
            val fullText = PDFTextStripper().getText(reloaded)
            assertTrue("Expected untouched line 1, got:\n$fullText", fullText.contains("안녕하세요 테스트 문서입니다"))
            assertTrue("Expected updated Korean text in saved PDF, got:\n$fullText", fullText.contains("두번째 줄 금액 25000원 수정완료"))
            assertFalse("Expected old text to be cleanly redacted without ghost text, got:\n$fullText", fullText.contains("10000원"))
        }
    }

    @Test
    fun encryptedPdfCanBeUnlockedAndDecryptedToWorkingFile() = runTest {
        val tempDir = File(context.cacheDir, "encrypted_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val lockedPdf = File(tempDir, "locked.pdf")
        val unlockedPdf = File(tempDir, "unlocked.pdf")
        createSampleKoreanPdf(lockedPdf, password = "secret123")

        PDDocument.load(lockedPdf, "secret123").use { doc ->
            assertTrue(doc.isEncrypted)
            doc.isAllSecurityToBeRemoved = true
            doc.save(unlockedPdf)
        }

        PDDocument.load(unlockedPdf).use { plain ->
            assertFalse(plain.isEncrypted)
            val text = PDFTextStripper().getText(plain)
            assertTrue(text.contains("안녕하세요"))
        }
    }
}
