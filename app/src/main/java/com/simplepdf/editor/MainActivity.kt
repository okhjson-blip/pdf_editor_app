package com.simplepdf.editor

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.simplepdf.editor.data.storage.SafFileHelper
import com.simplepdf.editor.ui.home.HomeScreen
import com.simplepdf.editor.ui.home.HomeViewModel
import com.simplepdf.editor.ui.theme.SimplePdfTheme
import com.simplepdf.editor.ui.viewer.ViewerScreen
import com.simplepdf.editor.ui.viewer.ViewerViewModel

class MainActivity : ComponentActivity() {

    private var openedPdfUri by mutableStateOf<Uri?>(null)
    private var autoEnableEditOnOpen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openedPdfUri = savedInstanceState?.getString(KEY_OPENED_PDF_URI)?.let(Uri::parse)
        autoEnableEditOnOpen = savedInstanceState?.getBoolean(KEY_AUTO_EDIT, false) ?: false
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            SimplePdfTheme {
                val activeUri = openedPdfUri
                if (activeUri == null) {
                    val homeViewModel: HomeViewModel = viewModel()
                    HomeScreen(
                        viewModel = homeViewModel,
                        onOpenPdfUri = { uri, autoEdit ->
                            autoEnableEditOnOpen = autoEdit
                            openedPdfUri = uri
                        }
                    )
                } else {
                    val viewerViewModel: ViewerViewModel = viewModel()
                    ViewerScreen(
                        pdfUri = activeUri,
                        viewModel = viewerViewModel,
                        autoEnableEditMode = autoEnableEditOnOpen,
                        onNavigateBack = {
                            viewerViewModel.closeDocument()
                            autoEnableEditOnOpen = false
                            openedPdfUri = null
                        }
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        openedPdfUri?.toString()?.let { outState.putString(KEY_OPENED_PDF_URI, it) }
        outState.putBoolean(KEY_AUTO_EDIT, autoEnableEditOnOpen)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val dataUri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
        if (dataUri != null) {
            SafFileHelper.takePersistableReadPermission(this, dataUri)
            autoEnableEditOnOpen = false
            openedPdfUri = dataUri
        }
    }

    companion object {
        private const val KEY_OPENED_PDF_URI = "opened_pdf_uri"
        private const val KEY_AUTO_EDIT = "auto_enable_edit"
    }
}
