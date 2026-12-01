package app.pdfaudio

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import app.pdfaudio.audio.Exporter
import app.pdfaudio.audio.enqueueGeneration
import app.pdfaudio.lang.MlKitLanguageDetector
import app.pdfaudio.ocr.MlKitOcrEngine
import app.pdfaudio.pdf.DocumentReader
import app.pdfaudio.pdf.PageRasterizer
import app.pdfaudio.summary.CloudSummarizer
import app.pdfaudio.summary.MlKitOnDeviceModel
import app.pdfaudio.summary.SummaryRouter
import app.pdfaudio.summary.firebaseCall
import app.pdfaudio.ui.document.DocumentViewModel
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import app.pdfaudio.data.AppDatabase
import app.pdfaudio.data.DocumentRepository
import app.pdfaudio.data.SettingsStore
import app.pdfaudio.pdf.PdfTextExtractor
import app.pdfaudio.player.PlayerController
import app.pdfaudio.tts.EngineSelector
import app.pdfaudio.tts.KokoroEngine
import app.pdfaudio.tts.SystemTtsEngine
import app.pdfaudio.tts.VoicePackManager
import app.pdfaudio.tts.kokoroBenchmark

private val Context.settingsDataStore by preferencesDataStore("settings")

/** Manual dependency graph. Everything is lazy so app start stays cheap. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val db by lazy { Room.databaseBuilder(appContext, AppDatabase::class.java, "pdfaudio.db").build() }
    val settings by lazy { SettingsStore(appContext.settingsDataStore) }
    val extractor by lazy { PdfTextExtractor(appContext) }
    val documents by lazy { DocumentRepository(appContext, db.documentDao(), extractor) }
    val voicePack by lazy { VoicePackManager(appContext) }
    val systemTts by lazy { SystemTtsEngine(appContext) }
    val engines by lazy {
        EngineSelector(voicePack.state, systemTts, ::KokoroEngine, { kokoroBenchmark(it, appContext.cacheDir) }, settings)
    }
    val player by lazy { PlayerController(appContext, db.chunkDao(), settings) }
    val exporter by lazy { Exporter(appContext, db.chunkDao()) }
    val summarizer by lazy {
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        SummaryRouter(
            onDevice = MlKitOnDeviceModel(appContext),
            cloud = CloudSummarizer { firebaseCall(appContext, "summarize", it) },
            summaries = db.summaryDao(),
            consent = { settings.cloudConsent.first() },
            isOnline = { cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true },
        )
    }
    val reader by lazy { DocumentReader(extractor, PageRasterizer(appContext)::render, MlKitOcrEngine(), MlKitLanguageDetector()) }

    fun documentViewModel(docId: String) = DocumentViewModel(
        docId = docId,
        docs = db.documentDao(),
        read = { uri, range, pw, strip, progress -> withContext(Dispatchers.Default) { reader.read(uri, range, pw, strip, progress) } },
        countPages = extractor::pageCount,
        engineFor = { withContext(Dispatchers.Default) { engines.engineFor(it) } },
        settings = settings,
        textDir = File(appContext.filesDir, "text"),
        enqueue = { id, file, voice, lang -> enqueueGeneration(appContext, id, file, voice, lang) },
        play = player::play,
        export = { id, title -> exporter.export(id, title, settings.speed.first(), settings.pitch.first()) {} },
    )
}
