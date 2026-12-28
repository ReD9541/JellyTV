package app.jellytv

import app.jellytv.data.*
import org.junit.Assert.*
import org.junit.Test

class PlaybackTest {
    private fun sub(i: Int, lang: String, forced: Boolean = false, label: String = "", codec: String = "srt", delivery: String? = null) =
        SubTrack(i, label, codec, i, delivery, lang, forced)

    private fun stream(method: String, vararg subs: SubTrack) =
        StreamInfo("u", method, "m", null, emptyList(), subs.toList(), "", "")

    @Test fun languageCodes() {
        assertTrue(sameLang("fre", "fra"))
        assertTrue(sameLang("en", "eng"))
        assertFalse(sameLang("eng", "jpn"))
        assertFalse(sameLang(null, "eng"))
    }

    @Test fun subtitleChoice() {
        val tracks = listOf(sub(0, "eng", forced = true), sub(1, "eng", label = "English SDH"), sub(2, "eng"), sub(3, "jpn", forced = true))
        assertEquals(2, pickSubtitle(tracks, "eng", null))
        assertEquals(-1, pickSubtitle(tracks, "off", null))
        assertEquals(-1, pickSubtitle(tracks, "spa", null))
        assertEquals(3, pickSubtitle(tracks, "forced", AudioTrack(9, "", "jpn")))
        assertEquals(0, pickSubtitle(tracks, "forced", AudioTrack(9, "", "kor"))) // any forced track beats none
        assertEquals(1, pickSubtitle(listOf(sub(0, "eng", forced = true), sub(1, "eng", label = "SDH")), "eng", null))
    }

    @Test fun subtitleDelivery() {
        val s = sub(2, "eng")
        assertEquals("off", subtitleMode(null, false, stream("Direct play")))
        assertEquals("file", subtitleMode(s, true, stream("Direct play", s)))
        assertEquals("side", subtitleMode(s, true, stream("Transcode", s.copy(delivery = "External"))))
        assertEquals("burned", subtitleMode(s, false, stream("Transcode", s.copy(delivery = "Encode"))))
        assertFalse(s.copy(codec = "dvdsub").playable)
        assertFalse(s.copy(inFile = -1).playable)
    }

    @Test fun quality() {
        assertEquals("Original", quality(0).label)
        assertEquals("Original", quality(999).label) // a saved setting that no longer exists
        assertEquals(400_000_000, quality(0).bitrate)
        assertEquals(8_000_000, quality(8).bitrate)
        assertEquals(1920, quality(8).width)
    }

    @Test fun homeOrAway() {
        listOf("192.168.1.2", "10.0.0.1", "172.16.0.1", "100.64.0.1", "nas", "nas.local", "a.ts.net").forEach { assertTrue(it, isHomeHost(it)) }
        listOf("8.8.8.8", "172.32.0.1", "100.128.0.1", "media.example.com", "").forEach { assertFalse(it, isHomeHost(it)) }
    }

    @Test fun resume() {
        val e = JfItem(id = "e", name = "E", type = "Episode", positionTicks = 9_000_000_000L)
        assertEquals(900_000L, resumeAt(e))
        assertEquals(0L, resumeAt(e.copy(played = true)))
    }
}
