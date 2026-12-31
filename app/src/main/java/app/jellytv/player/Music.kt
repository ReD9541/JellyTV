package app.jellytv.player

import android.content.Context
import app.jellytv.BuildConfig
import app.jellytv.MainActivity
import app.jellytv.data.JfItem
import com.personal.kiku.*

/** Starts the music engine. Everything you see of music is drawn by its TV screens, see ui/MusicKit.kt. */
object Music {
    private var ready = false
    fun init(ctx: Context) {
        if (ready) return
        ready = true
        val app = ctx.applicationContext
        // The server lists the music as "Kiku", so your other devices recognise it. Films keep this app's own name.
        Host.version = BuildConfig.VERSION_NAME
        Host.icon = androidx.media3.session.R.drawable.media3_notification_small_icon
        Host.screen = MainActivity::class.java
        Host.library = false; Host.saves = false; Host.joins = false
        Store.init(app); Asian.init(app); Pages.init(app); Net.init(app); Downloads.init(app); Playback.init(app); Connect.init()
    }
}

val JfItem.isMusic get() = type in setOf("Audio", "MusicAlbum", "MusicArtist", "Playlist")

/** Enough of an album, artist or playlist to open its page; the engine loads the rest. */
internal fun JfItem.item() = Item(id, name, type, artists.joinToString(), album = album.orEmpty(), albumId = albumId, year = year, durationMs = runtimeMs,
    liked = favorite, gain = gain, container = container, imageId = if (hasPrimary) id else primaryTagParent, lead = artists.firstOrNull())
