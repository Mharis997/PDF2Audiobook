package app.pdfaudio.lang

import app.pdfaudio.util.await
import com.google.mlkit.nl.languageid.LanguageIdentification

interface LanguageDetector {
    suspend fun detect(text: String): AppLanguage?
}

class MlKitLanguageDetector : LanguageDetector {
    private val client = LanguageIdentification.getClient()

    override suspend fun detect(text: String): AppLanguage? {
        if (text.isBlank()) return null
        val tag = client.identifyLanguage(text).await()
        return if (tag == "und") null else AppLanguage.fromTag(tag)
    }
}
