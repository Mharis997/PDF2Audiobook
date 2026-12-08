package app.pdfaudio.summary

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.pdfaudio.data.AppDatabase
import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.data.entities.SummarySource
import app.pdfaudio.lang.AppLanguage
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SummaryRouterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val hash = "d".repeat(64)
    private val article = "word ".repeat(300)
    private val calls = mutableListOf<String>()

    @After fun close() = db.close()

    private fun router(consent: Boolean = true, online: Boolean = true, deviceReady: Boolean = true, deviceFails: Boolean = false) = SummaryRouter(
        onDevice = object : OnDeviceModel {
            override suspend fun available(lang: AppLanguage) = deviceReady
            override suspend fun summarize(text: String, lang: AppLanguage): String {
                calls += "device"
                if (deviceFails) error("model crashed")
                return "Device summary."
            }
        },
        cloud = Summarizer { _, _, _, _ -> calls += "cloud"; SummaryOutcome.Ok("Cloud summary.", SummarySource.CLOUD, "remote-1") },
        summaries = db.summaryDao(),
        consent = { consent },
        isOnline = { online },
    )

    private suspend fun SummaryRouter.go(length: SummaryLength = SummaryLength.SHORT, lang: AppLanguage = AppLanguage.EN) = summarize(article, hash, length, lang)

    @Test fun shortEnglishShortDocGoesOnDevice() = runTest {
        assertEquals(SummaryOutcome.Ok("Device summary.", SummarySource.ON_DEVICE, null), router().go())
        assertEquals(listOf("device"), calls)
    }

    @Test fun mediumGoesCloud() = runTest {
        assertEquals(SummarySource.CLOUD, (router().go(SummaryLength.MEDIUM) as SummaryOutcome.Ok).source)
        assertEquals(listOf("cloud"), calls)
    }

    @Test fun spanishGoesCloud() = runTest {
        router().go(lang = AppLanguage.ES)
        assertEquals(listOf("cloud"), calls)
    }

    @Test fun onDeviceUnavailableGoesCloud() = runTest {
        router(deviceReady = false).go()
        assertEquals(listOf("cloud"), calls)
    }

    @Test fun onDeviceFailureFallsBackToCloud() = runTest {
        assertEquals(SummarySource.CLOUD, (router(deviceFails = true).go() as SummaryOutcome.Ok).source)
        assertEquals(listOf("device", "cloud"), calls)
    }

    @Test fun noConsentReturnsNeedsConsent() = runTest {
        assertEquals(SummaryOutcome.NeedsConsent, router(consent = false).go(SummaryLength.MEDIUM))
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun offlineShowsNeedsInternet() = runTest {
        assertEquals(SummaryOutcome.NeedsInternet, router(online = false).go(SummaryLength.DETAILED))
    }

    @Test fun localCacheHitSkipsBoth() = runTest {
        router().go(SummaryLength.MEDIUM)
        calls.clear()
        assertEquals(SummaryOutcome.Ok("Cloud summary.", SummarySource.CLOUD, "remote-1"), router().go(SummaryLength.MEDIUM))
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun differentTextSameDocMisses() = runTest {
        router().go(SummaryLength.MEDIUM)
        calls.clear()
        router().summarize("word ".repeat(500), hash, SummaryLength.MEDIUM, AppLanguage.EN) // other page range, same doc
        assertEquals(listOf("cloud"), calls)
    }
}
