package app.pdfaudio

import android.app.Application
import android.content.Context
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import app.pdfaudio.audio.BatchExportWorker
import app.pdfaudio.audio.GenerationWorker
import app.pdfaudio.tts.resolveEngine

class PdfAudioApp : Application(), Configuration.Provider {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? =
                when (workerClassName) {
                    GenerationWorker::class.java.name -> GenerationWorker(appContext, workerParameters, container.db.chunkDao()) { voice, _ ->
                        resolveEngine(voice, container.engines, container.systemTts)
                    }
                    BatchExportWorker::class.java.name -> BatchExportWorker(appContext, workerParameters) { container.exportDocument(it) }
                    else -> null
                }
        }).build()
}
