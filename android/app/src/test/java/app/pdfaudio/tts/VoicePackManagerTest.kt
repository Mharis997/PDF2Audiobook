package app.pdfaudio.tts

import com.google.android.play.core.assetpacks.model.AssetPackStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VoicePackManagerTest {
    private fun map(status: Int, done: Long = 0, total: Long = 0, error: Int = 0, path: String? = null) =
        VoicePackManager.toPackState(status, done, total, error, path)

    @Test fun mapsDownloadingFraction() = assertEquals(PackState.Downloading(0.25f), map(AssetPackStatus.DOWNLOADING, 50, 200))
    @Test fun pendingIsDownloadingZero() = assertEquals(PackState.Downloading(0f), map(AssetPackStatus.PENDING, 0, 0))
    @Test fun completedGivesReadyWithAssetsPath() = assertEquals(PackState.Ready(File("/x/kokoro")), map(AssetPackStatus.COMPLETED, path = "/x"))
    @Test fun completedWithoutLocationIsNotInstalled() = assertEquals(PackState.NotInstalled, map(AssetPackStatus.COMPLETED))
    @Test fun waitingForWifiMapsToConfirmation() = assertEquals(PackState.NeedsWifiConfirmation, map(AssetPackStatus.WAITING_FOR_WIFI))
    @Test fun userConfirmationMapsToConfirmation() = assertEquals(PackState.NeedsWifiConfirmation, map(AssetPackStatus.REQUIRES_USER_CONFIRMATION))
    @Test fun notInstalled() = assertEquals(PackState.NotInstalled, map(AssetPackStatus.NOT_INSTALLED))
    @Test fun canceledIsNotInstalled() = assertEquals(PackState.NotInstalled, map(AssetPackStatus.CANCELED))

    @Test
    fun failedCarriesErrorCode() {
        val s = map(AssetPackStatus.FAILED, error = -6)
        assertTrue(s is PackState.Failed && s.reason.contains("-6"))
    }
}
