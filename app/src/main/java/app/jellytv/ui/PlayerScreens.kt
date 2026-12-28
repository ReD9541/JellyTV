package app.jellytv.ui

import app.jellytv.data.SubTrack
import app.jellytv.data.QUALITIES
import android.view.KeyEvent as AKey
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.jellytv.LocalApp
import app.jellytv.Screen
import app.jellytv.data.JfItem
import app.jellytv.data.StreamInfo
import app.jellytv.data.attempt
import app.jellytv.player.Music
import java.text.SimpleDateFormat
import java.util.*

/** A focusable seek bar: ◀ ▶ move it one [step] at a time, faster when held. */
@Composable
private fun SeekBar(pos: Long, dur: Long, step: Long, onStep: (by: Long) -> Unit, onRelease: () -> Unit = {}, chapters: List<Long> = emptyList(),
                    modifier: Modifier = Modifier, height: Int = 6) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    SeekTrack(pos, dur, chapters, focused, height, modifier
        .onKeyEvent { e ->
            val way = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> return@onKeyEvent false }
            if (e.type == KeyEventType.KeyDown) onStep(way * step * (if (e.nativeKeyEvent.repeatCount > 3) 3 else 1)) else onRelease()
            true
        }
        .focusable(interactionSource = src))
}

@Composable
private fun SeekTrack(pos: Long, dur: Long, chapters: List<Long>, focused: Boolean, height: Int, modifier: Modifier) {
    Box(modifier.height(24.dp), contentAlignment = Alignment.CenterStart) {
        val frac = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height((if (focused) height + 2 else height).dp).clip(RoundedCornerShape(50)).background(Hud.ink.copy(alpha = .18f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(Hud.prog))
        }
        // Chapter gaps, like the mockup
        if (dur > 0) BoxWithConstraints(Modifier.fillMaxWidth()) {
            chapters.filter { it > 0 }.forEach { c ->
                Box(Modifier.offset(x = maxWidth * (c.toFloat() / dur)).size(3.dp, (height + 4).dp).background(Color.Black.copy(alpha = .7f)))
            }
            Box(Modifier.offset(x = maxWidth * frac - 9.dp).size(18.dp).clip(CircleShape).background(Hud.ink)
                .then(if (focused) Modifier.border(3.dp, Hud.acc, CircleShape) else Modifier))
        }
    }
}

// ---------------------------------------------------------------- video

@Composable
fun VideoScreen(s: Screen.Video) {
    val app = LocalApp.current
    val jf = app.jf ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val player = remember {
        val http = androidx.media3.datasource.DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setReadTimeoutMs(60_000) // the server may need a while to pull subtitles out of a big file
            .setDefaultRequestProperties(jf.auth())
        ExoPlayer.Builder(ctx, DefaultRenderersFactory(ctx).setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON))
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(http)).build().apply {
            // Other apps' sound stops when a film starts, and the film pauses when something else needs the speakers.
            setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            // Let the TV switch to the content's frame rate (24p films look right on a 4K TV).
            videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
        }
    }
    var item by remember { mutableStateOf<JfItem?>(null) }
    var info by remember { mutableStateOf<StreamInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var chapters by remember { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
    var intro by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var pos by remember { mutableLongStateOf(s.startMs) }
    var dur by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    /** Width over height of the frame picture subtitles were made for; 0 for text subtitles. */
    var subCanvas by remember { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(true) }
    var lastInput by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var audioIdx by remember { mutableStateOf<Int?>(null) }
    var subIdx by remember { mutableStateOf<Int?>(-1) }
    var picker by remember { mutableStateOf<String?>(null) }
    var speed by remember { mutableFloatStateOf(1f) }
    val subsFr = remember { FocusRequester() }
    var toSubs by remember { mutableStateOf(false) } // ▼ opens the controls on the subtitles button
    var mark by remember { mutableStateOf<Long?>(null) } // where ◀ ▶ have moved to, before the video jumps there
    var skipHeld by remember { mutableStateOf(false) }
    var okDown by remember { mutableStateOf(false) }
    var backDown by remember { mutableStateOf(false) }
    var introPrompt by remember { mutableStateOf(false) }
    val prefs = app.prefs
    val step = prefs.skipSeconds * 1000L
    val introMode = prefs.intro
    var episodes by remember { mutableStateOf<List<JfItem>>(emptyList()) } // the whole show, across seasons
    val here = episodes.indexOfFirst { it.id == s.itemId }
    val before = episodes.getOrNull(here - 1).takeIf { here > 0 }
    val after = episodes.getOrNull(here + 1).takeIf { here >= 0 }
    val upNext by rememberUpdatedState(after)
    var credits by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var stay by remember { mutableStateOf(false) }          // "Stay": let the credits play
    var onStay by remember { mutableStateOf(false) }        // which button of the next-episode card is highlighted
    var countdown by remember { mutableIntStateOf(10) }
    val playFr = remember { FocusRequester() }
    val rootFr = remember { FocusRequester() }

    fun poke() { lastInput = System.currentTimeMillis(); visible = true }

    // How the chosen subtitle reaches the screen: "file" = a track inside the video, "side" = a separate
    // download, "burned" = drawn into the picture by the server, "off".
    var subMode by remember { mutableStateOf("off") }
    var trustFile by remember { mutableStateOf(true) }

    /** The language settings, or what was last picked for this show. */
    fun pickLanguages(si: StreamInfo) {
        val show = item?.seriesId
        val a = show?.let { prefs.forShow("audio", it) } ?: prefs.audio
        if (a != "original") audioIdx = si.audioTracks.firstOrNull { sameLang(it.lang, a) }?.index
        val want = show?.let { prefs.forShow("subs", it) } ?: prefs.subs
        val tracks = si.subtitleTracks
        // Full subtitles before forced ones, and plain before the ones for hard of hearing.
        fun best(l: List<SubTrack>) = l.minByOrNull { (if (it.forced) 4 else 0) + (if (it.label.contains("SDH", true)) 2 else 0) + (if (it.playable) 0 else 1) }
        val sub = when (want) {
            "off" -> null
            "forced" -> {
                val spoken = si.audioTracks.firstOrNull { it.index == audioIdx } ?: si.audioTracks.firstOrNull()
                tracks.filter { it.forced }.let { l -> l.firstOrNull { sameLang(it.lang, spoken?.lang) } ?: l.firstOrNull() }
            }
            else -> best(tracks.filter { sameLang(it.lang, want) })
        }
        subIdx = sub?.index ?: -1
    }

    suspend fun load(startMs: Long) {
        attempt {
            val first = info == null
            var si = info ?: jf.playbackInfo(s.itemId, startMs, null, -1, null, app.quality)
            if (first) pickLanguages(si)
            val sub = si.subtitleTracks.firstOrNull { it.index == subIdx }
            val fromFile = sub != null && sub.playable && trustFile
            // The first answer will do when the player can pick the tracks itself. Otherwise ask again, now naming the
            // media source, without which the server ignores the tracks asked for.
            if (!first || si.playMethod == "Transcode" || (sub != null && !fromFile)) {
                val source = si.mediaSourceId
                val ask = if (sub == null || fromFile) -1 else sub.index
                si = jf.playbackInfo(s.itemId, startMs, audioIdx, ask, source, app.quality)
                // A converted stream has no subtitle tracks of its own, so the server has to supply them.
                if (si.playMethod == "Transcode" && fromFile) si = jf.playbackInfo(s.itemId, startMs, audioIdx, sub!!.index, source, app.quality)
            }
            info = si
            subMode = when {
                sub == null -> "off"
                fromFile && si.playMethod != "Transcode" -> "file"
                si.subtitleTracks.firstOrNull { it.index == sub.index }?.delivery == "External" -> "side"
                else -> "burned"
            }
            val b = MediaItem.Builder().setUri(si.url)
            if (si.url.contains(".m3u8")) b.setMimeType(MimeTypes.APPLICATION_M3U8)
            if (subMode == "side") {
                b.setSubtitleConfigurations(listOf(
                    MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(jf.subtitleUrl(s.itemId, si.mediaSourceId, sub!!.index)))
                        .setId(SIDE_SUB).setMimeType(MimeTypes.TEXT_VTT).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()))
            }
            // Converted streams (HLS) cover the whole film too, so every stream starts by seeking.
            // Stopping first gives the new stream a fresh decoder; not every device can switch sizes in the middle.
            player.stop()
            player.setMediaItem(b.build(), startMs)
            player.prepare(); player.play()
            jf.reportStart(s.itemId, startMs, si.playSessionId, si.playMethod)
        }.onFailure { error = it.message ?: "the server didn't answer" }
    }
    var loading by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    /** Loads again from [at]. Only the latest choice counts, so one still on its way is dropped. */
    fun reload(at: Long = pos) { loading?.cancel(); loading = scope.launch { load(at) } }

    /** Points the player at the chosen subtitle and audio tracks. False if the subtitle isn't where it should be. */
    fun applyTracks(): Boolean {
        val groups = player.currentTracks.groups
        if (groups.isEmpty()) return true
        val si = info ?: return true
        val text = groups.filter { it.type == C.TRACK_TYPE_TEXT }
        val sub = si.subtitleTracks.firstOrNull { it.index == subIdx }
        val want = when (subMode) {
            "file" -> text.takeIf { it.size == si.subtitleTracks.count { t -> t.inFile >= 0 } }?.getOrNull(sub?.inFile ?: -1)?.takeIf { it.isSupported }
            "side" -> text.firstOrNull { it.mediaTrackGroup.getFormat(0).id?.endsWith(SIDE_SUB) == true }
            else -> null
        }
        val p = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, want == null)
        want?.let { p.setOverrideForType(androidx.media3.common.TrackSelectionOverride(it.mediaTrackGroup, 0)) }
        if (si.playMethod != "Transcode") {
            val audio = groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            p.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            if (audioIdx != null && audio.size == si.audioTracks.size)
                audio.getOrNull(si.audioTracks.indexOfFirst { it.index == audioIdx })
                    ?.let { p.setOverrideForType(androidx.media3.common.TrackSelectionOverride(it.mediaTrackGroup, 0)) }
        }
        player.trackSelectionParameters = p.build()
        return subMode != "file" || want != null
    }

    /** Remembers a choice: for this show if it's an episode, otherwise as the setting for everything. */
    fun keepChoice(kind: String, value: String) {
        val show = item?.seriesId
        if (show != null) prefs.setForShow(kind, show, value)
        else if (kind == "subs") { (LANGUAGES.firstOrNull { sameLang(it.first, value) }?.first ?: value.takeIf { it == "off" })?.let { prefs.subs = it } }
        else LANGUAGES.firstOrNull { sameLang(it.first, value) }?.let { prefs.audio = it.first }
    }

    fun chooseSub(index: Int) {
        subIdx = index
        val si = info
        si?.subtitleTracks?.firstOrNull { it.index == index }.let { t ->
            if (index < 0) keepChoice("subs", "off") else if (t?.forced == true) keepChoice("subs", "forced") else t?.lang?.let { keepChoice("subs", it) }
        }
        val sub = si?.subtitleTracks?.firstOrNull { it.index == index }
        val inPlayer = subMode == "off" || subMode == "file"
        // Tracks inside the file switch instantly; anything else needs a new stream.
        if (si != null && si.playMethod != "Transcode" && inPlayer && (sub == null || (sub.playable && trustFile))) {
            subMode = if (sub == null) "off" else "file"
            if (applyTracks()) return
            trustFile = false
        }
        reload()
    }
    LaunchedEffect(Unit) {
        Music.pause()
        item = attempt { jf.item(s.itemId) }.getOrNull()
        launch { chapters = jf.chapters(s.itemId) }
        launch { intro = jf.segment(s.itemId, "Intro") }
        launch { credits = jf.segment(s.itemId, "Outro") }
        item?.takeIf { it.type == "Episode" }?.seriesId?.let { show ->
            launch { episodes = attempt { jf.episodes(show, null) }.getOrDefault(emptyList()).filter { (it.parentIndex ?: 0) > 0 || it.id == s.itemId } }
        }
        reload(s.startMs)
    }
    DisposableEffect(Unit) {
        val l = object : Player.Listener {
            // Picture subtitles are drawn for their own frame, often 16:9 around a wider film.
            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                val c = cueGroup.cues.firstOrNull() ?: return
                val b = c.bitmap
                subCanvas = if (b != null && c.size > 0 && c.bitmapHeight > 0) (b.width / c.size) / (b.height / c.bitmapHeight) else 0f
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED) { // closing the page tells the server where it stopped
                    val next = upNext
                    if (next != null && prefs.next == "countdown") app.replace(Screen.Video(next.id, resumeAt(next))) else app.back()
                }
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                if (!applyTracks()) { trustFile = false; reload(player.currentPosition) }
            }
            override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                if (subMode == "side") { // Keep the film going if only its subtitle download failed.
                    subIdx = -1; app.say("Couldn't load those subtitles"); reload(); return
                }
                error = e.message ?: e.errorCodeName }
        }
        player.addListener(l)
        onDispose {
            val p = player.currentPosition
            val sess = info?.playSessionId
            // Without a film loaded the position is 0, and reporting that would wipe the place you were up to.
            if (player.mediaItemCount > 0) app.scope.launch { jf.reportStop(s.itemId, p, sess); app.dataVersion++ }
            player.removeListener(l); player.release()
        }
    }
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            val on = player.mediaItemCount > 0 // until then the position is always 0
            if (on) pos = player.currentPosition
            dur = item?.runtimeMs?.takeIf { it > 0 } ?: player.duration.coerceAtLeast(0)
            if (visible && playing && System.currentTimeMillis() - lastInput > 5000 && picker == null) visible = false
            if (++tick % 20 == 0 && on) jf.reportProgress(s.itemId, pos, info?.playSessionId, !playing)
            delay(500)
        }
    }
    // Home, the TV going to sleep, or another app: pause, and save the place at once in case the app is closed from there.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                player.pause(); poke()
                val at = player.currentPosition; val sess = info?.playSessionId
                if (player.mediaItemCount > 0) app.scope.launch { jf.reportProgress(s.itemId, at, sess, true) }
            }
        }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    LaunchedEffect(visible, error != null) {
        if (error != null) return@LaunchedEffect // its button takes the highlight
        if (visible) { delay(50); runCatching { (if (toSubs) subsFr else playFr).requestFocus() } }
        else { toSubs = false; runCatching { rootFr.requestFocus() } }
    }

    fun seekTo(ms: Long) {
        poke()
        player.seekTo(ms)
        pos = ms
    }
    /** Moves the marker; the video jumps once, shortly after the last press. A converted stream restarts at every jump. */
    fun skip(by: Long) {
        lastInput = System.currentTimeMillis()
        mark = ((mark ?: pos) + by).coerceIn(0, if (dur > 0) (dur - 1000).coerceAtLeast(0) else Long.MAX_VALUE)
    }
    LaunchedEffect(mark, skipHeld) {
        val to = mark ?: return@LaunchedEffect
        delay(if (skipHeld) 1200 else 400) // 1200: in case the release never arrives
        player.seekTo(to); pos = to; mark = null; skipHeld = false
    }
    fun toggle() { if (player.isPlaying) player.pause() else player.play(); poke() }
    val shown = mark ?: pos

    // The next-episode card: from the credits if Jellyfin knows where they are, otherwise the last 20 seconds.
    val ending = after != null && prefs.next != "off" && dur > 60_000 && pos >= (credits?.first?.takeIf { it > dur / 2 } ?: (dur - 20_000))
    val card = ending && !stay && error == null
    fun openEpisode(e: JfItem) = app.replace(Screen.Video(e.id, resumeAt(e)))
    LaunchedEffect(ending) { if (!ending) { stay = false; countdown = 10 } else { onStay = false; visible = false } }
    LaunchedEffect(card, playing, visible, picker) {
        if (!card || !playing || visible || picker != null || prefs.next != "countdown") return@LaunchedEffect
        while (countdown > 0) { delay(1000); countdown-- }
        after?.let { openEpisode(it) }
    }

    val inIntro = introMode != "off" && intro?.let { (a, b) -> pos in a until b } == true
    var autoSkipped by remember { mutableStateOf(false) }
    LaunchedEffect(inIntro) {
        introPrompt = false
        if (!inIntro) return@LaunchedEffect
        if (introMode == "auto") {
            // Once only, so going back to watch the intro works.
            if (!autoSkipped) { autoSkipped = true; player.seekTo(intro!!.second); pos = intro!!.second; app.say("Skipped the intro") }
        } else { introPrompt = true; delay(8000); introPrompt = false }
    }
    // Back while playing hides the controls first; while paused it leaves the player.
    fun back() { if (visible && playing) visible = false else if (card && !visible) stay = true else app.back() }
    BackHandler(picker == null) { back() }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(rootFr).focusable()
            .onPreviewKeyEvent { e ->
                val down = e.type == KeyEventType.KeyDown
                val times = e.nativeKeyEvent.repeatCount
                when (e.nativeKeyEvent.keyCode) {
                    AKey.KEYCODE_MEDIA_PLAY_PAUSE -> { if (down && times == 0) toggle(); return@onPreviewKeyEvent true }
                    AKey.KEYCODE_MEDIA_PLAY -> { if (down) player.play(); return@onPreviewKeyEvent true }
                    AKey.KEYCODE_MEDIA_PAUSE -> { if (down) { player.pause(); poke() }; return@onPreviewKeyEvent true }
                    AKey.KEYCODE_MEDIA_FAST_FORWARD -> { skipHeld = down; if (down) skip(30_000); return@onPreviewKeyEvent true }
                    AKey.KEYCODE_MEDIA_REWIND -> { skipHeld = down; if (down) skip(-10_000); return@onPreviewKeyEvent true }
                }
                // Taken here, because Compose would use the first Back to move the highlight out of the controls.
                if (e.key == Key.Back) {
                    if (down) backDown = true else if (backDown) { backDown = false; back() }
                    return@onPreviewKeyEvent true
                }
                if (error != null) return@onPreviewKeyEvent false // let the message's own button have the remote
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter
                // A press that began with the controls hidden also ends that way.
                if (visible && !(ok && okDown)) { if (down) lastInput = System.currentTimeMillis(); return@onPreviewKeyEvent false }
                when {
                    // Acts on release, because holding OK means speed.
                    ok -> if (down) {
                        if (times == 0) okDown = true
                        else if (okDown) { okDown = false; picker = "speed" }
                    } else if (okDown) {
                        okDown = false
                        if (card) { if (onStay) stay = true else openEpisode(after!!) }
                        else if (introPrompt) { introPrompt = false; player.seekTo(intro!!.second); pos = intro!!.second } else toggle()
                    }
                    card && (e.key == Key.DirectionLeft || e.key == Key.DirectionRight) -> { if (down) onStay = e.key == Key.DirectionRight }
                    e.key == Key.DirectionLeft || e.key == Key.DirectionRight -> {
                        skipHeld = down
                        if (down) skip((if (e.key == Key.DirectionLeft) -step else step) * (if (times > 3) 3 else 1))
                    }
                    down -> { toSubs = e.key == Key.DirectionDown; poke() }
                }
                true
            },
    ) {
        AndroidView({ c ->
            PlayerView(c).apply {
                useController = false
                // Without this, Android 14 can stretch the picture when its shape isn't the screen's.
                setEnableComposeSurfaceSyncWorkaround(true)
                this.player = player
                setShutterBackgroundColor(android.graphics.Color.BLACK)
            }
        }, Modifier.fillMaxSize(), update = { v ->
            v.resizeMode = when (app.pictureShape) {
                "Fill" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                "Stretch" -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
            v.keepScreenOn = playing || buffering // paused, the TV may go to sleep as usual
            v.subtitleView?.apply {
                // This view has the film's shape; give picture subtitles back their own, so letters aren't squashed.
                val vs = player.videoSize
                val shown = if (app.pictureShape == "Stretch") v.width.toFloat() / v.height else vs.width * vs.pixelWidthHeightRatio / vs.height
                // "Fill" zooms a wide film past the screen's edges; picture subtitles stay screen-sized.
                scaleX = if (subCanvas > 0 && app.pictureShape == "Fill") minOf(1f, v.width.toFloat() / v.height / shown) else 1f
                scaleY = if (subCanvas > 0 && shown > 0) shown / subCanvas * scaleX else 1f
                (parent as android.view.ViewGroup).clipChildren = false
                setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subScale(prefs.subSize))
                setStyle(androidx.media3.ui.CaptionStyleCompat(android.graphics.Color.WHITE,
                    if (prefs.subBox) 0xCC000000.toInt() else android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT,
                    if (prefs.subBox) androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE else androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    android.graphics.Color.BLACK, null))
            }
        })

        if (buffering && error == null) Text("Buffering…", style = Hud.data.copy(fontSize = 14.sp), modifier = Modifier.align(Alignment.Center).padding(top = 160.dp))
        if (error != null) ErrorBox("Playback failed: $error", { error = null; reload() }, take = true)

        AnimatedVisibility(visible && error == null, enter = fadeIn(), exit = fadeOut()) {
            val it = item
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .75f), Color.Black.copy(alpha = .4f), Color.Black.copy(alpha = .4f), Color.Black.copy(alpha = .85f))))) {
                // top
                Row(Modifier.fillMaxWidth().padding(24.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(if (it?.type == "Episode") it.seriesName ?: it.name else it?.name ?: "", style = Hud.h1.copy(fontSize = 24.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val chap = chapters.lastOrNull { c -> c.first <= shown }
                        Text(listOfNotNull(it?.epCode(), it?.name?.takeIf { _ -> it.type == "Episode" }, it?.year?.toString(), it?.officialRating, it?.let { i -> fmtRuntime(i.runtimeMs) },
                            chap?.let { c -> "Chapter ${chapters.indexOf(c) + 1} of ${chapters.size}, ${c.second}" }).joinToString(" · "), style = Hud.data)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Clock(big = false)
                        if (dur > 0) Text("ends at " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(System.currentTimeMillis() + ((dur - pos) / speed).toLong())), style = Hud.data)
                    }
                }
                // centre
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(34.dp)) {
                    val episode = it?.type == "Episode"
                    if (episode) EpisodeButton(Icons.Default.SkipPrevious, "Previous episode", before) { openEpisode(before!!) }
                    RoundIcon(null, "Back ${step / 1000} seconds", { skip(-step) }, size = 66.dp, text = "−${step / 1000}")
                    RoundIcon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play", { toggle() }, size = 96.dp, big = true, focusRequester = playFr)
                    RoundIcon(null, "Forward ${step / 1000} seconds", { skip(step) }, size = 66.dp, text = "+${step / 1000}")
                    if (episode) EpisodeButton(Icons.Default.SkipNext, "Next episode", after) { openEpisode(after!!) }
                }
                // bottom
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp)) {
                    if (inIntro) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Pill("Skip intro", { seekTo(intro!!.second) }, icon = Icons.Default.SkipNext)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtTime(shown), style = Hud.data.copy(fontSize = 14.sp, color = Hud.ink))
                        SeekBar(shown, dur, step, { by -> skipHeld = true; skip(by) }, { skipHeld = false }, chapters.map { c -> c.first }, Modifier.weight(1f).padding(horizontal = 16.dp))
                        Text("−" + fmtTime(dur - shown), style = Hud.data.copy(fontSize = 14.sp, color = Hud.ink))
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val si = info
                        Pill(si?.subtitleTracks?.firstOrNull { t -> t.index == subIdx }?.label?.take(22) ?: "Subtitles off", { picker = "subs" }, icon = Icons.Default.Subtitles, focusRequester = subsFr)
                        Pill((si?.audioTracks?.firstOrNull { t -> t.index == audioIdx } ?: si?.audioTracks?.firstOrNull())?.label?.take(22) ?: "Audio",
                            { picker = "audio" }, icon = Icons.AutoMirrored.Filled.VolumeUp)
                        if (chapters.isNotEmpty()) Pill("Chapters", { picker = "chapters" }, icon = Icons.AutoMirrored.Filled.List)
                        Text(listOfNotNull(si?.videoLabel?.ifBlank { null }, si?.how).joinToString(" · "), style = Hud.data, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 6.dp))
                        Pill(if (app.pictureShape == "Default") "" else app.pictureShape, { picker = "shape" }, icon = Icons.Default.AspectRatio)
                        Pill(app.quality.label.substringBefore(","), { picker = "quality" }, icon = Icons.Default.HighQuality)
                        Pill(speedLabel(speed), { picker = "speed" })
                    }
                }
            }
        }

        // Skipping without the controls: only the bar, so ◀ ▶ keep skipping.
        AnimatedVisibility(!visible && mark != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .85f))))
                .padding(start = 24.dp, end = 24.dp, top = 60.dp, bottom = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(fmtTime(shown), style = Hud.dataBig)
                SeekTrack(shown, dur, chapters.map { c -> c.first }, true, 6, Modifier.weight(1f).padding(horizontal = 16.dp))
                Text(fmtTime(dur), style = Hud.data.copy(fontSize = 14.sp, color = Hud.ink))
            }
        }
        AnimatedVisibility(!visible && introPrompt && !card && mark == null, Modifier.align(Alignment.BottomEnd).padding(36.dp), enter = fadeIn(), exit = fadeOut()) {
            CardButton("Skip intro", Icons.Default.SkipNext, true)
        }
        AnimatedVisibility(card && !visible && mark == null, Modifier.align(Alignment.BottomEnd).padding(28.dp), enter = fadeIn(), exit = fadeOut()) {
            val n = after ?: return@AnimatedVisibility
            Panel(Modifier.width(440.dp), pad = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(135.dp, 76.dp).clip(RoundedCornerShape(10.dp)).background(artBrush())) {
                        jf.image(n, height = 240)?.let { u -> AsyncImage(u, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(if (prefs.next == "countdown") "Next in $countdown second" + (if (countdown == 1) "" else "s") else "Next episode", style = Hud.data)
                        Text(listOfNotNull(n.epCode(), n.name).joinToString(" "), style = Hud.label.copy(fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CardButton("Play now", null, !onStay)
                            CardButton("Stay", null, onStay)
                        }
                    }
                }
            }
        }
    }

    picker?.let { kind ->
        val si = info
        val options: List<Pair<String, () -> Unit>> = when (kind) {
            "subs" -> listOf<Pair<String, () -> Unit>>("Off" to { chooseSub(-1) }) +
                si?.subtitleTracks.orEmpty().map { t -> t.label to { chooseSub(t.index) } }
            "audio" -> si?.audioTracks.orEmpty().map { t -> t.label to { audioIdx = t.index; t.lang?.let { l -> keepChoice("audio", l) }; reload() } }
            "shape" -> SHAPES.map { (name, does) -> "$name  ·  $does" to { app.pictureShape = name } }
            "quality" -> QUALITIES.map { q -> q.label to { if (q != app.quality) { app.pickedQuality = q; reload() } } }
            "speed" -> SPEEDS.map { v -> speedLabel(v) to { speed = v; player.setPlaybackSpeed(v) } }
            else -> chapters.mapIndexed { i, (ms, n) -> "${i + 1}. $n  ·  ${fmtTime(ms)}" to { seekTo(ms) } }
        }
        val selected = when (kind) {
            "subs" -> if (subIdx == null || subIdx!! < 0) 0 else si?.subtitleTracks.orEmpty().indexOfFirst { it.index == subIdx } + 1
            "audio" -> si?.audioTracks.orEmpty().indexOfFirst { it.index == audioIdx }.coerceAtLeast(0)
            "shape" -> SHAPES.indexOfFirst { it.first == app.pictureShape }
            "quality" -> QUALITIES.indexOf(app.quality)
            "speed" -> SPEEDS.indexOf(speed)
            else -> chapters.indexOfLast { it.first <= pos }.coerceAtLeast(0)
        }
        ListPicker(when (kind) { "subs" -> "Subtitles"; "audio" -> "Audio"; "quality" -> "Quality"; "shape" -> "Picture shape"; "speed" -> "Speed"; else -> "Chapters" }, options, selected) {
            picker = null
            if (visible) poke()
        }
    }
}

/** Where an episode picks up again; one you finished starts over. */
private fun resumeAt(e: JfItem) = if (e.played) 0L else e.positionMs

/** Languages offered in Settings. In the player you can pick any track there is. */
val LANGUAGES = listOf("eng" to "English", "jpn" to "Japanese", "spa" to "Spanish", "fra" to "French", "deu" to "German", "ita" to "Italian",
    "por" to "Portuguese", "nld" to "Dutch", "pol" to "Polish", "rus" to "Russian", "tur" to "Turkish", "ara" to "Arabic", "hin" to "Hindi",
    "nep" to "Nepali", "kor" to "Korean", "zho" to "Chinese")

private val SECOND_CODES = mapOf("fre" to "fra", "ger" to "deu", "dut" to "nld", "chi" to "zho", "gre" to "ell", "cze" to "ces", "rum" to "ron", "per" to "fas", "slo" to "slk", "ice" to "isl", "may" to "msa")

/** Jellyfin uses three-letter codes, some languages have two of them, and a few files use the two-letter kind. */
private fun sameLang(a: String?, b: String?): Boolean {
    fun norm(l: String?) = l?.lowercase()?.let { x -> runCatching { Locale.forLanguageTag(x).isO3Language }.getOrNull()?.ifEmpty { null } ?: x }?.let { SECOND_CODES[it] ?: it }
    return a != null && norm(a) == norm(b)
}

/** A button drawn over the film. The film keeps the remote, and OK presses whichever one looks highlighted. */
@Composable
private fun CardButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, on: Boolean) {
    Row(Modifier.then(if (on) Modifier.border(3.dp, Hud.acc, RoundedCornerShape(50)) else Modifier).padding(5.dp).clip(RoundedCornerShape(50))
        .background(if (on) Hud.acc else Hud.high).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val c = if (on) Hud.onAcc else Hud.ink
        if (icon != null) { Icon(icon, null, tint = c, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = Hud.label.copy(color = c))
    }
}

/** Previous or next episode, with where it leads written underneath. Dimmed when there's nowhere to go. */
@Composable
private fun EpisodeButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, to: JfItem?, go: () -> Unit) {
    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
        if (to != null) RoundIcon(icon, label, go, size = 56.dp)
        else Box(Modifier.size(56.dp).clip(CircleShape).background(Hud.high.copy(alpha = .1f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Hud.ink.copy(alpha = .35f), modifier = Modifier.size(26.dp))
        }
        Text(to?.epCode() ?: "", style = Hud.data, softWrap = false, modifier = Modifier.offset(y = 44.dp).wrapContentWidth(unbounded = true))
    }
}

private val SHAPES = listOf("Default" to "whole picture", "Fill" to "no bars, edges cut off", "Stretch" to "no bars, pulled to fit")
private val SPEEDS = listOf(.75f, 1f, 1.25f, 1.5f, 2f)
private fun speedLabel(v: Float) = "${if (v % 1f == 0f) v.toInt() else v}×"

private const val SIDE_SUB = "side-sub"

@Composable
fun ListPicker(title: String, options: List<Pair<String, () -> Unit>>, selected: Int, onClose: () -> Unit) {
    val frs = remember(options.size) { List(options.size) { FocusRequester() } }
    LaunchedEffect(Unit) { delay(60); frs.getOrNull(selected)?.grab() }
    TvDialog(onClose) {
        Panel(Modifier.reveal(fromScale = .94f).width(400.dp).heightIn(max = 440.dp)) {
            SectionTitle(title)
            LazyColumn(contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp), state = rememberLazyListState(selected.coerceAtLeast(0))) {
                itemsIndexed(options) { i, (label, action) ->
                    Focusable({ action(); onClose() }, Modifier.fillMaxWidth(), RoundedCornerShape(12.dp),
                        color = if (i == selected) Hud.sel else Hud.card.copy(alpha = 0f), focusRequester = frs[i], scaleOnFocus = 1.01f, edge = false) {
                        Text(label, style = Hud.label.copy(color = if (i == selected) Hud.onSel else Hud.ink),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- music: now playing

@Composable
fun NowPlayingScreen() {
    val app = LocalApp.current
    val jf = app.jf ?: return
    val t = Music.current
    var panel by remember { mutableStateOf("next") }
    val playFr = remember { FocusRequester() }
    var fav by remember(t?.id) { mutableStateOf(t?.favorite == true) }
    val (lyrics) = rememberLoad(t?.id) { t?.let { jf.lyrics(it.id) } ?: emptyList() }
    val showing = LocalShowing.current
    if (t == null) { LaunchedEffect(showing) { if (showing) app.back() }; return }

    Box(Modifier.fillMaxSize().then(if (Hud.look.plainStyle) Modifier else Modifier.background(Brush.linearGradient(listOf(Color(0xFF0C2A33), Hud.bg, Color(0xFF2A1F44))))).keepFocus(playFr)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 18.dp)) {
            Row(Modifier.weight(1f).padding(top = 6.dp)) {
                // artwork + title
                Column(Modifier.weight(1f).padding(start = 60.dp, end = 30.dp), verticalArrangement = Arrangement.Center) {
                    Box(Modifier.weight(1f, false).aspectRatio(1f).clip(RoundedCornerShape(Hud.look.radius))
                        .background(artBrush())) {
                        Icon(Icons.Default.MusicNote, null, tint = Hud.sub, modifier = Modifier.align(Alignment.Center).size(64.dp))
                        Crossfade(jf.image(t, height = 720), animationSpec = tween(500), label = "art") { url ->
                            if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(t.name, style = Hud.h1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artists.joinToString(), style = Hud.text.copy(fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(t.album, t.year?.toString()).joinToString(" · "), style = Hud.data, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // queue / lyrics panel
                Panel(Modifier.weight(1.1f).fillMaxHeight(), pad = 14.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (panel == "lyrics") "Lyrics" else "Up next", style = Hud.h2)
                        Spacer(Modifier.weight(1f))
                        Pill("Clear queue", { Music.stop(); app.back() })
                    }
                    val left = Music.queue.drop(Music.index).sumOf { it.runtimeMs } - Music.positionMs
                    if (panel == "next") Text("${Music.queue.size} songs, ${fmtRuntime(left)} left, ends about " +
                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(System.currentTimeMillis() + left)),
                        style = Hud.data, modifier = Modifier.padding(vertical = 10.dp))
                    if (panel == "next") {
                        val st = rememberLazyListState(Music.index)
                        LazyColumn(state = st, contentPadding = PaddingValues(6.dp)) {
                            itemsIndexed(Music.queue) { i, q ->
                                val now = i == Music.index
                                Focusable({ Music.jumpTo(i) }, Modifier.fillMaxWidth(), RoundedCornerShape(10.dp),
                                    color = if (now) Hud.sel else Hud.card.copy(alpha = 0f), scaleOnFocus = 1.01f, edge = false,
                                    onLongClick = { app.menu = libraryMenu(app, q) }) {
                                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.width(30.dp)) { if (now) PlayingBars(Music.playing, color = if (Hud.look.light) Hud.onSel else Hud.prog) else Text("${i - Music.index}", style = Hud.data) }
                                        Box(Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(Hud.high)) {
                                            jf.image(q, height = 120)?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(q.name, style = Hud.label.copy(color = if (now) Hud.onSel else Hud.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(q.artists.joinToString(), style = Hud.data.copy(color = if (now) Hud.onSel else Hud.sub), maxLines = 1)
                                        }
                                        Text(fmtTime(q.runtimeMs), style = Hud.data.copy(color = if (now) Hud.onSel else Hud.sub))
                                    }
                                }
                            }
                        }
                    } else {
                        val lines = lyrics.orEmpty()
                        if (lines.isEmpty()) Text("No lyrics for this song", style = Hud.text)
                        else {
                            val cur = lines.indexOfLast { (s, _) -> s != null && s <= Music.positionMs }
                            val st = rememberLazyListState()
                            LaunchedEffect(cur) { if (cur > 2) st.animateScrollToItem(cur - 2) }
                            LazyColumn(state = st, modifier = Modifier.focusable()) {
                                itemsIndexed(lines) { i, (_, text) ->
                                    Text(text, style = Hud.h2.copy(fontSize = 19.sp, color = if (i == cur) Hud.acc else Hud.sub),
                                        modifier = Modifier.padding(vertical = 4.dp))
                                }
                            }
                        }
                    }
                }
            }
            // seek + controls
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                Text(fmtTime(Music.positionMs), style = Hud.data.copy(color = Hud.ink))
                SeekBar(Music.positionMs, Music.durationMs, 10_000, { Music.seekBy(it) }, modifier = Modifier.weight(1f).padding(horizontal = 14.dp), height = 5)
                Text(fmtTime(Music.durationMs), style = Hud.data.copy(color = Hud.ink))
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
                RoundIcon(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (fav) "Remove from favourites" else "Add to favourites", {
                    val on = !fav; fav = on; app.run(null) { jf.setFavorite(t.id, on); Music.liked(t.id, on) }
                }, tint = Hud.acc)
                RoundIcon(Icons.Default.Shuffle, if (Music.shuffle) "Shuffle, on" else "Shuffle, off", { Music.toggleShuffle() }, tint = Hud.sub, active = Music.shuffle)
                RoundIcon(Icons.Default.SkipPrevious, "Previous song", { Music.prev() }, size = 54.dp)
                RoundIcon(if (Music.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (Music.playing) "Pause" else "Play", { Music.toggle() }, size = 68.dp, big = true, focusRequester = playFr)
                RoundIcon(Icons.Default.SkipNext, "Next song", { Music.next() }, size = 54.dp)
                RoundIcon(if (Music.repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    when (Music.repeat) { Player.REPEAT_MODE_ONE -> "Repeat one song"; Player.REPEAT_MODE_ALL -> "Repeat all"; else -> "Repeat, off" }, { Music.cycleRepeat() },
                    tint = Hud.sub, active = Music.repeat != Player.REPEAT_MODE_OFF)
                RoundIcon(Icons.Default.Lyrics, if (panel == "lyrics") "Show up next" else "Show lyrics", { panel = if (panel == "lyrics") "next" else "lyrics" }, tint = Hud.sub, active = panel == "lyrics")
                Pill(Music.sleepMinutes?.let { "Sleep in $it min" } ?: "Sleep timer", { Music.cycleSleep() }, icon = Icons.Default.Bedtime, active = Music.sleepMinutes != null)
            }
        }
    }
}
