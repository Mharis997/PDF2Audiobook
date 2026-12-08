package app.pdfaudio.player

import app.pdfaudio.data.entities.ChunkEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistSyncTest {
    private fun chunk(i: Int, done: Boolean) = ChunkEntity("job", i, "t$i", if (done) "/a/$i.wav" else null, done)

    @Test fun appendsOnlyContiguous() =
        assertEquals(listOf("/a/0.wav", "/a/1.wav"), syncPlaylist(emptyList(), listOf(chunk(0, true), chunk(1, true), chunk(2, false), chunk(3, true))))

    @Test fun noDuplicates() =
        assertEquals(listOf("/a/2.wav"), syncPlaylist(listOf("/a/0.wav", "/a/1.wav"), listOf(chunk(0, true), chunk(1, true), chunk(2, true))))

    @Test fun nothingNewWhenNextChunkPending() =
        assertEquals(emptyList<String>(), syncPlaylist(listOf("/a/0.wav"), listOf(chunk(0, true), chunk(1, false), chunk(2, true))))

    @Test fun unsortedInputHandled() =
        assertEquals(listOf("/a/0.wav", "/a/1.wav"), syncPlaylist(emptyList(), listOf(chunk(1, true), chunk(0, true))))

    @Test fun failedWorkSurfacesError() {
        val failed = androidx.work.WorkInfo(java.util.UUID.randomUUID(), androidx.work.WorkInfo.State.FAILED, emptySet(),
            androidx.work.workDataOf(app.pdfaudio.audio.GenerationWorker.KEY_ERROR to "Disk full"))
        val running = androidx.work.WorkInfo(java.util.UUID.randomUUID(), androidx.work.WorkInfo.State.RUNNING, emptySet())
        assertEquals("Disk full", workError(listOf(failed)))
        assertEquals(null, workError(listOf(running)))
    }
}
