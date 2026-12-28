package app.jellytv.ui

import android.animation.ValueAnimator
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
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
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class Tab(val label: String) { Home("Home"), Movies("Movies"), Shows("Shows"), Music("Music"), Discover("Discover"), Requests("Requests"), Search("Search") }

/** Remembered across screens so Back from a detail page returns to the same tab. */
private var lastTab by mutableStateOf(Tab.Home)
private var lastQuery by mutableStateOf("")

/** Which way the tabs were last crossed: new content slides in from that side. */
private var tabSide = 0

@Composable
private fun Modifier.tabReveal() = reveal(dx = (40 * tabSide).dp)

/** Counts up when Back jumps from deep in a tab to its top. */
private var toTop by mutableIntStateOf(0)

@Composable
private fun rememberTabList() = rememberLazyListState().also { st ->
    val at = remember { toTop }
    LaunchedEffect(toTop) { if (toTop != at) st.scrollToItem(0) }
}
@Composable
private fun rememberTabGrid() = rememberLazyGridState().also { st ->
    val at = remember { toTop }
    LaunchedEffect(toTop) { if (toTop != at) st.scrollToItem(0) }
}

/** The next person starts on Home, without the last one's search. */
fun forgetTabs() { lastTab = Tab.Home; lastQuery = ""; tabSide = 0 }

private fun openTab(t: Tab) {
    if (t == lastTab) return
    tabSide = if (t > lastTab) 1 else -1
    lastTab = t
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MainScreen() {
    val app = LocalApp.current
    if (app.jf == null) { LaunchedEffect(Unit) { app.reset(Screen.Profiles) }; return }
    val tabFrs = remember { Tab.entries.associateWith { FocusRequester() } }
    val gearFr = remember { FocusRequester() }
    // Home always stays; the others can be hidden in Settings.
    val tabs = Tab.entries.filter { it.name !in app.prefs.hiddenTabs && (app.seerr != null || it != Tab.Discover && it != Tab.Requests) }
    var wanted by remember { mutableStateOf(lastTab) } // where ◀ ▶ have got to
    var landed by remember { mutableStateOf<Tab?>(null) } // the tab with the highlight
    var inBar by remember { mutableStateOf(true) }
    LaunchedEffect(tabs) { if (lastTab !in tabs) lastTab = Tab.Home }
    LaunchedEffect(lastTab) { wanted = lastTab }
    // A tab opens once you rest on it, so passing over tabs doesn't load each one.
    LaunchedEffect(wanted) { if (wanted != lastTab) { delay(300); openTab(wanted) } }
    // When the highlighted thing on a page disappears, Android puts the highlight on the first tab; send it to the open one.
    LaunchedEffect(landed) { if (landed != null && landed != wanted) runCatching { tabFrs[wanted]!!.requestFocus() } }
    fun moveTo(t: Tab) { wanted = t; runCatching { tabFrs[t]!!.requestFocus() } }
    LaunchedEffect(Unit) {
        if (!app.store.holdTipSeen) { delay(5000); app.store.holdTipSeen = true; app.say("Hold OK on any title for more") }
    }
    // Back: up to the tabs, then Home, then press twice to leave the app.
    var exitArmed by remember { mutableStateOf(false) }
    LaunchedEffect(exitArmed) { if (exitArmed) { delay(2500); exitArmed = false } }
    androidx.activity.compose.BackHandler(enabled = LocalShowing.current && (!inBar || lastTab != Tab.Home || !exitArmed)) {
        if (!inBar) { toTop++; runCatching { tabFrs[lastTab]!!.requestFocus() } }
        else if (lastTab != Tab.Home) { openTab(Tab.Home); moveTo(Tab.Home) }
        else { exitArmed = true; app.say("Press back again to exit") }
    }

    Column(Modifier.fillMaxSize().keepFocus(tabFrs[lastTab]!!)) {
        // ---------- top bar
        // The full bar nearly fills the 960dp TV width, so while music is loaded the tabs tighten
        // and the clock gives its place to the now-playing pill.
        val compact = Music.active
        Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 16.dp, bottom = 8.dp)
            .onFocusChanged { inBar = it.hasFocus },
            verticalAlignment = Alignment.CenterVertically) {
            Logo()
            Spacer(Modifier.width(18.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Hud.card).border(1.dp, Hud.edge, RoundedCornerShape(50)).padding(7.dp)
                    .focusRestorer { tabFrs[lastTab]!! },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tabs.forEachIndexed { i, t ->
                    Pill(if (compact && t == Tab.Search) "" else t.label, { openTab(t) }, active = lastTab == t, focusRequester = tabFrs[t],
                        modifier = Modifier.onFocusChanged { if (it.isFocused) landed = t else if (landed == t) landed = null }
                            // Straight down before the tab has opened: open it instead of landing in the old one.
                            .onArrow(Key.DirectionDown, lastTab != t) { openTab(t) }
                            .onArrow(Key.DirectionLeft, i == 0) { gearFr.requestFocus() }
                            .onPreviewKeyEvent { e ->
                                val to = when (e.key) { Key.DirectionLeft -> tabs.getOrNull(i - 1); Key.DirectionRight -> tabs.getOrNull(i + 1); else -> null }
                                if (to != null && e.type == KeyEventType.KeyDown) { moveTo(to); true } else false
                            },
                        icon = if (t == Tab.Search) Icons.Default.Search else null,
                        hPad = if (compact) 13.dp else 16.dp, bare = true)
                }
            }
            Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
                if (compact) NowPlayingPill(app)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Focusable({ app.signOut() }, Modifier.size(40.dp), CircleShape, color = Hud.high, scaleOnFocus = 1.03f, edge = false) {
                    Text(app.profile?.name?.take(1)?.uppercase() ?: "?", style = Hud.section.copy(fontSize = 17.sp, color = Hud.ink), modifier = Modifier.align(Alignment.Center))
                    app.profile?.takeIf { it.hasImage }?.let { p -> AsyncImage(app.jf?.userImage(p.id), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                RoundIcon(Icons.Default.Settings, "Settings", { app.go(Screen.Settings) }, size = 40.dp, focusRequester = gearFr,
                    modifier = Modifier.onArrow(Key.DirectionRight) { moveTo(tabs.first()) })
            }
            if (!compact) { Spacer(Modifier.width(16.dp)); Clock() }
        }
        Box(Modifier.fillMaxSize()) {
            when (lastTab) {
                Tab.Home -> HomeTab()
                Tab.Movies -> LibraryGrid("Movie", "Movies")
                Tab.Shows -> LibraryGrid("Series", "Shows")
                Tab.Music -> MusicTab()
                Tab.Discover -> DiscoverTab()
                Tab.Requests -> RequestsTab()
                Tab.Search -> SearchTab()
            }
        }
    }
}

@Composable
private fun NowPlayingPill(app: AppState) {
    val t = Music.current ?: return
    Focusable({ app.go(Screen.NowPlaying) }, Modifier.height(48.dp).widthIn(max = 260.dp), RoundedCornerShape(50), scaleOnFocus = 1.03f, onLongClick = { Music.toggle() }) {
        Row(Modifier.padding(4.dp).padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(artBrush())) {
                app.jf?.image(t, height = 120)?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f, false)) {
                Text(t.name, style = Hud.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(fmtTime(Music.positionMs), t.artists.firstOrNull()).joinToString(" · "), style = Hud.data.copy(fontSize = 11.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Icon(if (Music.playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Hud.ink)
        }
    }
}

/** Load something once per screen, with error + retry. When the library changes it reloads quietly, keeping your place. */
@Composable
fun <T> rememberLoad(vararg keys: Any?, block: suspend () -> T): Triple<T?, String?, () -> Unit> {
    var data by remember(*keys) { mutableStateOf<T?>(null) }
    var err by remember(*keys) { mutableStateOf<String?>(null) }
    var n by remember(*keys) { mutableIntStateOf(0) }
    LaunchedEffect(*keys, n, LocalApp.current.dataVersion) {
        err = null
        attempt { block() }.onSuccess { data = it }.onFailure { if (data == null) err = it.message ?: "Something went wrong" }
    }
    return Triple(data, err, { n++ })
}

fun openItem(app: AppState, it: JfItem) {
    when (it.type) {
        "Episode", "Movie", "Video" -> app.go(Screen.JfDetail(it.id))
        "Audio" -> app.jf?.let { j -> Music.play(j, listOf(it)); app.go(Screen.NowPlaying) }
        else -> app.go(Screen.JfDetail(it.id))
    }
}

@Composable
fun JfPoster(it: JfItem, jf: Jellyfin, app: AppState, width: androidx.compose.ui.unit.Dp = 120.dp, wide: Boolean = false) {
    val img = if (wide) jf.image(it, if (it.type == "Episode") "Primary" else "Backdrop", 360) ?: jf.image(it, height = 360)
    else jf.image(it, height = 360)
    PosterCard(
        if (it.type == "Episode" && wide) (it.seriesName ?: it.name) else it.name,
        if (it.type == "Episode" && wide) listOfNotNull(it.epCode(), it.name).joinToString(" · ") else it.subtitle,
        img, { openItem(app, it) }, width = width,
        aspect = if (wide) 16f / 9f else if (it.type in setOf("MusicAlbum", "Audio", "MusicArtist", "Playlist")) 1f else 2f / 3f,
        progress = if (it.positionTicks > 0 && it.runTimeTicks > 0) it.positionTicks.toFloat() / it.runTimeTicks else 0f,
        badge = it.unplayedCount?.takeIf { c -> c > 0 }?.toString() ?: if (it.played) "✓" else null,
        onLongClick = { app.menu = libraryMenu(app, it) },
    )
}

// ---------------------------------------------------------------- Home

private data class HomeData(
    val resume: List<JfItem>, val nextUp: List<JfItem>, val movies: List<JfItem>, val shows: List<JfItem>, val albums: List<JfItem>,
    val mine: List<JfItem>,
)

@Composable
private fun HomeTab() {
    val app = LocalApp.current
    val jf = app.jf ?: return
    val (d, err, retry) = rememberLoad(jf) {
        HomeData(
            attempt { jf.resume() }.getOrDefault(emptyList()),
            attempt { jf.nextUp() }.getOrDefault(emptyList()),
            jf.latest(types = "Movie"),
            attempt { jf.latest(types = "Series") }.getOrDefault(emptyList()),
            attempt { jf.latest(types = "MusicAlbum", limit = 20) }.getOrDefault(emptyList()),
            attempt { jf.myList() }.getOrDefault(emptyList()),
        )
    }
    val me = app.seerrUser
    val (arrived) = rememberLoad(app.seerr, me) {
        val since = LocalDate.now().minusDays(60).toString()
        if (me == null) emptyList() else attempt { app.seerr?.requests(me).orEmpty() }.getOrDefault(emptyList())
            .filter { it.requestedBy == me.name && it.createdAt >= since }.mapNotNull { it.title }.filter { it.status == 5 || it.status == 4 }.distinctBy { it.mediaType to it.tmdbId }
    }
    if (err != null) return ErrorBox(err, retry)
    if (d == null) return Loading()
    val showing = LocalShowing.current
    val ready = remember(arrived, showing) { arrived.orEmpty().filter { "${it.mediaType}${it.tmdbId}" !in app.prefs.opened }.take(12) }
    val featured = remember(d) { (d.resume.take(5) + d.nextUp).distinctBy { it.seriesId ?: it.id }.take(6) }
    LazyColumn(Modifier.tabReveal(), rememberTabList(), contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 40.dp)) {
        if (featured.isNotEmpty()) item { Hero(featured, jf, app) }
        item { ShelfRow("Continue watching", "${d.resume.size}", d.resume) { JfPoster(it, jf, app, 220.dp, wide = true) } }
        item { ShelfRow("Next up", null, d.nextUp) { JfPoster(it, jf, app, 220.dp, wide = true) } }
        item { ShelfRow("Ready to watch", null, ready) { t ->
            PosterCard(t.title, listOfNotNull(if (t.mediaType == "tv") "Series" else "Film", t.year).joinToString(" · "), t.posterUrl,
                { app.openInLibrary(t.title, t.mediaType, t.tmdbId) }, onLongClick = { app.menu = requestMenu(app, t) })
        } }
        item { ShelfRow("My list", null, d.mine) { JfPoster(it, jf, app) } }
        val off = app.prefs.hiddenTabs
        if (Tab.Movies.name !in off) item { ShelfRow("Recently added films", null, d.movies) { JfPoster(it, jf, app) } }
        if (Tab.Shows.name !in off) item { ShelfRow("Recently added shows", null, d.shows) { JfPoster(it, jf, app) } }
        if (Tab.Music.name !in off) item { ShelfRow("Recently added music", null, d.albums) { JfPoster(it, jf, app, 130.dp) } }
    }
}

/**
 * Featured titles. Moves on by itself until you focus it; then ▶ past Details and ◀ before Resume turn the page.
 */
@Composable
private fun Hero(items: List<JfItem>, jf: Jellyfin, app: AppState) {
    var index by remember(items) { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    var focused by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val item = items[index]
    fun art(i: JfItem) = jf.image(i, "Backdrop", 720) ?: jf.image(i, height = 720)
    fun turn(by: Int) { forward = by > 0; index = (index + by).mod(items.size) }

    val showing = LocalShowing.current
    LaunchedEffect(index, focused, items, showing, app.prefs.bannerTurns) {
        if (items.size < 2) return@LaunchedEffect
        // Have the next picture ready before it's needed.
        art(items[(index + 1) % items.size])?.let { ctx.imageLoader.enqueue(ImageRequest.Builder(ctx).data(it).build()) }
        if (!focused && showing && app.prefs.bannerTurns && ValueAnimator.areAnimatorsEnabled()) { delay(9000); turn(1) }
    }

    Box(Modifier.fillMaxWidth().height(222.dp).padding(bottom = 18.dp).clip(RoundedCornerShape(Hud.look.radius)).background(Hud.card).border(1.dp, Hud.edge, RoundedCornerShape(Hud.look.radius))
        .onFocusChanged { focused = it.hasFocus }) {
        Crossfade(item, animationSpec = tween(700), label = "art") { i ->
            AsyncImage(art(i), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = .8f)
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Hud.card, Hud.card.copy(alpha = .8f), Hud.card.copy(alpha = 0f)))))
        Column(Modifier.align(Alignment.CenterStart).padding(26.dp)) {
            AnimatedContent(item, label = "title", transitionSpec = {
                val side = if (forward) 1 else -1
                (fadeIn(tween(350, 120)) + slideInHorizontally(tween(450)) { side * it / 12 }) togetherWith fadeOut(tween(160)) using null
            }) { i ->
                Column(Modifier.widthIn(max = 600.dp)) {
                    Text(if (i.positionMs > 0) "Continue watching" else "Next up", style = Hud.data.copy(color = Hud.acc))
                    Text(i.seriesName ?: i.name, style = Hud.hero,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    val left = (i.runtimeMs - i.positionMs).coerceAtLeast(0)
                    Text(listOfNotNull(i.epCode(), if (i.type == "Episode") i.name else i.year?.toString(),
                        if (i.positionMs > 0) "${fmtRuntime(left)} left" else null).joinToString(" · "),
                        style = Hud.data.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                }
            }
            Row(Modifier.rowEnds(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill(if (item.positionMs > 0) "Resume${item.epCode()?.let { c -> " " + c.replace("E", " E") } ?: ""}" else "Play",
                    { app.go(Screen.Video(item.id, item.positionMs)) }, primary = true, icon = Icons.Default.PlayArrow,
                    modifier = Modifier.onArrow(Key.DirectionLeft, index > 0) { turn(-1) })
                Pill("Details", { app.go(Screen.JfDetail(item.id)) },
                    modifier = Modifier.onArrow(Key.DirectionRight, items.size > 1) { turn(1) })
            }
        }
        if (items.size > 1) Text("${index + 1} / ${items.size}", style = Hud.data.copy(color = Color.White),
            modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 3.dp))
        val watched by animateFloatAsState(if (item.runTimeTicks > 0) item.positionTicks.toFloat() / item.runTimeTicks else 0f, tween(700), label = "watched")
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).drawBehind {
            drawRect(Hud.prog, size = size.copy(width = size.width * watched.coerceIn(0f, 1f)))
        })
    }
}

// ---------------------------------------------------------------- Movies / Shows grid

@Composable
private fun LibraryGrid(type: String, title: String) {
    val app = LocalApp.current
    val jf = app.jf ?: return
    var sort by remember { mutableStateOf("SortName") }
    val (items, err, retry) = rememberLoad(jf, sort) {
        if (sort == "BoxSet") jf.library("BoxSet", "SortName")
        else jf.library(type, sort, if (sort == "SortName") "Ascending" else "Descending")
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 7.dp).rowEnds()) {
            SectionTitle(title, items?.let { "${it.size} titles" }, Modifier.padding(top = 10.dp))
            Spacer(Modifier.weight(1f))
            (listOf("SortName" to "A–Z", "DateCreated" to "Recently added", "ProductionYear" to "Year", "CommunityRating" to "Rating") +
                if (type == "Movie") listOf("BoxSet" to "Collections") else emptyList()).forEach { (k, l) ->
                Pill(l, { sort = k }, active = sort == k, modifier = Modifier.padding(start = 8.dp))
            }
            Pill("Pick for me", {
                val all = items.orEmpty()
                (all.filter { !it.played }.ifEmpty { all }).randomOrNull()?.let { openItem(app, it) }
            }, icon = Icons.Default.Casino, modifier = Modifier.padding(start = 8.dp))
        }
        when {
            err != null -> ErrorBox(err, retry)
            items == null -> Loading()
            else -> LazyVerticalGrid(GridCells.Adaptive(126.dp), Modifier.tabReveal(), rememberTabGrid(), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp, 12.dp, 8.dp, 40.dp)) {
                items(items, key = { it.id }) { JfPoster(it, jf, app, 126.dp) }
            }
        }
    }
}

// ---------------------------------------------------------------- Music

@Composable
private fun MusicTab() {
    val app = LocalApp.current
    val jf = app.jf ?: return
    var mode by remember { mutableStateOf("albums") }
    val (data, err, retry) = rememberLoad(jf, mode) {
        when (mode) {
            "artists" -> jf.artists()
            "playlists" -> jf.library("Playlist", "SortName")
            "recent" -> jf.latest(types = "MusicAlbum", limit = 60)
            "favorites" -> jf.library("Audio", "SortName", extra = "&filters=IsFavorite")
            else -> jf.library("MusicAlbum", "SortName")
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 7.dp).rowEnds()) {
            SectionTitle("Music", data?.let { "${it.size}" }, Modifier.padding(top = 10.dp))
            Spacer(Modifier.weight(1f))
            listOf("albums" to "Albums", "recent" to "Recently added", "artists" to "Artists", "playlists" to "Playlists", "favorites" to "Liked songs").forEach { (k, l) ->
                Pill(l, { mode = k }, active = mode == k, modifier = Modifier.padding(start = 8.dp))
            }
            if (mode == "favorites" && !data.isNullOrEmpty())
                Pill("Shuffle", { app.playSongs(data.shuffled()) }, primary = true,
                    icon = Icons.Default.Shuffle, modifier = Modifier.padding(start = 6.dp))
        }
        when {
            err != null -> ErrorBox(err, retry)
            data == null -> Loading()
            data.isEmpty() -> Message(when (mode) {
                "playlists" -> "No playlists yet. Make one in Jellyfin and it shows up here."
                "favorites" -> "No liked songs yet. Hold OK on a song to like it."
                else -> "No music in the library yet."
            })
            mode == "favorites" -> TrackList(data, jf, app)
            else -> LazyVerticalGrid(GridCells.Adaptive(132.dp), Modifier.tabReveal(), rememberTabGrid(), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp, 12.dp, 8.dp, 40.dp)) {
                items(data, key = { it.id }) { JfPoster(it, jf, app, 132.dp) }
            }
        }
    }
}

@Composable
private fun TrackList(tracks: List<JfItem>, jf: Jellyfin, app: AppState) {
    LazyColumn(Modifier.tabReveal(), rememberTabList(), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(tracks.size) { i ->
            TrackRow(tracks, i, jf, app, "${i + 1}", listOfNotNull(tracks[i].artists.joinToString().ifBlank { null }, tracks[i].album).joinToString(" · "))
        }
    }
}

@Composable
fun TrackRow(tracks: List<JfItem>, i: Int, jf: Jellyfin, app: AppState, number: String, detail: String?) {
    val t = tracks[i]
    val now = Music.current?.id == t.id
    Focusable({ if (t.type == "Audio") app.playSongs(tracks, i) else openItem(app, t) }, Modifier.fillMaxWidth(), RoundedCornerShape(12.dp),
        color = if (now) Hud.sel else Hud.card.copy(alpha = 0f), scaleOnFocus = 1.01f, edge = false,
        onLongClick = { app.menu = libraryMenu(app, t) }) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(34.dp)) { if (now) PlayingBars(Music.playing, color = if (Hud.look.light) Hud.onSel else Hud.prog) else Text(number, style = Hud.data) }
            Column(Modifier.weight(1f)) {
                Text(t.name, style = Hud.label.copy(color = if (now) Hud.onSel else Hud.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!detail.isNullOrBlank()) Text(detail, style = Hud.data.copy(color = if (now) Hud.onSel else Hud.sub), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (t.favorite) Icon(Icons.Default.Favorite, null, tint = Hud.acc, modifier = Modifier.size(16.dp).padding(end = 4.dp))
            Text(fmtTime(t.runtimeMs), style = Hud.data.copy(color = if (now) Hud.onSel else Hud.sub))
        }
    }
}

// ---------------------------------------------------------------- Jellyseerr: Discover

private data class Discover(val trending: List<SeerrTitle>, val movies: List<SeerrTitle>, val tv: List<SeerrTitle>,
                            val upMovies: List<SeerrTitle>, val upTv: List<SeerrTitle>,
                            val movieGenres: List<Pair<Int, String>>, val tvGenres: List<Pair<Int, String>>)

@Composable
fun SeerrPoster(t: SeerrTitle, app: AppState, width: androidx.compose.ui.unit.Dp = 120.dp) {
    PosterCard(t.title, listOfNotNull(if (t.mediaType == "tv") "Series" else "Film", t.year).joinToString(" · "),
        t.posterUrl, { app.go(Screen.SeerrDetail(t.mediaType, t.tmdbId)) }, width = width,
        badge = t.statusLabel,
        onLongClick = { app.menu = requestMenu(app, t) })
}

/** Jellyseerr answers 403 to anyone whose session has run out. */
private fun seerrError(err: String) = "Jellyseerr: $err" +
    if (Regex("40[13]|unauthorized|permission", RegexOption.IGNORE_CASE).containsMatchIn(err)) "\nGo to Settings, Connection, and choose Sign in to Jellyseerr." else ""

@Composable
private fun DiscoverTab() {
    val app = LocalApp.current
    val s = app.seerr ?: return
    val (d, err, retry) = rememberLoad(s) {
        Discover(s.trending(), s.popularMovies(), s.popularTv(),
            attempt { s.upcomingMovies() }.getOrDefault(emptyList()), attempt { s.upcomingTv() }.getOrDefault(emptyList()),
            s.genres("movie"), s.genres("tv"))
    }
    if (err != null) return ErrorBox(seerrError(err), retry)
    if (d == null) return Loading()
    LazyColumn(Modifier.tabReveal(), rememberTabList(), contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 40.dp)) {
        item { ShelfRow("Trending", null, d.trending) { SeerrPoster(it, app) } }
        item { ShelfRow("Popular films", null, d.movies) { SeerrPoster(it, app) } }
        item { ShelfRow("Popular series", null, d.tv) { SeerrPoster(it, app) } }
        item { ShelfRow("Coming soon", "films", d.upMovies) { SeerrPoster(it, app) } }
        item { ShelfRow("Coming soon", "series", d.upTv) { SeerrPoster(it, app) } }
        item { ChipRow("Film genres", d.movieGenres.map { (id, n) -> n to { app.go(Screen.SeerrBrowse("genre", "movie", id, n)) } }) }
        item { ChipRow("Series genres", d.tvGenres.map { (id, n) -> n to { app.go(Screen.SeerrBrowse("genre", "tv", id, n)) } }) }
        item { ChipRow("Studios", STUDIOS.map { (id, n) -> n to { app.go(Screen.SeerrBrowse("studio", "movie", id, n)) } }) }
        item { ChipRow("Networks", NETWORKS.map { (id, n) -> n to { app.go(Screen.SeerrBrowse("network", "tv", id, n)) } }) }
    }
}

// ---------------------------------------------------------------- Jellyseerr: Requests

private fun shortDate(iso: String) =
    runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM")) }.getOrNull()

@Composable
private fun RequestsTab() {
    val app = LocalApp.current
    val s = app.seerr ?: return
    val (reqs, err, retry) = rememberLoad(s, app.seerrUser) { s.requests(app.seerrUser).sortedBy { it.status != 1 } } // waiting for an answer first
    val admin = app.seerrUser?.isAdmin == true
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        SectionTitle("Requests", reqs?.let { "${it.size}" }, Modifier.padding(top = 16.dp))
        when {
            err != null -> ErrorBox(seerrError(err), retry)
            reqs == null -> Loading()
            reqs.isEmpty() -> Column(Modifier.fillMaxSize().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No requests yet", style = Hud.h2)
                Text("Find something in Discover or Search.", style = Hud.text, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
                if (Tab.Discover.name !in app.prefs.hiddenTabs) Pill("Open Discover", { openTab(Tab.Discover) }, primary = true)
            }
            else -> LazyColumn(Modifier.tabReveal(), rememberTabList(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
                items(reqs, key = { it.id }) { r ->
                    Panel(Modifier.fillMaxWidth(), pad = 10.dp) {
                        Row(Modifier.rowEnds(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp, 64.dp).clip(RoundedCornerShape(8.dp)).background(Hud.card)) {
                                r.title?.posterUrl?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.title?.title ?: "Unknown", style = Hud.label.copy(fontSize = 16.sp))
                                Text(listOfNotNull(if (r.title?.mediaType == "tv") "Series" else "Film", r.title?.year, "requested by ${r.requestedBy}", shortDate(r.createdAt)).joinToString(" · "), style = Hud.data)
                            }
                            val (label, color) = when {
                                r.title?.status == 5 -> "Available" to Hud.good
                                r.status == 1 -> (if (admin) "Waiting for you" else "Waiting for approval") to Hud.acc
                                r.status == 3 -> "Declined" to Hud.bad
                                r.status == 4 -> "Failed" to Hud.bad
                                r.title?.status == 3 -> "Downloading" to Hud.warn
                                else -> r.statusLabel to Hud.sub
                            }
                            Text(label, style = Hud.data.copy(color = color), modifier = Modifier.padding(horizontal = 12.dp))
                            fun open() { r.title?.let { app.go(Screen.SeerrDetail(it.mediaType, it.tmdbId)) } }
                            if (r.title?.status == 5) Pill("Watch", { app.openInLibrary(r.title.title, r.title.mediaType, r.title.tmdbId) }, icon = Icons.Default.PlayArrow, modifier = Modifier.padding(start = 6.dp))
                            else if (r.title != null && r.status != 1) Pill("Open", ::open, modifier = Modifier.padding(start = 6.dp))
                            if (admin && r.status == 1) {
                                Pill("Approve", { app.run("Approved") { s.approve(r.id) } }, primary = true, modifier = Modifier.padding(start = 8.dp))
                                Pill("Open", ::open, modifier = Modifier.padding(start = 10.dp))
                                Pill("Decline", { app.run("Declined") { s.decline(r.id) } }, danger = true, modifier = Modifier.padding(start = 10.dp))
                            } else if (r.status == 1) {
                                Pill("Open", ::open, modifier = Modifier.padding(start = 8.dp))
                                Pill("Cancel", { app.run("Request cancelled") { s.cancelRequest(r.id) } }, danger = true, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}


// ---------------------------------------------------------------- Search (library + Jellyseerr)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SearchTab() {
    val app = LocalApp.current
    val jf = app.jf ?: return
    var q by ::lastQuery
    var lib by remember { mutableStateOf<List<JfItem>>(emptyList()) }
    var web by remember { mutableStateOf<List<SeerrTitle>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(q) {
        busy = q.length >= 2
        if (q.length < 2) { lib = emptyList(); web = emptyList(); return@LaunchedEffect }
        delay(450)
        lib = attempt { jf.search(q) }.getOrDefault(emptyList())
        web = attempt { app.seerr?.search(q) }.getOrNull().orEmpty()
        busy = false
        // Only searches you stay on are worth offering again.
        if (lib.isNotEmpty() || web.isNotEmpty()) { delay(1500); app.profile?.let { app.store.rememberSearch(it.id, q.trim()) } }
    }
    val ctx = LocalContext.current
    val speech = remember { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM) }
    val canListen = remember { speech.resolveActivity(ctx.packageManager) != null }
    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { q = it }
    }
    val field = remember { FocusRequester() }
    val recent = remember(q.isEmpty()) { app.profile?.let { app.store.recentSearches(it.id) }.orEmpty() }
    LazyColumn(state = rememberTabList(), contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 40.dp)) {
        item {
            Row(Modifier.padding(bottom = 18.dp).focusProperties { enter = { field } }.focusGroup(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvTextField(q, { q = it }, "Search films, shows, music", Modifier.width(600.dp), focusRequester = field)
                if (canListen) RoundIcon(Icons.Default.Mic, "Voice search", { runCatching { listen.launch(speech) }.onFailure { app.say("Voice search isn't available here") } }, size = 52.dp)
            }
        }
        if (q.isEmpty()) item { ChipRow("Recent searches", recent.map { r -> r to { field.requestFocus(); q = r } }) }
        if (busy) item { Text("Searching…", style = Hud.data) }
        item { ShelfRow("In your library", "${lib.size}", lib) { JfPoster(it, jf, app) } }
        item { ShelfRow("Request with Jellyseerr", "${web.size}", web) { SeerrPoster(it, app) } }
        if (!busy && q.length >= 2 && lib.isEmpty() && web.isEmpty()) item { Text("Nothing found for “$q”", style = Hud.text) }
    }
}
