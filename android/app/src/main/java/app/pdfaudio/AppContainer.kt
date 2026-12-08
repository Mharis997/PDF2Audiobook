package app.pdfaudio

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import app.pdfaudio.audio.Exporter
import android.net.Uri
import app.pdfaudio.audio.GenerationWorker
import app.pdfaudio.audio.DocumentJob
import app.pdfaudio.audio.enqueueDocumentJob
import androidx.work.WorkManager
import app.pdfaudio.audio.enqueueGeneration
import app.pdfaudio.audio.generateChunks
import app.pdfaudio.billing.BillingRepository
import app.pdfaudio.billing.PRO_PRODUCT_ID
import app.pdfaudio.data.jobId
import app.pdfaudio.data.textFileFor
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.tts.Voice
import app.pdfaudio.tts.resolveEngine
import app.pdfaudio.ui.summary.SummaryInput
import app.pdfaudio.ui.summary.SummaryViewModel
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
    val documents by lazy { DocumentRepository(appContext, db.documentDao(), extractor, db.chunkDao()) }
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

    private val textDir get() = File(appContext.filesDir, "text")

    val billing by lazy {
        BillingRepository(appContext) { token ->
            (firebaseCall(appContext, "verifyPurchase", mapOf("purchaseToken" to token, "productId" to PRO_PRODUCT_ID)) as? Map<*, *>)?.get("pro") == true
        }
    }

    /** The user's saved voice for [lang], else the first voice offered (never loads the model). */
    suspend fun defaultVoice(lang: AppLanguage?): Voice? {
        lang?.let { settings.voiceFor(it).first() }?.let { GenerationWorker.voiceFromId(it, lang) }?.let { return it }
        return engines.preview(lang).first.firstOrNull()
    }

    fun startBatchExport(docIds: List<String>) = docIds.forEach { id ->
        enqueueDocumentJob(appContext, DocumentJob(id, 0..Int.MAX_VALUE, voiceId = null, password = null, export = true, title = "PDF"))
    }

    /** Background document job: read (cached) → voice → generate → optional export. */
    suspend fun runDocumentJob(job: DocumentJob, progress: suspend (String, Int, Int) -> Unit) {
        val doc = db.documentDao().get(job.docId) ?: error("Document not found")
        val range = job.range.first..minOf(job.range.last, maxOf(0, doc.pageCount - 1))
        val strip = settings.stripHeaders.first()
        val textFile = textFileFor(textDir, job.docId, range, strip)
        var lang = doc.language?.let(AppLanguage::fromTag)
        if (!textFile.exists()) {
            val result = withContext(Dispatchers.Default) {
                reader.read(Uri.parse(doc.uri), range, job.password, strip) { /* page progress below */ }
            }
            withContext(Dispatchers.IO) { textDir.mkdirs(); textFile.writeText(result.text) }
            db.documentDao().setLanguage(job.docId, result.language?.tag)
            lang = result.language ?: lang
        }
        val voice = job.voiceId?.let { GenerationWorker.voiceFromId(it, lang) } ?: defaultVoice(lang) ?: error("No voice available")
        val chunkJob = jobId(job.docId, voice.id, range)
        generateChunks(appContext, db.chunkDao(), chunkJob, textFile, voice, lang, { v, _ -> resolveEngine(v, engines, systemTts) }) { done, total ->
            progress("Creating audio: ${doc.title}", done, total)
        }?.let { error(it) }
        if (job.export) {
            progress("Saving ${doc.title}", 0, 1)
            exporter.export(chunkJob, doc.title, settings.speed.first(), settings.pitch.first()) {}
        }
    }

    fun summaryViewModel(docId: String, range: IntRange) = SummaryViewModel(
        docId = docId,
        loadInput = {
            withContext(Dispatchers.IO) {
                val doc = db.documentDao().get(docId) ?: return@withContext null
                val file = textFileFor(textDir, docId, range, settings.stripHeaders.first())
                if (file.exists()) SummaryInput(doc.title, file.readText(), doc.language?.let(AppLanguage::fromTag)) else null
            }
        },
        summarizer = summarizer,
        settings = settings,
        voiceFor = ::defaultVoice,
        textDir = textDir,
        enqueue = { id, file, voice, lang -> enqueueGeneration(appContext, id, file, voice, lang) },
        play = player::play,
        report = { id, reason -> firebaseCall(appContext, "reportSummary", mapOf("summaryId" to id, "reason" to reason)) },
    )

    fun documentViewModel(docId: String) = DocumentViewModel(
        docId = docId,
        docs = db.documentDao(),
        read = { uri, range, pw, strip, progress -> withContext(Dispatchers.Default) { reader.read(uri, range, pw, strip, progress) } },
        countPages = extractor::pageCount,
        voicesFor = { engines.preview(it) },
        settings = settings,
        textDir = textDir,
        enqueue = { enqueueDocumentJob(appContext, it) },
        play = player::play,
        deleteDoc = { documents.delete(docId, textDir) { job -> WorkManager.getInstance(appContext).cancelUniqueWork(job) } },
    )
}
