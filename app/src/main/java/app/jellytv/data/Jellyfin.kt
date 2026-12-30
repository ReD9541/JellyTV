package app.jellytv.data

import androidx.media3.common.MimeTypes
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import app.jellytv.BuildConfig
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class JfItem(
    val id: String,
    val name: String,
    val type: String,                 // Movie, Series, Season, Episode, MusicAlbum, Audio, MusicArtist, CollectionFolder...
    val year: Int? = null,
    val overview: String? = null,
    val runTimeTicks: Long = 0,
    val positionTicks: Long = 0,
    val playedPercent: Double = 0.0,
    val played: Boolean = false,
    val favorite: Boolean = false,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val seasonId: String? = null,
    val parentIndex: Int? = null,     // season number
    val index: Int? = null,           // episode / track number
    val officialRating: String? = null,
    val communityRating: Double? = null,
    val genres: List<String> = emptyList(),
    val artists: List<String> = emptyList(),
    val album: String? = null,
    val albumId: String? = null,
    val collectionType: String? = null,
    val hasPrimary: Boolean = false,
    val hasBackdrop: Boolean = false,
    val primaryTagParent: String? = null, // id to borrow an image from (episode -> series, track -> album)
    val tmdbId: String? = null,
    val tvdbId: String? = null,
    val childCount: Int? = null,
    val unplayedCount: Int? = null,
    val people: List<JfPersonRef> = emptyList(),
    val studios: List<String> = emptyList(),
    /** How many dB a song needs to sound as loud as the others, as Jellyfin measured it. */
    val gain: Float? = null,
    val container: String = "",
) {
    val runtimeMs get() = runTimeTicks / 10_000
    val positionMs get() = positionTicks / 10_000
    val isFolderish get() = type in setOf("Series", "Season", "MusicAlbum", "MusicArtist", "BoxSet", "Folder", "CollectionFolder")

    val subtitle: String get() = when (type) {
        "Episode" -> listOfNotNull(seriesName, epCode()).joinToString(" · ")
        "Audio" -> artists.joinToString(", ")
        "MusicAlbum" -> listOfNotNull(artists.firstOrNull(), year?.toString()).joinToString(" · ")
        else -> listOfNotNull(year?.toString(), officialRating).joinToString(" · ")
    }

    fun epCode() = if (parentIndex != null && index != null) "S%02dE%02d".format(parentIndex, index) else null

    companion object {
        fun from(o: JSONObject): JfItem {
            val ud = o.optJSONObject("UserData")
            val tags = o.optJSONObject("ImageTags")
            val providers = o.optJSONObject("ProviderIds")
            val type = o.optString("Type")
            return JfItem(
                id = o.getString("Id"),
                name = o.optString("Name"),
                type = type,
                year = o.optInt("ProductionYear").takeIf { it > 0 },
                overview = o.str("Overview"),
                runTimeTicks = o.optLong("RunTimeTicks"),
                positionTicks = ud?.optLong("PlaybackPositionTicks") ?: 0,
                playedPercent = ud?.optDouble("PlayedPercentage", 0.0) ?: 0.0,
                played = ud?.optBoolean("Played") ?: false,
                favorite = ud?.optBoolean("IsFavorite") ?: false,
                seriesId = o.str("SeriesId"),
                seriesName = o.str("SeriesName"),
                seasonId = o.str("SeasonId"),
                parentIndex = if (o.has("ParentIndexNumber")) o.optInt("ParentIndexNumber") else null,
                index = if (o.has("IndexNumber")) o.optInt("IndexNumber") else null,
                officialRating = o.str("OfficialRating"),
                communityRating = if (o.has("CommunityRating")) o.optDouble("CommunityRating") else null,
                genres = o.optJSONArray("Genres").strings(),
                artists = o.optJSONArray("Artists").strings().ifEmpty {
                    o.optJSONArray("AlbumArtists").objs().map { it.optString("Name") }
                },
                album = o.str("Album"),
                albumId = o.str("AlbumId"),
                collectionType = o.str("CollectionType"),
                hasPrimary = tags?.has("Primary") == true,
                hasBackdrop = (o.optJSONArray("BackdropImageTags")?.length() ?: 0) > 0,
                primaryTagParent = when {
                    tags?.has("Primary") == true -> null
                    type == "Audio" -> o.str("AlbumId")
                    type == "Episode" || type == "Season" -> o.str("SeriesId")
                    else -> null
                },
                gain = if (o.isNull("NormalizationGain")) null else o.optDouble("NormalizationGain").toFloat(),
                container = o.str("Container").orEmpty(),
                tmdbId = providers?.str("Tmdb"),
                tvdbId = providers?.str("Tvdb"),
                childCount = if (o.has("ChildCount")) o.optInt("ChildCount") else null,
                unplayedCount = ud?.let { if (it.has("UnplayedItemCount")) it.optInt("UnplayedItemCount") else null },
                people = o.optJSONArray("People").objs().map {
                    JfPersonRef(it.optString("Id"), it.optString("Name"), it.str("Role") ?: it.optString("Type"), it.has("PrimaryImageTag"), it.optString("Type"))
                },
                studios = o.optJSONArray("Studios").objs().map { it.optString("Name") },
            )
        }
    }
}

data class JfPersonRef(val id: String, val name: String, val role: String, val hasImage: Boolean, val type: String)

data class JfUser(val id: String, val name: String, val isAdmin: Boolean, val canDelete: Boolean, val hasImage: Boolean)

/** [inFile] is this subtitle's place among those stored inside the video file, or -1 for a separate file. */
data class SubTrack(val index: Int, val label: String, val codec: String, val inFile: Int, val delivery: String?,
                    val lang: String? = null, val forced: Boolean = false) {
    /** Formats the player can draw itself, straight from the video file. */
    val playable: Boolean get() = inFile >= 0 && codec in setOf("subrip", "srt", "ass", "ssa", "webvtt", "vtt",
        "mov_text", "pgssub", "hdmv_pgs_subtitle", "dvbsub", "dvb_subtitle")
}

data class AudioTrack(val index: Int, val label: String, val lang: String?)

data class StreamInfo(
    val url: String,
    val playMethod: String,           // DirectPlay / DirectStream / Transcode
    val mediaSourceId: String,
    val playSessionId: String?,
    val audioTracks: List<AudioTrack>,
    val subtitleTracks: List<SubTrack>,
    val videoLabel: String,
    /** How it plays, in words. */
    val how: String,
)

/** Thin Jellyfin REST client. One instance per signed-in user. */
class Jellyfin(val base: String, private val deviceId: String, var token: String? = null, var userId: String? = null) {

    /** Auth header for streams (Jellyfin 12 no longer accepts api_key in the URL). */
    fun auth(): Map<String, String> {
        val device = Build.MODEL.replace("\"", "")
        val t = token?.let { ", Token=\"$it\"" } ?: ""
        return mapOf(
            "Authorization" to "MediaBrowser Client=\"${BuildConfig.APP_NAME}\", Device=\"$device\", DeviceId=\"$deviceId\", Version=\"${BuildConfig.VERSION_NAME}\"$t"
        )
    }

    private suspend fun get(path: String) = Http.call(base + path, headers = auth()).first
    private suspend fun post(path: String, body: Any? = null) = Http.call(base + path, "POST", body ?: JSONObject(), auth()).first

    private fun q(vararg pairs: Pair<String, Any?>) = pairs.filter { it.second != null }
        .joinToString("&") { "${it.first}=${Uri.encode(it.second.toString())}" }

    private val fields = "Overview,Genres,ProviderIds,ChildCount,PrimaryImageAspectRatio,MediaSourceCount"
    /** Whole libraries leave out the long texts, which a wall of posters doesn't show. */
    private val gridFields = "ProviderIds,ChildCount"

    // ---------- auth & users ----------
    suspend fun publicUsers(): List<JfUser> = get("/Users/Public").arr().objs().map(::user)

    suspend fun login(username: String, password: String): Pair<JfUser, String> {
        val r = post("/Users/AuthenticateByName", JSONObject().put("Username", username).put("Pw", password)).obj()
        val tok = r.getString("AccessToken")
        token = tok
        val u = user(r.getJSONObject("User"))
        userId = u.id
        return u to tok
    }

    suspend fun me(): JfUser = user(get("/Users/Me").obj())
    suspend fun allUsers(): List<JfUser> = get("/Users").arr().objs().map(::user)

    private fun user(o: JSONObject): JfUser {
        val pol = o.optJSONObject("Policy")
        return JfUser(
            o.getString("Id"), o.getString("Name"),
            pol?.optBoolean("IsAdministrator") ?: false,
            pol?.optBoolean("EnableContentDeletion") ?: false,
            o.has("PrimaryImageTag"),
        )
    }

    // ---------- browsing ----------
    /** Reads a list of items. Big libraries take a while to read, so not on the thread that draws. */
    private suspend fun list(path: String): List<JfItem> = get(path).let { t ->
        withContext(Dispatchers.Default) { t.obj().optJSONArray("Items").objs().map(JfItem::from) }
    }
    private suspend fun items(query: String): List<JfItem> = list("/Items?" + query)

    suspend fun views(): List<JfItem> = get("/UserViews?" + q("userId" to userId)).obj()
        .optJSONArray("Items").objs().map(JfItem::from)

    suspend fun resume(media: String = "Video"): List<JfItem> =
        get("/UserItems/Resume?" + q("userId" to userId, "mediaTypes" to media, "limit" to 20, "fields" to fields,
            "enableImageTypes" to "Primary,Backdrop,Thumb")).obj().optJSONArray("Items").objs().map(JfItem::from)

    suspend fun nextUp(): List<JfItem> =
        get("/Shows/NextUp?" + q("userId" to userId, "limit" to 20, "fields" to fields)).obj()
            .optJSONArray("Items").objs().map(JfItem::from)

    suspend fun latest(parentId: String? = null, types: String? = null, limit: Int = 24): List<JfItem> =
        get("/Items/Latest?" + q("userId" to userId, "parentId" to parentId, "includeItemTypes" to types,
            "limit" to limit, "fields" to fields)).arr().objs().map(JfItem::from)

    suspend fun library(types: String, sort: String = "SortName", order: String = "Ascending", limit: Int? = null,
                        parentId: String? = null, extra: String = ""): List<JfItem> =
        items(q("userId" to userId, "includeItemTypes" to types, "recursive" to true, "sortBy" to sort,
            "sortOrder" to order, "limit" to limit, "parentId" to parentId, "fields" to gridFields) + extra)

    suspend fun item(id: String): JfItem = JfItem.from(get("/Items/$id?" + q("userId" to userId)).obj())

    /** Library titles a person appears in. */
    suspend fun personItems(personId: String): List<JfItem> =
        items(q("userId" to userId, "personIds" to personId, "includeItemTypes" to "Movie,Series", "recursive" to true,
            "sortBy" to "ProductionYear,SortName", "sortOrder" to "Descending", "fields" to fields))

    /** Finds a person in the library by their exact name. */
    suspend fun person(name: String): JfItem? =
        list("/Persons?" + q("userId" to userId, "searchTerm" to name, "limit" to 10)).firstOrNull { it.name.equals(name, true) }

    fun personImage(id: String) = "$base/Items/$id/Images/Primary?fillHeight=300&quality=90"

    suspend fun seasons(seriesId: String): List<JfItem> =
        get("/Shows/$seriesId/Seasons?" + q("userId" to userId, "fields" to fields)).obj()
            .optJSONArray("Items").objs().map(JfItem::from)

    suspend fun episodes(seriesId: String, seasonId: String?): List<JfItem> =
        list("/Shows/$seriesId/Episodes?" + q("userId" to userId, "seasonId" to seasonId, "fields" to fields))

    suspend fun children(parentId: String, sort: String = "ParentIndexNumber,IndexNumber,SortName"): List<JfItem> =
        items(q("userId" to userId, "parentId" to parentId, "sortBy" to sort, "fields" to fields))

    /** The songs of an album or playlist. A playlist keeps its own order. */
    suspend fun tracks(id: String, type: String): List<JfItem> =
        (if (type == "Playlist") list("/Playlists/$id/Items?" + q("userId" to userId, "fields" to fields)) else children(id))

    suspend fun albumsByArtist(artistId: String): List<JfItem> =
        items(q("userId" to userId, "albumArtistIds" to artistId, "includeItemTypes" to "MusicAlbum",
            "recursive" to true, "sortBy" to "ProductionYear,SortName", "sortOrder" to "Descending", "fields" to fields))

    suspend fun artists(): List<JfItem> =
        list("/Artists/AlbumArtists?" + q("userId" to userId, "sortBy" to "SortName", "fields" to gridFields))

    suspend fun instantMix(id: String): List<JfItem> =
        get("/Items/$id/InstantMix?" + q("userId" to userId, "limit" to 60)).obj()
            .optJSONArray("Items").objs().map(JfItem::from)

    suspend fun search(term: String): List<JfItem> =
        items(q("userId" to userId, "searchTerm" to term, "recursive" to true, "limit" to 60, "fields" to fields,
            "includeItemTypes" to "Movie,Series,Episode,MusicAlbum,Audio,MusicArtist"))

    suspend fun setFavorite(id: String, fav: Boolean) {
        val path = "/UserFavoriteItems/$id?" + q("userId" to userId)
        Http.call(base + path, if (fav) "POST" else "DELETE", if (fav) JSONObject() else null, auth())
    }

    /** Films and shows this person has hearted. */
    suspend fun myList(): List<JfItem> = library("Movie,Series", "DateCreated", "Descending", 40, extra = "&filters=IsFavorite")

    suspend fun serverName(): String? = get("/System/Info/Public").obj().str("ServerName")

    suspend fun version(): String? = attempt { get("/System/Info/Public").obj().str("Version") }.getOrNull()

    suspend fun setPlayed(id: String, played: Boolean) {
        val path = "/UserPlayedItems/$id?" + q("userId" to userId)
        Http.call(base + path, if (played) "POST" else "DELETE", if (played) JSONObject() else null, auth())
    }

    /** Permanently deletes the item and its files on the server. Requires an admin with deletion rights. */
    suspend fun delete(id: String) {
        Http.call("$base/Items/$id", "DELETE", null, auth())
    }

    // ---------- images ----------
    fun image(item: JfItem, type: String = "Primary", height: Int = 480): String? {
        val id = when {
            type == "Primary" && item.hasPrimary -> item.id
            type == "Primary" && item.primaryTagParent != null -> item.primaryTagParent
            type == "Backdrop" && item.hasBackdrop -> item.id
            type == "Backdrop" -> item.seriesId ?: return null
            else -> if (type == "Primary") return null else item.id
        }
        return "$base/Items/$id/Images/$type?" + (if (type == "Backdrop") "maxWidth=1920" else "fillHeight=$height") + "&quality=90"
    }

    fun userImage(userId: String) = "$base/Users/$userId/Images/Primary?fillHeight=240&quality=90"

    // ---------- playback ----------
    suspend fun playbackInfo(itemId: String, startMs: Long = 0, audioIndex: Int? = null, subIndex: Int = -1,
                             mediaSourceId: String? = null,
                             quality: Quality = QUALITIES[0]): StreamInfo {
        val body = JSONObject()
            .put("UserId", userId)
            .put("StartTimeTicks", startMs * 10_000)
            .put("MaxStreamingBitrate", quality.bitrate)
            .put("AutoOpenLiveStream", true)
            .put("EnableDirectPlay", true).put("EnableDirectStream", true).put("EnableTranscoding", true)
            .put("DeviceProfile", DeviceProfiles.video(quality))
        audioIndex?.let { body.put("AudioStreamIndex", it) }
        body.put("SubtitleStreamIndex", subIndex)
        // The server ignores both indexes above unless the media source is named too.
        mediaSourceId?.let { body.put("MediaSourceId", it) }
        val r = post("/Items/$itemId/PlaybackInfo?" + q("userId" to userId), body).obj()
        val src = r.optJSONArray("MediaSources")?.optJSONObject(0) ?: throw ApiException(0, "the server has nothing to play for this")
        val ms = src.getString("Id")
        val streams = src.optJSONArray("MediaStreams").objs()
        val audio = streams.filter { it.optString("Type") == "Audio" }
            .map { AudioTrack(it.optInt("Index"), it.str("DisplayTitle") ?: it.optString("Language", "Audio"), it.str("Language")) }
        val subStreams = streams.filter { it.optString("Type") == "Subtitle" }
        val inFile = subStreams.filter { !it.optBoolean("IsExternal") }.map { it.optInt("Index") }.sorted()
        val subs = subStreams.map {
            SubTrack(it.optInt("Index"), it.str("DisplayTitle") ?: it.optString("Language", "Subtitle"),
                it.optString("Codec").lowercase(), inFile.indexOf(it.optInt("Index")), it.str("DeliveryMethod"),
                it.str("Language"), it.optBoolean("IsForced"))
        }
        val v = streams.firstOrNull { it.optString("Type") == "Video" }
        val height = v?.optInt("Height") ?: 0
        val width = v?.optInt("Width") ?: 0
        // Wide films have the black bars cut off, so 1920×804 is still 1080p.
        val res = when {
            width >= 3200 || height >= 2000 -> "4K"; width >= 1800 || height >= 1000 -> "1080p"
            width >= 1200 || height >= 700 -> "720p"; height > 0 -> "${height}p"; else -> ""
        }
        val range = v?.str("VideoRangeType")?.takeIf { it != "SDR" }?.let { if (it.startsWith("DOVI")) "Dolby Vision" else it }
        val transcodeUrl = src.str("TranscodingUrl")
        val direct = src.optBoolean("SupportsDirectPlay") || src.optBoolean("SupportsDirectStream")
        val (url, method) = if (direct && transcodeUrl == null) {
            "$base/Videos/$itemId/stream?" + q("static" to true, "mediaSourceId" to ms, "deviceId" to deviceId,
                "ApiKey" to token, "Tag" to src.str("ETag")) to "Direct play"
        } else if (transcodeUrl != null) {
            base + transcodeUrl to "Transcode"
        } else {
            "$base/Videos/$itemId/stream?" + q("static" to true, "mediaSourceId" to ms, "ApiKey" to token) to "Direct play"
        }
        // The server says why it converts. If it's only about the sound or the wrapping, the picture is copied as it is.
        val why = transcodeUrl?.let { Uri.parse(it).getQueryParameter("TranscodeReasons") }.orEmpty().split(",").filter { it.isNotBlank() }
        val how = when {
            method != "Transcode" -> "Direct play"
            why.isNotEmpty() && why.all { it.startsWith("Audio") || it == "SecondaryAudioNotSupported" || it == "ContainerNotSupported" } ->
                if (why.any { "Audio" in it }) "Original video, converted sound" else "Original video"
            else -> "Converted" + if (quality.mbps > 0) " to ${quality.label}" else ""
        }
        return StreamInfo(url, method, ms, r.str("PlaySessionId"), audio, subs, listOfNotNull(res.ifBlank { null }, range).joinToString(" "), how)
    }

    fun subtitleUrl(itemId: String, mediaSourceId: String, index: Int) =
        "$base/Videos/$itemId/$mediaSourceId/Subtitles/$index/0/Stream.vtt?ApiKey=$token"

    fun audioUrl(itemId: String) = "$base/Audio/$itemId/universal?" + q(
        "userId" to userId, "deviceId" to deviceId, "ApiKey" to token, "maxStreamingBitrate" to 320_000_000,
        "container" to "opus,webm|opus,mp3,aac,m4a|aac,m4b|aac,flac,webma,webm|webma,wav,ogg",
        // Anything else arrives as one MP3 stream. The address doesn't say what's behind it, so HLS would not be recognised.
        "transcodingContainer" to "mp3", "transcodingProtocol" to "http", "audioCodec" to "mp3", "audioBitRate" to 320_000,
    )

    suspend fun reportStart(itemId: String, ms: Long, session: String?, method: String) = attempt {
        post("/Sessions/Playing", progressBody(itemId, ms, session, false).put("PlayMethod", method.replace(" ", "")))
    }

    suspend fun reportProgress(itemId: String, ms: Long, session: String?, paused: Boolean) = attempt {
        post("/Sessions/Playing/Progress", progressBody(itemId, ms, session, paused))
    }

    suspend fun reportStop(itemId: String, ms: Long, session: String?) = attempt {
        post("/Sessions/Playing/Stopped", progressBody(itemId, ms, session, false))
    }

    private fun progressBody(itemId: String, ms: Long, session: String?, paused: Boolean) = JSONObject()
        .put("ItemId", itemId).put("PositionTicks", ms * 10_000).put("IsPaused", paused)
        .apply { session?.let { put("PlaySessionId", it) } }

    suspend fun lyrics(itemId: String): List<Pair<Long?, String>> = attempt {
        get("/Audio/$itemId/Lyrics").obj().optJSONArray("Lyrics").objs()
            .map { (if (it.has("Start")) it.optLong("Start") / 10_000 else null) to it.optString("Text") }
    }.getOrDefault(emptyList())

    /** Chapter markers for the seek bar. */
    suspend fun chapters(itemId: String): List<Pair<Long, String>> = attempt {
        get("/Items/$itemId?" + q("userId" to userId, "fields" to "Chapters")).obj().optJSONArray("Chapters").objs()
            .map { it.optLong("StartPositionTicks") / 10_000 to it.optString("Name") }
    }.getOrDefault(emptyList())

    /** [type] is Intro or Outro (the credits). */
    suspend fun segment(itemId: String, type: String): Pair<Long, Long>? = attempt {
        get("/MediaSegments/$itemId?includeSegmentTypes=$type").obj().optJSONArray("Items").objs().firstOrNull()
            ?.let { it.optLong("StartTicks") / 10_000 to it.optLong("EndTicks") / 10_000 }
    }.getOrNull()
}

/**
 * Built at runtime from what this device can actually decode, so a Chromecast with Google TV 4K
 * on a 4K TV direct-plays 4K HEVC / HDR10 / Dolby Vision and passes Dolby Digital+ (Atmos) through HDMI,
 * while weaker devices (or the emulator) get a transcode instead.
 */
object DeviceProfiles {
    data class Caps(
        val videoCodecs: List<String>, val audioCodecs: List<String>, val maxWidth: Int, val maxHeight: Int,
        val hdr10: Boolean, val dolbyVision: Boolean, val label: String,
    )

    var caps: Caps? = null; private set

    fun detect(ctx: android.content.Context): Caps {
        caps?.let { return it }
        val list = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
        fun has(mime: String) = list.any { c -> c.supportedTypes.any { it.equals(mime, true) } }
        fun maxSize(mime: String): Pair<Int, Int> = list.filter { c -> c.supportedTypes.any { it.equals(mime, true) } }
            .mapNotNull { c -> runCatching { c.getCapabilitiesForType(mime).videoCapabilities }.getOrNull() }
            .map { it.supportedWidths.upper to it.supportedHeights.upper }.maxByOrNull { it.first * it.second } ?: (1920 to 1080)

        val video = buildList {
            add("h264")
            if (has("video/hevc")) add("hevc")
            if (has("video/x-vnd.on2.vp9")) add("vp9")
            if (has("video/av01")) add("av1")
            if (has("video/mpeg2")) add("mpeg2video")
        }
        val (w, h) = listOf("video/hevc", "video/avc").map(::maxSize).maxBy { it.first * it.second }

        // Passthrough formats the TV / soundbar accepts over HDMI.
        val ac = androidx.media3.exoplayer.audio.AudioCapabilities.getCapabilities(ctx)
        val audio = buildList {
            addAll(listOf("aac", "mp3", "opus", "flac", "vorbis", "pcm_s16le", "pcm_s24le"))
            if (has("audio/alac")) add("alac")
            if (ac.supportsEncoding(android.media.AudioFormat.ENCODING_AC3) || has("audio/ac3")) add("ac3")
            if (ac.supportsEncoding(android.media.AudioFormat.ENCODING_E_AC3) || has("audio/eac3")) add("eac3")
            if (ac.supportsEncoding(android.media.AudioFormat.ENCODING_DTS) || has("audio/vnd.dts")) add("dts")
            if (android.os.Build.VERSION.SDK_INT >= 28 && ac.supportsEncoding(android.media.AudioFormat.ENCODING_DOLBY_TRUEHD)) add("truehd")
            // The built-in decoder covers what the TV can't play by itself.
            for ((codec, mime) in listOf("ac3" to MimeTypes.AUDIO_AC3, "eac3" to MimeTypes.AUDIO_E_AC3, "dts" to MimeTypes.AUDIO_DTS, "truehd" to MimeTypes.AUDIO_TRUEHD))
                if (codec !in this && FfmpegLibrary.isAvailable() && FfmpegLibrary.supportsFormat(mime)) add(codec)
        }

        var hdr10 = false; var dv = false
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            val display = (ctx.getSystemService(android.content.Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager)
                .getDisplay(android.view.Display.DEFAULT_DISPLAY)
            val types = display?.hdrCapabilities?.supportedHdrTypes ?: intArrayOf()
            hdr10 = types.contains(android.view.Display.HdrCapabilities.HDR_TYPE_HDR10)
            dv = types.contains(android.view.Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION) && has("video/dolby-vision")
        }
        val label = listOfNotNull(if (h >= 2160) "4K" else "${h}p", if (dv) "Dolby Vision" else if (hdr10) "HDR10" else null,
            if ("eac3" in audio) "DD+" else null).joinToString(" · ")
        return Caps(video, audio, w, h, hdr10, dv, label).also { caps = it }
    }

    fun video(quality: Quality): JSONObject {
        val c = caps ?: Caps(listOf("h264", "hevc"), listOf("aac", "mp3", "ac3"), 1920, 1080, false, false, "1080p")
        val v = c.videoCodecs.joinToString(","); val a = c.audioCodecs.joinToString(",")
        val ranges = buildList { add("SDR"); if (c.hdr10) { add("HDR10"); add("HDR10Plus"); add("HLG") }; if (c.dolbyVision) { add("DOVI"); add("DOVIWithHDR10"); add("DOVIWithSDR") } }
            .joinToString("|")
        fun cond(prop: String, op: String, value: Any) = JSONObject().put("Condition", op).put("Property", prop).put("Value", value.toString()).put("IsRequired", false)
        return JSONObject()
            .put("Name", BuildConfig.APP_NAME)
            .put("MaxStreamingBitrate", quality.bitrate)
            .put("MaxStaticBitrate", quality.bitrate)
            .put("MusicStreamingTranscodingBitrate", 320000)
            .put("DirectPlayProfiles", JSONArray()
                .put(JSONObject().put("Type", "Video").put("Container", "mp4,m4v,mkv,webm,mov,ts,m2ts")
                    .put("VideoCodec", v).put("AudioCodec", a))
                .put(JSONObject().put("Type", "Audio").put("Container", "mp3,aac,m4a,flac,ogg,opus,wav,webm,alac")))
            .put("TranscodingProfiles", JSONArray()
                // When a transcode is needed, keep it HEVC (smaller, 4K-capable) if the device decodes it.
                .put(JSONObject().put("Type", "Video").put("Container", "ts").put("Protocol", "hls")
                    .put("VideoCodec", if ("hevc" in c.videoCodecs) "hevc,h264" else "h264")
                    .put("AudioCodec", if ("eac3" in c.audioCodecs) "eac3,ac3,aac" else "aac,ac3").put("Context", "Streaming")
                    .put("MaxAudioChannels", "6").put("BreakOnNonKeyFrames", true).put("MinSegments", 1))
                .put(JSONObject().put("Type", "Audio").put("Container", "ts").put("Protocol", "hls")
                    .put("AudioCodec", "aac").put("Context", "Streaming")))
            .put("SubtitleProfiles", JSONArray()
                .put(JSONObject().put("Format", "vtt").put("Method", "External"))
                .put(JSONObject().put("Format", "srt").put("Method", "External"))
                .put(JSONObject().put("Format", "subrip").put("Method", "External"))
                .put(JSONObject().put("Format", "ass").put("Method", "Encode"))
                .put(JSONObject().put("Format", "ssa").put("Method", "Encode"))
                .put(JSONObject().put("Format", "pgssub").put("Method", "Encode"))
                .put(JSONObject().put("Format", "dvdsub").put("Method", "Encode")))
            .put("CodecProfiles", JSONArray()
                .put(JSONObject().put("Type", "Video").put("Conditions", JSONArray()
                    .put(cond("Width", "LessThanEqual", if (quality.width > 0) minOf(quality.width, c.maxWidth) else c.maxWidth))
                    .put(cond("Height", "LessThanEqual", c.maxHeight))
                    .put(cond("VideoRangeType", "EqualsAny", ranges)))))
            .put("ContainerProfiles", JSONArray())
    }
}
