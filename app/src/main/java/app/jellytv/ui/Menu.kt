package app.jellytv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import app.jellytv.AppState
import app.jellytv.Screen
import app.jellytv.data.JfItem
import app.jellytv.data.SeerrTitle
import app.jellytv.player.Music

class MenuAction(val label: String, val danger: Boolean = false, val run: () -> Unit)
class QuickMenu(val title: String, val detail: String?, val image: String?, val actions: List<MenuAction>)

/**
 * A dialog at the app's own scale. It ignores the remote until a fresh press, so letting go of the
 * OK button that opened it can't choose its first item.
 */
@Composable
fun TvDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalDensity provides density, LocalTyping provides {}) {
            val fresh = remember { booleanArrayOf(false) }
            Box(Modifier.onPreviewKeyEvent { e ->
                Idle.touch() // a dialog is a window of its own, so its keys don't pass through the activity
                if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) fresh[0] = true
                !fresh[0]
            }) { content() }
        }
    }
}

/** Draws the hold-OK menu and the delete question, whichever screen asked for them. */
@Composable
fun AppDialogs(app: AppState) {
    app.seasonsOf?.let { SeasonPicker(app, it) }
    app.menu?.let { m ->
        val first = remember(m) { FocusRequester() }
        LaunchedEffect(m) { delay(60); first.grab() }
        TvDialog({ app.menu = null }) {
            Panel(Modifier.reveal(fromScale = .94f).width(340.dp), pad = 16.dp) {
                Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (m.image != null) {
                        AsyncImage(m.image, null, Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(artBrush()), contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(12.dp))
                    }
                    Column {
                        Text(m.title, style = Hud.h2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!m.detail.isNullOrBlank()) Text(m.detail, style = Hud.data, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                m.actions.forEachIndexed { i, a ->
                    Focusable({ app.menu = null; a.run() }, Modifier.fillMaxWidth(), RoundedCornerShape(12.dp),
                        color = Hud.card.copy(alpha = 0f), focusRequester = if (i == 0) first else null, scaleOnFocus = 1.01f, edge = false) {
                        Text(a.label, style = Hud.label.copy(color = if (a.danger) Hud.bad else Hud.ink),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                    }
                }
            }
        }
    }
    app.confirmDelete?.let { target ->
        ConfirmDialog(
            "Delete “${target.name}”?",
            "This permanently removes the files from ${app.serverName}" +
                (if (target.type == "Series") ", including every season and episode." else ".") +
                " If Jellyseerr is tracking it, it's also removed from Radarr or Sonarr so it won't download again. This can't be undone.",
            "Delete forever",
            onConfirm = { app.confirmDelete = null; app.delete(target) },
            onDismiss = { app.confirmDelete = null },
        )
    }
}

/** What holding OK on something from the library offers. The first action is what a normal press leads to. */
fun libraryMenu(app: AppState, it: JfItem): QuickMenu? {
    val jf = app.jf ?: return null
    fun changed(msg: String, block: suspend () -> Unit) = app.run(msg, block)
    val acts = buildList {
        when (it.type) {
            "Movie", "Episode", "Video" -> {
                if (it.positionMs > 0) {
                    add(MenuAction("Resume at ${fmtTime(it.positionMs)}") { app.go(Screen.Video(it.id, it.positionMs)) })
                    add(MenuAction("Start from the beginning") { app.go(Screen.Video(it.id, 0)) })
                } else add(MenuAction("Play") { app.go(Screen.Video(it.id, 0)) })
            }
            "Series" -> add(MenuAction("Play next episode") { app.playNextEpisode(it.id) })
            "MusicAlbum", "Playlist" -> {
                add(MenuAction("Play") { app.playAlbum(it, false) })
                add(MenuAction("Shuffle") { app.playAlbum(it, true) })
            }
            "Audio" -> {
                add(MenuAction("Play") { Music.play(jf, listOf(it)); app.go(Screen.NowPlaying) })
                add(MenuAction("Play next") { Music.add(jf, it, next = true); app.say("${it.name} plays next") })
                add(MenuAction("Add to queue") { Music.add(jf, it, next = false); app.say("Added ${it.name}") })
            }
        }
        if (it.type in setOf("Movie", "Episode", "Video", "Series", "Season"))
            add(MenuAction(if (it.played) "Mark unwatched" else "Mark watched") {
                changed(if (it.played) "Marked unwatched" else "Marked watched") { jf.setPlayed(it.id, !it.played) }
            })
        if (it.type == "Episode" && it.seriesId != null) add(MenuAction("Mark watched up to here") { app.watchedUpTo(it) })
        // Hearted films and shows are My list; for music a heart is just a like.
        val listed = it.type in setOf("Movie", "Series")
        val off = if (listed) "Remove from My list" else "Unlike"
        val on = if (listed) "Add to My list" else "Like"
        if (it.type != "Episode") add(MenuAction(if (it.favorite) off else on) {
            changed(if (listed) (if (it.favorite) "Removed from My list" else "Added to My list") else if (it.favorite) "Unliked" else "Liked") { jf.setFavorite(it.id, !it.favorite); Music.liked(it.id, !it.favorite) }
        })
        if (it.type != "Audio") add(MenuAction("Open its page") { app.go(Screen.JfDetail(it.id)) })
        if (it.type == "Episode" && it.seriesId != null) add(MenuAction("Open the show") { app.go(Screen.JfDetail(it.seriesId)) })
        if (it.type == "Audio" && it.albumId != null) add(MenuAction("Open the album") { app.go(Screen.JfDetail(it.albumId)) })
        if (app.profile?.canDelete == true && it.type in DELETABLE) add(MenuAction("Delete", danger = true) { app.confirmDelete = it })
    }
    val detail = if (it.type == "Episode") listOfNotNull(it.epCode(), it.name).joinToString(" · ") else it.subtitle
    return QuickMenu(it.seriesName?.takeIf { _ -> it.type == "Episode" } ?: it.name, detail, jf.image(it, height = 240), acts)
}

fun requestMenu(app: AppState, t: SeerrTitle): QuickMenu? {
    if (app.seerr == null) return null
    return QuickMenu(t.title, listOfNotNull(if (t.mediaType == "tv") "Series" else "Film", t.year).joinToString(" · "), t.posterUrl, buildList {
        if (t.status == 5 || t.status == 4) add(MenuAction("Watch") { app.openInLibrary(t.title, t.mediaType, t.tmdbId) })
        if (t.requestable) add(MenuAction(t.askLabel) { app.request(t) })
        add(MenuAction("Open its page") { app.go(Screen.SeerrDetail(t.mediaType, t.tmdbId)) })
    })
}

val DELETABLE = setOf("Movie", "Series", "Season", "Episode", "MusicAlbum", "Audio", "Video")
