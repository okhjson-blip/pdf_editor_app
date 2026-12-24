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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.simplepdf.editor.ui.home.HomeScreen
import com.simplepdf.editor.ui.home.HomeViewModel
import com.simplepdf.editor.ui.theme.SimplePdfTheme
import com.simplepdf.editor.ui.viewer.ViewerScreen
import com.simplepdf.editor.ui.viewer.ViewerViewModel

class MainActivity : ComponentActivity() {

    private var openedPdfUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            SimplePdfTheme {
                val activeUri = openedPdfUri
                if (activeUri == null) {
                    val homeViewModel: HomeViewModel = viewModel()
                    HomeScreen(
                        viewModel = homeViewModel,
                        onOpenPdfUri = { uri -> openedPdfUri = uri }
                    )
                } else {
                    val viewerViewModel: ViewerViewModel = viewModel()
                    ViewerScreen(
                        pdfUri = activeUri,
                        viewModel = viewerViewModel,
                        onNavigateBack = { openedPdfUri = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val dataUri = intent.data
            if (dataUri != null) {
                openedPdfUri = dataUri
            }
        }
    }
}
