package app.jellytv

import app.jellytv.data.JfItem
import app.jellytv.player.isMusic
import app.jellytv.player.item
import org.junit.Assert.*
import org.junit.Test

class MusicTest {
    private val album = JfItem("al", "Album", "MusicAlbum", 2020, favorite = true, artists = listOf("A", "B"), hasPrimary = true)

    @Test fun anAlbumOpensWithWhatItsCardShowed() {
        val i = album.item()
        assertEquals(listOf("al", "Album", "MusicAlbum", "A, B", "al"), listOf(i.id, i.name, i.type, i.artist, i.imageId))
        assertTrue(i.liked)
    }
    @Test fun aSongBorrowsItsAlbumsPicture() = assertEquals("al", JfItem("s", "Song", "Audio", primaryTagParent = "al").item().imageId)
    @Test fun filmsAreNotMusic() { assertTrue(album.isMusic); assertFalse(JfItem("m", "Film", "Movie").isMusic) }
}
