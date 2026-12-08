package app.pdfaudio.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import app.pdfaudio.PdfAudioApp
import kotlinx.coroutines.launch
import app.pdfaudio.ui.theme.PdfAudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PdfAudioApp).container
        setContent { PdfAudioTheme { AppNav(container) } }
        lifecycleScope.launch { runCatching { container.billing.restore() } }
    }
}
