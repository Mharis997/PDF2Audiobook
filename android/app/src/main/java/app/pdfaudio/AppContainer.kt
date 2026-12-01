package app.pdfaudio

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import app.pdfaudio.audio.Exporter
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
}
