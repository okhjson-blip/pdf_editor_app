package com.simplepdf.editor

import android.app.Application
import com.simplepdf.editor.data.pdf.PdfSessionManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class PdfEditorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        // Clean up any leftover decrypted/temporary PDF files from previous runs
        PdfSessionManager.cleanupStaleSessions(cacheDir)
    }
}
