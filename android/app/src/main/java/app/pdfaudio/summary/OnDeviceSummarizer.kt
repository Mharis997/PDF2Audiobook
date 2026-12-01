package app.pdfaudio.summary

import android.content.Context
import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.lang.estimateTokens
import app.pdfaudio.util.awaitFuture
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.summarization.Summarization
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.SummarizerOptions

/** Gemini Nano via ML Kit (verified 2026-12: EN/JA/KO, input < 4,000 tokens and > 400 chars, 1–3 bullets out). */
fun onDeviceEligible(text: String, length: SummaryLength, lang: AppLanguage?): Boolean =
    length == SummaryLength.SHORT && (lang == AppLanguage.EN || lang == AppLanguage.JA) &&
        text.length > 400 && estimateTokens(text) < 4000

/** The model returns bullets; the listener hears plain sentences. */
fun bulletsToProse(bullets: String): String = bullets.lines()
    .map { it.trim().trimStart('*', '•', '-', '·').trim() }
    .filter { it.isNotEmpty() }
    .joinToString(" ") { if (it.last() in ".!?。！？") it else "$it." }

interface OnDeviceModel {
    suspend fun available(lang: AppLanguage): Boolean
    suspend fun summarize(text: String, lang: AppLanguage): String
}

class MlKitOnDeviceModel(private val context: Context) : OnDeviceModel {
    private fun client(lang: AppLanguage) = Summarization.getClient(
        SummarizerOptions.builder(context)
            .setInputType(SummarizerOptions.InputType.ARTICLE)
            .setOutputType(SummarizerOptions.OutputType.THREE_BULLETS)
            .setLanguage(if (lang == AppLanguage.JA) SummarizerOptions.Language.JAPANESE else SummarizerOptions.Language.ENGLISH)
            .build()
    )

    override suspend fun available(lang: AppLanguage): Boolean {
        val c = client(lang)
        return try { c.checkFeatureStatus().awaitFuture() != FeatureStatus.UNAVAILABLE } finally { c.close() }
    }

    override suspend fun summarize(text: String, lang: AppLanguage): String {
        val c = client(lang)
        try {
            if (c.checkFeatureStatus().awaitFuture() == FeatureStatus.DOWNLOADABLE) {
                c.downloadFeature(object : DownloadCallback {
                    override fun onDownloadStarted(bytesToDownload: Long) {}
                    override fun onDownloadProgress(totalBytesDownloaded: Long) {}
                    override fun onDownloadCompleted() {}
                    override fun onDownloadFailed(e: GenAiException) {}
                }).awaitFuture()
            }
            return bulletsToProse(c.runInference(SummarizationRequest.builder(text).build()).awaitFuture().summary)
        } finally {
            c.close()
        }
    }
}
