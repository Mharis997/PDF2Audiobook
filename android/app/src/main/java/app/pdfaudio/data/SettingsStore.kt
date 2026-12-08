package app.pdfaudio.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.lang.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SettingsStore(private val store: DataStore<Preferences>) {
    private val speedKey = floatPreferencesKey("speed")
    private val pitchKey = floatPreferencesKey("pitch")
    private val stripHeadersKey = booleanPreferencesKey("stripHeaders")
    private val summaryLengthKey = stringPreferencesKey("defaultSummaryLength")
    private val consentKey = booleanPreferencesKey("cloudConsent")
    private val rtfKey = floatPreferencesKey("kokoroRtf")
    private fun voiceKey(lang: AppLanguage) = stringPreferencesKey("voice_${lang.tag}")

    val speed: Flow<Float> = store.data.map { it[speedKey] ?: 1.0f }
    val pitch: Flow<Float> = store.data.map { it[pitchKey] ?: 1.0f }
    val stripHeaders: Flow<Boolean> = store.data.map { it[stripHeadersKey] ?: true }
    val defaultSummaryLength: Flow<SummaryLength> =
        store.data.map { p -> p[summaryLengthKey]?.let { runCatching { SummaryLength.valueOf(it) }.getOrNull() } ?: SummaryLength.MEDIUM }
    val cloudConsent: Flow<Boolean> = store.data.map { it[consentKey] ?: false }
    val kokoroRtf: Flow<Float?> = store.data.map { it[rtfKey] }
    fun voiceFor(lang: AppLanguage): Flow<String?> = store.data.map { it[voiceKey(lang)] }

    private fun positionKey(jobId: String) = stringPreferencesKey("pos_${jobId.hashCode()}")
    /** Where listening stopped in a job: (chunk index, ms into it). */
    fun position(jobId: String): Flow<Pair<Int, Long>?> = store.data.map { p ->
        p[positionKey(jobId)]?.split(':')?.let { (c, ms) -> c.toInt() to ms.toLong() }
    }
    suspend fun savePosition(jobId: String, chunk: Int, ms: Long) = store.edit { it[positionKey(jobId)] = "$chunk:$ms" }

    suspend fun setSpeed(v: Float) = store.edit { it[speedKey] = v.coerceIn(0.5f, 3.0f) }
    suspend fun setPitch(v: Float) = store.edit { it[pitchKey] = v.coerceIn(0.5f, 2.0f) }
    suspend fun setStripHeaders(v: Boolean) = store.edit { it[stripHeadersKey] = v }
    suspend fun setDefaultSummaryLength(v: SummaryLength) = store.edit { it[summaryLengthKey] = v.name }
    suspend fun setCloudConsent(v: Boolean) = store.edit { it[consentKey] = v }
    suspend fun setKokoroRtf(v: Float) = store.edit { it[rtfKey] = v }
    suspend fun setVoice(lang: AppLanguage, voiceId: String) = store.edit { it[voiceKey(lang)] = voiceId }
}
