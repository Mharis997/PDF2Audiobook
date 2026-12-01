package app.pdfaudio

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmokeTest {
    @Test
    fun appContainerBuilds() {
        assertNotNull(ApplicationProvider.getApplicationContext<PdfAudioApp>().container)
    }
}
