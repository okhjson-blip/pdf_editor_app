package com.simplepdf.editor.data.pdf

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.simplepdf.editor.data.storage.SafFileHelper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfSessionManagerRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        PdfSessionManager.cleanupStaleSessions(context.cacheDir)
    }

    @Test
    fun openUriReturnsErrorAndCleansSessionDirWhenUriIsUnreadable() = runTest {
        val manager = PdfSessionManager(context)
        val missingFileUri = Uri.fromFile(File(context.cacheDir, "does_not_exist.pdf"))

        val result = manager.openUri(missingFileUri)
        assertTrue("Expected SessionOpenResult.Error, got $result", result is SessionOpenResult.Error)

        val sessionsDir = File(context.cacheDir, "pdf_sessions")
        val leftovers = sessionsDir.listFiles().orEmpty()
        assertTrue("Expected empty pdf_sessions dir, found ${leftovers.toList()}", leftovers.isEmpty())
    }

    @Test
    fun openUriCleansSessionDirWhenContentUriIsUnavailable() = runTest {
        val manager = PdfSessionManager(context)
        val contentUri = Uri.parse("content://com.example.revoked/document/42")

        val result = manager.openUri(contentUri)
        assertTrue("Expected SessionOpenResult.Error, got $result", result is SessionOpenResult.Error)

        val sessionsDir = File(context.cacheDir, "pdf_sessions")
        assertTrue(sessionsDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun suggestCopyFileNameStripsLowerAndUpperCasePdfSuffix() {
        assertEquals("보고서_편집.pdf", SafFileHelper.suggestCopyFileName("보고서.pdf"))
        assertEquals("계약서_편집.pdf", SafFileHelper.suggestCopyFileName("계약서.PDF"))
        assertEquals("memo_편집.pdf", SafFileHelper.suggestCopyFileName("memo"))
    }
}
