package app.pdfaudio.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.pdfaudio.PdfAudioApp
import app.pdfaudio.ui.theme.PdfAudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PdfAudioApp).container
        setContent { PdfAudioTheme { AppNav(container) } }
    }
}
