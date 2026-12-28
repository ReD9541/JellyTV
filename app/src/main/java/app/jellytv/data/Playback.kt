package app.jellytv.data

import java.util.Locale

/** The playback choices that need no screen or player, so they can be tested. */

private val SECOND_CODES = mapOf("fre" to "fra", "ger" to "deu", "dut" to "nld", "chi" to "zho", "gre" to "ell", "cze" to "ces", "rum" to "ron", "per" to "fas", "slo" to "slk", "ice" to "isl", "may" to "msa")

/** Jellyfin uses three-letter codes, some languages have two of them, and a few files use the two-letter kind. */
fun sameLang(a: String?, b: String?): Boolean {
    fun norm(l: String?) = l?.lowercase()?.let { x -> runCatching { Locale.forLanguageTag(x).isO3Language }.getOrNull()?.ifEmpty { null } ?: x }?.let { SECOND_CODES[it] ?: it }
    return a != null && norm(a) == norm(b)
}

/** The subtitle to show for [want] ("off", "forced" or a language), as its index; -1 for none. [spoken] is the chosen audio. */
fun pickSubtitle(tracks: List<SubTrack>, want: String, spoken: AudioTrack?): Int {
    // Full subtitles before forced ones, and plain before the ones for hard of hearing.
    fun best(l: List<SubTrack>) = l.minByOrNull { (if (it.forced) 4 else 0) + (if (it.label.contains("SDH", true)) 2 else 0) + (if (it.playable) 0 else 1) }
    val sub = when (want) {
        "off" -> null
        "forced" -> tracks.filter { it.forced }.let { l -> l.firstOrNull { sameLang(it.lang, spoken?.lang) } ?: l.firstOrNull() }
        else -> best(tracks.filter { sameLang(it.lang, want) })
    }
    return sub?.index ?: -1
}

/** How [sub] reaches the screen: "file", "side", "burned" or "off". [si] is the server's final answer. */
fun subtitleMode(sub: SubTrack?, fromFile: Boolean, si: StreamInfo): String = when {
    sub == null -> "off"
    fromFile && si.playMethod != "Transcode" -> "file"
    si.subtitleTracks.firstOrNull { it.index == sub.index }?.delivery == "External" -> "side"
    else -> "burned"
}

/** Where an episode picks up again; one you finished starts over. */
fun resumeAt(e: JfItem) = if (e.played) 0L else e.positionMs

/** Whether [host] is on the same network, or on a private one such as a VPN. */
fun isHomeHost(host: String): Boolean {
    val ip = host.split(".").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 4 && host.count { c -> c == '.' } == 3 }
    return if (ip != null) ip[0] == 10 || ip[0] == 127 || (ip[0] == 192 && ip[1] == 168) || (ip[0] == 172 && ip[1] in 16..31) ||
        (ip[0] == 100 && ip[1] in 64..127)
    else (host.isNotEmpty() && '.' !in host && ':' !in host) || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".ts.net")
}
