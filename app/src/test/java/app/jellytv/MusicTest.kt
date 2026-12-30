package app.jellytv

import app.jellytv.data.JfItem
import app.jellytv.player.shown
import app.jellytv.player.song
import org.junit.Assert.*
import org.junit.Test

class MusicTest {
    private val song = JfItem("s", "Song", "Audio", 2020, runTimeTicks = 1_800_000_000, favorite = true, artists = listOf("A", "B"), album = "Album", albumId = "al",
        primaryTagParent = "al", gain = -7f, container = "flac")

    @Test fun aSongKeepsWhatTheScreensShow() {
        val back = song.song().shown()
        assertEquals(song.copy(artists = listOf("A, B")), back)
        assertEquals(180_000L, back.runtimeMs)
    }
    @Test fun aSongWithItsOwnPicture() {
        val own = song.copy(hasPrimary = true, primaryTagParent = null)
        assertEquals("s", own.song().imageId)
        assertTrue(own.song().shown().hasPrimary)
        assertNull(own.song().shown().primaryTagParent)
    }
}
