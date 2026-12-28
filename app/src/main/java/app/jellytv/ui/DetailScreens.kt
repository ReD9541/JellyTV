package app.jellytv.ui

import app.jellytv.data.Ref
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.jellytv.AppState
import app.jellytv.LocalApp
import app.jellytv.Screen
import app.jellytv.data.JfItem
import app.jellytv.data.Jellyfin
import app.jellytv.data.SeerrTitle
import app.jellytv.data.attempt
import app.jellytv.player.Music

@Composable
fun Backdrop(url: String?) {
    Box(Modifier.fillMaxSize()) {
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = .45f)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Hud.bg, Hud.bg.copy(alpha = .85f), Hud.bg.copy(alpha = .3f)))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Hud.bg.copy(alpha = .9f)))))
    }
}

/** Two-step confirm so a stray OK press can't delete anything. */
@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val cancelFr = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(50); cancelFr.grab() }
    TvDialog(onDismiss) {
        Panel(Modifier.reveal(fromScale = .94f).width(460.dp), pad = 24.dp) {
            Text(title, style = Hud.h2)
            Text(body, style = Hud.text, modifier = Modifier.padding(top = 8.dp, bottom = 20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Cancel", onDismiss, focusRequester = cancelFr)
                Pill(confirm, onConfirm, danger = true, icon = Icons.Default.DeleteForever)
            }
        }
    }
}

// ---------------------------------------------------------------- Jellyfin item

private data class Detail(val item: JfItem, val seasons: List<JfItem>, val children: List<JfItem>, val albums: List<JfItem>)

/** The season to show first: the one you're up to. Specials (season 0) are listed first, but only open by themselves when nothing else is left. */
private fun startSeason(all: List<JfItem>?): String? {
    val regular = all.orEmpty().filter { it.index != 0 }
    return (regular.firstOrNull { (it.unplayedCount ?: 0) > 0 } ?: all?.firstOrNull { (it.unplayedCount ?: 0) > 0 } ?: regular.firstOrNull() ?: all?.firstOrNull())?.id
}

@Composable
fun JfDetailScreen(id: String) {
    val app = LocalApp.current
    val jf = app.jf ?: return
    val scope = rememberCoroutineScope()
    var seasonId by remember { mutableStateOf<String?>(null) }
    val (d, err, retry) = rememberLoad(id) {
        val it = jf.item(id)
        when (it.type) {
            "Series" -> {
                val seasons = jf.seasons(id)
                Detail(it, seasons, emptyList(), emptyList())
            }
            "Season" -> Detail(it, emptyList(), jf.episodes(it.seriesId ?: id, id), emptyList())
            "MusicAlbum", "Playlist" -> Detail(it, emptyList(), jf.tracks(id, it.type), emptyList())
            "MusicArtist" -> Detail(it, emptyList(), emptyList(), jf.albumsByArtist(id))
            "BoxSet", "Folder", "CollectionFolder" -> Detail(it, emptyList(), jf.children(id, "SortName"), emptyList())
            else -> Detail(it, emptyList(), emptyList(), emptyList())
        }
    }
    val (episodes) = rememberLoad(d?.item?.id, seasonId ?: startSeason(d?.seasons)) {
        val sid = seasonId ?: startSeason(d?.seasons)
        if (d?.item?.type == "Series" && sid != null) jf.episodes(d.item.id, sid) else emptyList()
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Jellyseerr extras for library films/shows: trailer, collection, recommendations.
    val seerrType = when (d?.item?.type) { "Movie" -> "movie"; "Series" -> "tv"; else -> null }
    val (extra) = rememberLoad(d?.item?.tmdbId, seerrType) {
        val tm = d?.item?.tmdbId?.toIntOrNull()
        if (seerrType != null && tm != null) attempt { app.seerr?.details(seerrType, tm) }.getOrNull() else null
    }
    val (extraRecs) = rememberLoad(extra?.tmdbId) { extra?.let { app.seerr?.recommendations(it.mediaType, it.tmdbId) }.orEmpty() }
    val playFr = remember { FocusRequester() }

    if (err != null) return ErrorBox(err, retry, take = true)
    if (d == null) return Loading()
    val it = d.item
    val main = d.item
    val music = it.type in setOf("MusicAlbum", "MusicArtist", "Playlist")

    val list = rememberLazyListState()
    // Down from the seasons goes to the episode you're up to, however far down the list it is.
    val upToFr = remember { FocusRequester() }
    val upTo = episodes.orEmpty().let { all -> all.indexOfFirst { e -> e.positionTicks > 0 }.takeIf { i -> i >= 0 } ?: all.indexOfFirst { e -> !e.played }.coerceAtLeast(0) }
    fun toEpisode() {
        scope.launch {
            // Items: the header, the seasons, then the episodes.
            if (upTo > 1) list.scrollToItem(2 + upTo, -160)
            for (n in 0..5) { if (runCatching { upToFr.requestFocus() }.isSuccess) break; delay(40) }
        }
    }
    var resting by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(resting) { resting?.let { s -> delay(300); seasonId = s } }

    Box(Modifier.fillMaxSize().reveal(dy = 14.dp).keepFocus(playFr)) {
        Backdrop(jf.image(it, "Backdrop", 1080))
        LazyColumn(state = list, contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 32.dp, bottom = 40.dp)) {
            item {
                Row(Modifier.pageTop()) {
                    val art = when (it.type) {
                        "Movie" -> 160.dp to 240.dp; "Series", "Season" -> 128.dp to 192.dp
                        "Episode", "Video" -> 256.dp to 144.dp; else -> if (music) 190.dp to 190.dp else null
                    }
                    if (art != null) {
                        Box(Modifier.size(art.first, art.second).clip(RoundedCornerShape(14.dp)).background(artBrush())) {
                            jf.image(it, height = 480)?.let { u -> AsyncImage(u, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                        Spacer(Modifier.width(26.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        if (it.type == "Episode") Text(Hud.heading(it.seriesName ?: ""), style = Hud.section)
                        Text(it.name, style = Hud.h1.copy(fontSize = 34.sp, lineHeight = 36.sp), maxLines = 2)
                        Text(meta(it, d), style = Hud.data.copy(fontSize = 13.sp), modifier = Modifier.padding(top = 6.dp))
                        if (it.genres.isNotEmpty()) Text(it.genres.take(4).joinToString(" · "), style = Hud.data, modifier = Modifier.padding(top = 4.dp))
                        it.overview?.let { o -> Text(o, style = Hud.text, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp).widthIn(max = 640.dp)) }
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (it.type) {
                                "Movie", "Episode", "Video" -> {
                                    if (it.positionMs > 0) {
                                        Pill("Resume ${fmtTime(it.positionMs)}", { app.go(Screen.Video(it.id, it.positionMs)) }, primary = true, icon = Icons.Default.PlayArrow, focusRequester = playFr)
                                        Pill("From start", { app.go(Screen.Video(it.id, 0)) }, icon = Icons.Default.Replay)
                                    } else Pill("Play", { app.go(Screen.Video(it.id, 0)) }, primary = true, icon = Icons.Default.PlayArrow, focusRequester = playFr)
                                }
                                "Series" -> {
                                    Pill("Play next episode", { app.playNextEpisode(it.id) }, primary = true, icon = Icons.Default.PlayArrow, focusRequester = playFr)
                                }
                                "MusicAlbum", "Playlist" -> {
                                    Pill("Play", { app.playSongs(d.children) }, primary = true, icon = Icons.Default.PlayArrow, focusRequester = playFr)
                                    Pill("Shuffle", { app.playSongs(d.children.shuffled()) }, icon = Icons.Default.Shuffle)
                                }
                                "MusicArtist" -> {
                                    Pill("Instant mix", {
                                        scope.launch { app.playSongs(attempt { jf.instantMix(it.id) }.getOrDefault(emptyList())) }
                                    }, primary = true, icon = Icons.Default.Shuffle, focusRequester = playFr)
                                }
                                else -> Spacer(Modifier.height(0.dp))
                            }
                            if (!music) {
                                Pill(if (it.played) "Watched" else "Mark watched", {
                                    app.run(null) { jf.setPlayed(it.id, !it.played) }
                                }, icon = if (it.played) Icons.Default.CheckCircle else Icons.Default.Check, active = it.played)
                            }
                            Pill("", { app.run(null) { jf.setFavorite(it.id, !it.favorite) } },
                                icon = if (it.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, active = it.favorite)
                            extra?.trailerKey?.let { k -> Pill("Trailer", { openTrailer(ctx, k) }, icon = Icons.Default.Theaters) }
                            // Primary account only: permanently delete from the server.
                            if (app.profile?.canDelete == true && it.type in DELETABLE) {
                                Pill("Delete", { app.confirmDelete = it }, danger = true, icon = Icons.Default.Delete)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(26.dp))
            }

            if (d.seasons.isNotEmpty()) item {
                val current = seasonId ?: startSeason(d.seasons)
                LazyRow(Modifier.rowFocus(), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(6.dp)) {
                    items(d.seasons) { s ->
                        Pill(s.name, { seasonId = s.id }, active = s.id == current, modifier = Modifier
                            .onFocusChanged { f -> if (f.isFocused) resting = s.id else if (resting == s.id) resting = null }
                            .onArrow(Key.DirectionDown, !episodes.isNullOrEmpty()) { toEpisode() })
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            if (!episodes.isNullOrEmpty() || (it.type == "Season" && d.children.isNotEmpty())) {
                val eps = if (it.type == "Season") d.children else episodes!!
                items(eps, key = { e -> e.id }) { e -> EpisodeRow(e, jf, app, if (e.id == eps.getOrNull(upTo)?.id) upToFr else null) }
            }
            if (it.type in setOf("MusicAlbum", "Playlist")) items(d.children.size) { i ->
                val t = d.children[i]
                TrackRow(d.children, i, jf, app, "${t.index ?: i + 1}", t.artists.takeIf { a -> a != main.artists }?.joinToString())
            }
            val cast = it.people.filter { p -> p.type == "Actor" || p.type == "GuestStar" }.take(30)
            val crew = it.people.filter { p -> p.type in setOf("Director", "Writer", "Producer", "Composer") }.distinctBy { p -> p.id }.take(10)
            if (cast.isNotEmpty()) item {
                ShelfRow("Cast", "${cast.size}", cast) { p ->
                    PersonCard(p.name, p.role, if (p.hasImage) jf.personImage(p.id) else null, { app.go(Screen.JfPerson(p.id, p.name)) })
                }
            }
            if (crew.isNotEmpty()) item {
                ShelfRow("Crew", null, crew) { p ->
                    PersonCard(p.name, p.type, if (p.hasImage) jf.personImage(p.id) else null, { app.go(Screen.JfPerson(p.id, p.name)) })
                }
            }
            extra?.collection?.let { c -> item { CollectionBanner(c, app) } }
            if (extra != null) item {
                ChipRow("Genres & ${if (extra.mediaType == "tv") "networks" else "studios"}",
                    extra.genreIds.map { (gid, n) -> n to { app.go(Screen.SeerrBrowse("genre", extra.mediaType, gid, n)) } } +
                        extra.studios.map { st -> st.name to { app.go(Screen.SeerrBrowse(if (extra.mediaType == "tv") "network" else "studio", extra.mediaType, st.id, st.name)) } })
            }
            if (!extraRecs.isNullOrEmpty()) item { ShelfRow("Recommended", null, extraRecs) { r -> SeerrPoster(r, app) } }
            if (d.albums.isNotEmpty()) item { ShelfRow("Albums", "${d.albums.size}", d.albums) { a -> JfPoster(a, jf, app, 140.dp) } }
            if (it.type in setOf("BoxSet", "Folder", "CollectionFolder") && d.children.isNotEmpty())
                item { ShelfRow("Contents", "${d.children.size}", d.children) { a -> JfPoster(a, jf, app) } }
        }
    }
}

private fun meta(it: JfItem, d: Detail): String = listOfNotNull(
    it.epCode(),
    it.year?.toString(),
    it.officialRating,
    it.runTimeTicks.takeIf { t -> t > 0 && it.type in setOf("Movie", "Episode") }?.let { _ -> fmtRuntime(it.runtimeMs) },
    it.communityRating?.let { r -> "★ %.1f".format(r) },
    d.seasons.size.takeIf { s -> s > 0 }?.let { s -> "$s season" + if (s > 1) "s" else "" },
    if (it.type == "MusicAlbum") it.artists.joinToString() else null,
    if (it.type == "MusicAlbum") "${d.children.size} songs · ${fmtRuntime(d.children.sumOf { t -> t.runtimeMs })}" else null,
).joinToString(" · ")

@Composable
private fun EpisodeRow(e: JfItem, jf: Jellyfin, app: AppState, fr: FocusRequester?) {
    Box(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Focusable({ app.go(Screen.Video(e.id, e.positionMs)) }, Modifier.fillMaxWidth(), RoundedCornerShape(14.dp), scaleOnFocus = 1.01f, focusRequester = fr,
            onLongClick = { app.menu = libraryMenu(app, e) }) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(160.dp, 90.dp).clip(RoundedCornerShape(10.dp)).background(artBrush())) {
                    jf.image(e, height = 240)?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    if (e.positionTicks > 0 && e.runTimeTicks > 0) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Hud.track)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(e.positionTicks.toFloat() / e.runTimeTicks).background(Hud.prog))
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${e.index ?: ""}. ${e.name}", style = Hud.label.copy(fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                        if (e.played) Text("  ✓", style = Hud.label.copy(color = Hud.good))
                    }
                    Text(listOfNotNull(e.epCode(), fmtRuntime(e.runtimeMs)).joinToString(" · "), style = Hud.data)
                    e.overview?.let { Text(it, style = Hud.text.copy(fontSize = 13.sp), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Jellyseerr title

@Composable
fun SeerrDetailScreen(type: String, tmdbId: Int) {
    val app = LocalApp.current
    val s = app.seerr ?: return
    val (t, err, retry) = rememberLoad(type, tmdbId) { s.details(type, tmdbId)!! }
    val (recs) = rememberLoad(type, tmdbId) { s.recommendations(type, tmdbId) }
    val (similar) = rememberLoad(type, tmdbId) { s.similar(type, tmdbId) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    val fr = remember { FocusRequester() }

    if (err != null) return ErrorBox(err, retry, take = true)
    if (t == null) return Loading()

    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize().reveal(dy = 14.dp).keepFocus(fr)) {
        Backdrop(t.backdropUrl)
        LazyColumn(state = list, contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 32.dp, bottom = 40.dp)) {
            item {
                Row(Modifier.pageTop()) {
                    Box(Modifier.size(160.dp, 240.dp).clip(RoundedCornerShape(14.dp)).background(artBrush())) {
                        t.posterUrl?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                    Spacer(Modifier.width(28.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = Hud.h1.copy(fontSize = 34.sp, lineHeight = 36.sp), maxLines = 2)
                        t.tagline?.let { Text(it, style = Hud.text.copy(color = Hud.acc)) }
                        Text(listOfNotNull(if (type == "tv") "Series" else "Film", t.year, t.runtime?.let { fmtRuntime(it * 60_000L) }, t.seasons.size.takeIf { it > 0 }?.let { "$it seasons" },
                            t.rating?.let { "★ %.1f".format(it) }).joinToString(" · "), style = Hud.data.copy(fontSize = 13.sp), modifier = Modifier.padding(top = 6.dp))
                        if (t.genres.isNotEmpty()) Text(t.genres.take(4).joinToString(" · "), style = Hud.data, modifier = Modifier.padding(top = 4.dp))
                        t.overview?.let { Text(it, style = Hud.text, maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp).widthIn(max = 640.dp)) }
                        if (t.crew.isNotEmpty()) Text(t.crew.groupBy { it.role }.entries.take(3).joinToString("   ") { (role, ps) -> "$role: ${ps.joinToString { it.name }}" },
                            style = Hud.data, modifier = Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (t.status == 5 || t.status == 4) {
                                Pill("Watch in library", { app.openInLibrary(t.title, type, t.tmdbId) }, primary = true, icon = Icons.Default.PlayArrow, focusRequester = fr)
                            }
                            if (t.requestable) {
                                Pill(t.askLabel, { app.request(t) },
                                    primary = t.status !in 2..4, icon = Icons.Default.Add, focusRequester = if (t.status == 4) null else fr)
                            } else if (t.status != 5 && t.status != 4) {
                                Pill(t.statusLabel ?: "Requested", {}, active = true, icon = Icons.Default.Schedule, focusRequester = fr)
                            }
                            t.trailerKey?.let { k -> Pill("Trailer", { openTrailer(ctx, k) }, icon = Icons.Default.Theaters) }
                            if (app.profile?.canDelete == true && t.mediaId != null && t.status >= 2) {
                                Pill("Delete", { confirmDelete = true }, danger = true, icon = Icons.Default.Delete)
                            }
                            // Every other status is already clear from the buttons.
                            if (t.requestable && t.status in 2..4 || t.status == 4) Text(t.statusLabel.orEmpty(), style = Hud.data.copy(color = Hud.warn))
                        }
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
            if (t.cast.isNotEmpty()) item { CastRow("Cast", t.cast, app) }
            if (t.crew.isNotEmpty()) item { CastRow("Crew", t.crew, app) }
            t.collection?.let { c -> item { CollectionBanner(c, app) } }
            item {
                ChipRow("Genres & ${if (type == "tv") "networks" else "studios"}",
                    t.genreIds.map { (id, n) -> n to { app.go(Screen.SeerrBrowse("genre", type, id, n)) } } +
                        t.studios.map { st -> st.name to { app.go(Screen.SeerrBrowse(if (type == "tv") "network" else "studio", type, st.id, st.name)) } })
            }
            if (!recs.isNullOrEmpty()) item { ShelfRow("Recommended", null, recs) { SeerrPoster(it, app) } }
            if (!similar.isNullOrEmpty()) item { ShelfRow("Similar", null, similar) { SeerrPoster(it, app) } }
        }
    }

    if (confirmDelete) ConfirmDialog(
        "Delete “${t.title}”?",
        "Removes it from Radarr/Sonarr and deletes the files on ${app.serverName}, then clears it in Jellyseerr so it can be requested again. This can't be undone.",
        "Delete forever",
        onConfirm = {
            confirmDelete = false
            app.run("Deleted ${t.title}") { s.deleteMedia(t.mediaId!!) }
        },
        onDismiss = { confirmDelete = false },
    )
}

@Composable
fun CollectionBanner(c: Ref, app: AppState) {
    Focusable({ app.go(Screen.SeerrCollection(c.id)) }, Modifier.fillMaxWidth().padding(vertical = 8.dp).height(100.dp), RoundedCornerShape(Hud.look.radius), scaleOnFocus = 1.02f) {
        c.imageUrl?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = .3f) }
        Row(Modifier.fillMaxSize().padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Part of a collection", style = Hud.data.copy(color = Hud.acc))
                Text(c.name, style = Hud.h2.copy(fontSize = 22.sp))
            }
            Text("View all", style = Hud.label.copy(color = Hud.acc))
        }
    }
    Spacer(Modifier.height(14.dp))
}
