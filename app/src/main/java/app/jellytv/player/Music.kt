package app.jellytv.player

import android.content.Context
import androidx.compose.runtime.*
import androidx.media3.common.Player
import app.jellytv.BuildConfig
import app.jellytv.MainActivity
import app.jellytv.data.JfItem
import com.personal.kiku.Asian
import com.personal.kiku.Downloads
import com.personal.kiku.Host
import com.personal.kiku.Item
import com.personal.kiku.Net
import com.personal.kiku.Pages
import com.personal.kiku.Playback
import com.personal.kiku.Store
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterNotNull

/** Background music that keeps playing while you browse the rest of the app. The playing itself is done by KikuEngine. */
object Music {
    private var ready = false
    /** Songs as this app knows them. The engine's own copy holds less. */
    private val known = HashMap<String, JfItem>()

    val queue by derivedStateOf { Playback.queue.map { i -> known[i.id]?.copy(favorite = i.liked) ?: i.shown() } }
    val index get() = Playback.index
    val playing get() = Playback.playing
    val positionMs get() = Playback.position
    val durationMs get() = Playback.duration
    val shuffle get() = Playback.shuffle
    val repeat get() = Playback.repeat
    val current get() = queue.getOrNull(index)
    val active get() = Playback.queue.isNotEmpty()

    /** Told when a song won't play. */
    var onError: (String) -> Unit = {}

    fun init(ctx: Context) {
        if (ready) return
        ready = true
        val app = ctx.applicationContext
        Host.client = BuildConfig.APP_NAME
        Host.version = BuildConfig.VERSION_NAME
        Host.icon = androidx.media3.session.R.drawable.media3_notification_small_icon
        Host.screen = MainActivity::class.java
        Host.library = false
        Store.init(app); Asian.init(app); Pages.init(app); Net.init(app); Downloads.init(app); Playback.init(app)
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            snapshotFlow { Playback.error }.filterNotNull().collect { onError(it); Playback.error = null }
        }
    }

    fun play(tracks: List<JfItem>, start: Int = 0) { known.clear(); Playback.play(tracks.map(::song), start) }
    /** Adds a song after the current one, or after the others you added. Starts playing if nothing was queued. */
    fun add(t: JfItem, next: Boolean) = Playback.enqueue(listOf(song(t)), next)

    private fun song(t: JfItem): Item { known[t.id] = t; return t.song() }

    fun toggle() = Playback.toggle()
    fun resume() = Playback.resume()
    fun pause() = Playback.pause()
    fun next() = Playback.next()
    fun prev() = Playback.prev()
    fun jumpTo(i: Int) = Playback.jump(i)
    /** Keeps the queue's copy of a song in step after its heart changes. */
    fun liked(id: String, on: Boolean) = Playback.liked(id, on)
    fun seekBy(ms: Long) = Playback.seek((Playback.exact + ms).coerceAtLeast(0))
    fun toggleShuffle() = Playback.toggleShuffle()
    fun cycleRepeat() = Playback.loop(when (repeat) {
        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    })
    fun stop() = Playback.clear()

    // Sleep timer
    private var chosen by mutableStateOf<Int?>(null)
    val sleepMinutes get() = chosen.takeIf { Playback.sleepAt != null }
    /** Off → 15 → 30 → 60 min → off. */
    fun cycleSleep() {
        chosen = when (sleepMinutes) { null -> 15; 15 -> 30; 30 -> 60; else -> null }
        Playback.sleep(chosen)
    }
}

internal fun JfItem.song() = Item(id, name, "Audio", artists.joinToString(), album = album.orEmpty(), albumId = albumId, year = year, durationMs = runtimeMs,
    liked = favorite, gain = gain, container = container, imageId = if (hasPrimary) id else primaryTagParent, lead = artists.firstOrNull())

/** A song this app didn't queue itself: one from an earlier evening, or one that autoplay added. */
internal fun Item.shown() = JfItem(id, name, "Audio", year, runTimeTicks = durationMs * 10_000, favorite = liked, artists = listOf(artist).filter { it.isNotEmpty() },
    album = album.ifEmpty { null }, albumId = albumId, hasPrimary = imageId == id, primaryTagParent = imageId.takeIf { it != id }, gain = gain, container = container)
