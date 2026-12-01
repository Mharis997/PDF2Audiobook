package app.pdfaudio.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import app.pdfaudio.ui.theme.PdfAudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PdfAudioTheme {
                // Replaced by navigation in the screens task.
                Scaffold { padding -> Text("PDF Audio", Modifier.padding(padding)) }
            }
        }
    }
}
