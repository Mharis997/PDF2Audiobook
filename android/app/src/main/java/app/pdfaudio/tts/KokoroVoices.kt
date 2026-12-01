package app.pdfaudio.tts

import app.pdfaudio.lang.AppLanguage

object KokoroVoices {
    /** Speaker id order from model.int8.onnx metadata `id2speaker` (kokoro multi-lang v1.0); sid = index. */
    val names: List<String> = listOf(
        "af_alloy", "af_aoede", "af_bella", "af_heart", "af_jessica", "af_kore", "af_nicole", "af_nova", "af_river", "af_sarah",
        "af_sky", "am_adam", "am_echo", "am_eric", "am_fenrir", "am_liam", "am_michael", "am_onyx", "am_puck", "am_santa",
        "bf_alice", "bf_emma", "bf_isabella", "bf_lily", "bm_daniel", "bm_fable", "bm_george", "bm_lewis", "ef_dora", "em_alex",
        "ff_siwis", "hf_alpha", "hf_beta", "hm_omega", "hm_psi", "if_sara", "im_nicola", "jf_alpha", "jf_gongitsune", "jf_nezumi",
        "jf_tebukuro", "jm_kumo", "pf_dora", "pm_alex", "pm_santa", "zf_xiaobei", "zf_xiaoni", "zf_xiaoxiao", "zf_xiaoyi", "zm_yunjian",
        "zm_yunxi", "zm_yunxia", "zm_yunyang", "em_santa",
    )

    fun sid(name: String): Int = names.indexOf(name)

    fun language(name: String): AppLanguage? = when (name.first()) {
        'a', 'b' -> AppLanguage.EN
        'e' -> AppLanguage.ES
        'f' -> AppLanguage.FR
        'h' -> AppLanguage.HI
        'i' -> AppLanguage.IT
        'j' -> AppLanguage.JA
        'p' -> AppLanguage.PT
        'z' -> AppLanguage.ZH
        else -> null
    }

    /** Empty for languages sherpa-onnx can't phonemize (JA). */
    fun forLanguage(lang: AppLanguage): List<Voice> =
        if (lang.kokoroLang == null) emptyList()
        else names.filter { language(it) == lang }.map { Voice("kokoro:$it", it, lang, EngineKind.KOKORO) }
}
