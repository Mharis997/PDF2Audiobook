package app.pdfaudio.lang

import kotlin.math.ceil

/** Rough token count: ~4 chars per token for alphabetic scripts, 1 per CJK char. Must match backend/functions/src/tokens.ts. */
fun estimateTokens(text: String): Int {
    var cjk = 0
    var other = 0
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        if (isCjk(cp)) cjk++ else other++
        i += Character.charCount(cp)
    }
    return ceil(other / 4.0).toInt() + cjk
}

private fun isCjk(cp: Int): Boolean = when (Character.UnicodeScript.of(cp)) {
    Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> true
    else -> false
}
