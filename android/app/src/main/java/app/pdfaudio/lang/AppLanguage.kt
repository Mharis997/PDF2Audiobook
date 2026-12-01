package app.pdfaudio.lang

enum class OcrScript { LATIN, DEVANAGARI, JAPANESE, CHINESE }

/**
 * Supported document languages.
 * [kokoroLang]: sherpa-onnx Kokoro `lang` value; null = no Kokoro support (system TTS);
 * "" = use the zh lexicon instead of espeak.
 */
enum class AppLanguage(val tag: String, val kokoroLang: String?, val ocrScript: OcrScript) {
    EN("en", "en", OcrScript.LATIN),
    ES("es", "es", OcrScript.LATIN),
    FR("fr", "fr", OcrScript.LATIN),
    HI("hi", "hi", OcrScript.DEVANAGARI),
    IT("it", "it", OcrScript.LATIN),
    JA("ja", null, OcrScript.JAPANESE),
    PT("pt", "pt-br", OcrScript.LATIN),
    ZH("zh", "", OcrScript.CHINESE);

    companion object {
        fun fromTag(tag: String): AppLanguage? {
            val primary = tag.substringBefore('-').substringBefore('_').lowercase()
            return entries.firstOrNull { it.tag == primary }
        }
    }
}
