package app.pdfaudio.lang

enum class OcrScript { LATIN, DEVANAGARI, JAPANESE, CHINESE }

/**
 * Supported document languages.
 * [kokoroLang]: sherpa-onnx Kokoro `lang` (espeak voice); null = no Kokoro support (system TTS);
 * "" = Chinese lexicon mode. Verified per language with sherpa-onnx 1.13.8.
 */
enum class AppLanguage(val tag: String, val kokoroLang: String?, val ocrScript: OcrScript) {
    EN("en", "en-us", OcrScript.LATIN),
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
