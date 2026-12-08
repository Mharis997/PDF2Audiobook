package app.pdfaudio.summary

import app.pdfaudio.data.daos.SummaryDao
import app.pdfaudio.data.entities.SummaryEntity
import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.data.entities.SummarySource
import app.pdfaudio.lang.AppLanguage
import kotlinx.coroutines.CancellationException
import java.security.MessageDigest

/** Local cache → on-device (when eligible) → cloud (with consent and a connection). */
class SummaryRouter(
    private val onDevice: OnDeviceModel,
    private val cloud: Summarizer,
    private val summaries: SummaryDao,
    private val consent: suspend () -> Boolean,
    private val isOnline: () -> Boolean,
) : Summarizer {
    override suspend fun summarize(text: String, docHash: String, length: SummaryLength, lang: AppLanguage): SummaryOutcome {
        // Cache by the text itself: the same document can be summarized for different page ranges.
        val textKey = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        return route(text, docHash, textKey, length, lang)
    }

    private suspend fun route(text: String, docHash: String, textKey: String, length: SummaryLength, lang: AppLanguage): SummaryOutcome {
        summaries.find(textKey, length)?.takeIf { it.language == lang.tag }?.let {
            return SummaryOutcome.Ok(it.text, it.source, it.remoteId)
        }
        if (onDeviceEligible(text, length, lang)) {
            val local = try {
                if (onDevice.available(lang)) onDevice.summarize(text, lang).takeIf { it.isNotBlank() } else null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null // fall through to the cloud
            }
            if (local != null) return save(textKey, length, lang, SummaryOutcome.Ok(local, SummarySource.ON_DEVICE, null))
        }
        if (!consent()) return SummaryOutcome.NeedsConsent
        if (!isOnline()) return SummaryOutcome.NeedsInternet
        val out = cloud.summarize(text, docHash, length, lang)
        return if (out is SummaryOutcome.Ok) save(textKey, length, lang, out) else out
    }

    private suspend fun save(docHash: String, length: SummaryLength, lang: AppLanguage, ok: SummaryOutcome.Ok): SummaryOutcome.Ok {
        summaries.insert(
            SummaryEntity(summaryKey(ok.remoteId, docHash, length, lang), docHash, length, lang.tag, ok.text, ok.source, ok.remoteId, System.currentTimeMillis())
        )
        return ok
    }

    companion object {
        /** Stable id: the server's id for cloud summaries, a local one for on-device ones. */
        fun summaryKey(remoteId: String?, docHash: String, length: SummaryLength, lang: AppLanguage) =
            remoteId ?: "local-$docHash-${length.name}-${lang.tag}"
    }
}
