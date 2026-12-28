package app.jellytv.player

import android.content.Context
import androidx.compose.runtime.*
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import kotlinx.coroutines.*
import app.jellytv.data.JfItem
import app.jellytv.data.Jellyfin

/** Background music queue that keeps playing while you browse the rest of the app. */
object Music {
    private var player: ExoPlayer? = null
    private var jf: Jellyfin? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ticker: Job? = null

    var queue by mutableStateOf<List<JfItem>>(emptyList()); private set
    var index by mutableIntStateOf(0); private set
    var playing by mutableStateOf(false); private set
    var positionMs by mutableLongStateOf(0L); private set
    var durationMs by mutableLongStateOf(0L); private set
    var shuffle by mutableStateOf(false); private set
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF); private set

    val current get() = queue.getOrNull(index)
    val active get() = queue.isNotEmpty()

    private val http = androidx.media3.datasource.DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)

    /** Told when a song won't play. */
    var onError: (String) -> Unit = {}

    fun init(ctx: Context) {
        if (player != null) return
        player = ExoPlayer.Builder(ctx.applicationContext)
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(http))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .build().apply {
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying; report() }
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        if (mediaItem == null) return
                        index = currentMediaItemIndex
                        current?.let { jf?.let { j -> scope.launch { j.reportStart(it.id, 0, null, "DirectStream") } } }
                    }
                    override fun onPlayerError(error: PlaybackException) { onError("Couldn't play ${current?.name ?: "that song"}") }
                    override fun onEvents(player: Player, events: Player.Events) { sync() }
                })
            }
        // Lets the system, Bluetooth buttons and voice assistants control the music.
        player?.let { MediaSession.Builder(ctx.applicationContext, it).setId("music").build() }
        ticker = scope.launch { while (true) { sync(); delay(500) } }
    }

    private fun sync() {
        val p = player ?: return
        positionMs = p.currentPosition
        durationMs = p.duration.takeIf { it > 0 } ?: (current?.runtimeMs ?: 0)
        shuffle = p.shuffleModeEnabled
        repeat = p.repeatMode
    }

    private fun report() {
        val j = jf ?: return; val c = current ?: return
        scope.launch { j.reportProgress(c.id, positionMs, null, !playing) }
    }

    fun play(client: Jellyfin, tracks: List<JfItem>, start: Int = 0) {
        val p = player ?: return
        if (tracks.isEmpty()) return
        jf = client
        http.setDefaultRequestProperties(client.auth())
        queue = tracks
        index = start
        p.setMediaItems(tracks.map { mediaItem(client, it) }, start, 0)
        p.prepare()
        p.play()
    }

    /** Adds a song after the current one, or at the end. Starts playing if nothing was queued. */
    fun add(client: Jellyfin, t: JfItem, next: Boolean) {
        val p = player ?: return
        if (!active) return play(client, listOf(t))
        val at = if (next) index + 1 else queue.size
        queue = queue.toMutableList().apply { add(at, t) }
        p.addMediaItem(at, mediaItem(client, t))
    }

    private fun mediaItem(client: Jellyfin, t: JfItem) = MediaItem.Builder().setMediaId(t.id).setUri(client.audioUrl(t.id))
        .setMediaMetadata(MediaMetadata.Builder().setTitle(t.name).setArtist(t.artists.joinToString()).build())
        .build()

    fun toggle() { if (player?.isPlaying == true) pause() else resume() }
    fun resume() {
        val p = player ?: return
        // After the last song, Play starts the queue again.
        if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition(p.currentTimeline.getFirstWindowIndex(p.shuffleModeEnabled).coerceAtLeast(0))
        p.prepare() // does nothing unless an error stopped the player
        p.play()
    }
    fun next() { player?.let { it.seekToNextMediaItem(); it.prepare() } }
    fun prev() { player?.let { if (it.currentPosition > 4000) it.seekTo(0) else it.seekToPreviousMediaItem(); it.prepare() } }
    fun jumpTo(i: Int) { player?.let { it.seekTo(i, 0); it.prepare(); it.play() } }

    /** Keeps the queue's copy of a song in step after its heart changes. */
    fun liked(id: String, on: Boolean) { queue = queue.map { if (it.id == id) it.copy(favorite = on) else it } }
    fun seekBy(ms: Long) { player?.let { it.seekTo((it.currentPosition + ms).coerceAtLeast(0)) } }
    fun toggleShuffle() { player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        player?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }
    fun pause() { player?.pause() }

    fun stop() {
        val c = current; val j = jf; val at = positionMs
        // Emptied first, so what the player says while stopping isn't reported as playing.
        queue = emptyList(); index = 0; playing = false
        player?.stop(); player?.clearMediaItems()
        if (c != null && j != null) scope.launch { j.reportStop(c.id, at, null) }
    }

    // Sleep timer
    private var sleepJob: Job? = null
    var sleepAt by mutableStateOf<Long?>(null); private set
    var sleepMinutes by mutableStateOf<Int?>(null); private set
    /** Off → 15 → 30 → 60 min → off. */
    fun cycleSleep() {
        val m = when (sleepMinutes) { null -> 15; 15 -> 30; 30 -> 60; else -> null }
        sleepMinutes = m
        sleepJob?.cancel()
        sleepAt = m?.let { System.currentTimeMillis() + it * 60_000L }
        if (m != null) sleepJob = scope.launch { delay(m * 60_000L); pause(); sleepAt = null; sleepMinutes = null }
    }
}
