package app.jellytv.ui

import app.jellytv.data.SeerrTitle
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.jellytv.AppState
import app.jellytv.LocalApp
import app.jellytv.Screen
import app.jellytv.data.Credit
import app.jellytv.data.Ref
import app.jellytv.data.attempt

/** Round headshot with name + character/job underneath. */
@Composable
fun PersonCard(name: String, role: String?, image: String?, onClick: () -> Unit, size: Dp = 92.dp) {
    Column(Modifier.width(size + 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Focusable(onClick, Modifier.size(size), CircleShape, color = Hud.high, scaleOnFocus = 1.07f) {
            Text(name.split(" ").mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""),
                style = Hud.section.copy(fontSize = 26.sp, color = Hud.sub), modifier = Modifier.align(Alignment.Center))
            if (image != null) AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Text(name, style = Hud.label.copy(fontSize = 13.sp, textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 9.dp))
        if (!role.isNullOrBlank()) Text(role, style = Hud.data.copy(fontSize = 10.sp, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun CastRow(title: String, people: List<Credit>, app: AppState) =
    ShelfRow(title, "${people.size}", people) { c -> PersonCard(c.name, c.role, c.photoUrl, { app.go(Screen.SeerrPerson(c.id)) }) }

/** Pills you can press to browse a genre / studio / network. */
@Composable
fun ChipRow(label: String, chips: List<Pair<String, () -> Unit>>) {
    if (chips.isEmpty()) return
    Column(Modifier.padding(bottom = 14.dp)) {
        SectionTitle(label, modifier = Modifier.padding(start = 4.dp))
        LazyRow(Modifier.rowFocus(), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(6.dp)) {
            items(chips) { (name, go) -> Pill(name, go) }
        }
    }
}

fun openTrailer(ctx: Context, key: String) {
    // Opens in the YouTube app on Google TV; falls back to any browser.
    val yt = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$key")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(yt) }.onFailure {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$key")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

// ---------------------------------------------------------------- actor / crew page (Jellyseerr / TMDB)

@Composable
fun SeerrPersonScreen(id: Int) {
    val app = LocalApp.current
    val s = app.seerr ?: return
    val (person, err, retry) = rememberLoad(id) { s.person(id) }
    val (credits) = rememberLoad(id) { s.personCredits(id) }
    val (owned) = rememberLoad(person?.name) {
        person?.name?.let { n -> app.jf?.person(n)?.let { app.jf?.personItems(it.id) } }.orEmpty()
    }
    val fr = remember { FocusRequester() }
    var bioOpen by remember { mutableStateOf(false) }
    if (err != null) return ErrorBox(err, retry, take = true)
    if (person == null) return Loading()
    val (acting, crew) = credits ?: (emptyList<SeerrTitle>() to emptyList())

    LazyColumn(Modifier.reveal(dy = 14.dp).keepFocus(fr), contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 32.dp, bottom = 40.dp)) {
        item {
            Row(Modifier.pageTop()) {
                Box(Modifier.size(150.dp, 200.dp).clip(RoundedCornerShape(14.dp)).background(artBrush())) {
                    person.photoUrl?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Spacer(Modifier.width(26.dp))
                Column(Modifier.weight(1f)) {
                    Text(person.name, style = Hud.h1.copy(fontSize = 34.sp))
                    Text(listOfNotNull(person.department ?: "Acting", person.birthday?.let { "Born $it" }, person.deathday?.let { "Died $it" }, person.place,
                        "${acting.size + crew.size} credits").joinToString(" · "), style = Hud.data.copy(fontSize = 13.sp), modifier = Modifier.padding(top = 4.dp))
                    person.bio?.let {
                        Text(it, style = Hud.text, maxLines = if (bioOpen) 14 else 4, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 10.dp).widthIn(max = 700.dp))
                        if (it.length > 300) Pill(if (bioOpen) "Less" else "Read more", { bioOpen = !bioOpen }, focusRequester = fr, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        val jf = app.jf
        if (!owned.isNullOrEmpty() && jf != null) item { Box(Modifier.pageTop(above = true)) { ShelfRow("In your library", "${owned.size}", owned) { JfPoster(it, jf, app) } } }
        item { Box(if (owned.isNullOrEmpty()) Modifier.pageTop(above = true) else Modifier) { ShelfRow("Known for", "${acting.size}", acting.take(40)) { SeerrPoster(it, app) } } }
        if (crew.isNotEmpty()) item { ShelfRow("Behind the camera", "${crew.size}", crew.take(30)) { SeerrPoster(it, app) } }
    }
}

// ---------------------------------------------------------------- library person (Jellyfin) → links into Jellyseerr

@Composable
fun JfPersonScreen(id: String, name: String) {
    val app = LocalApp.current
    val jf = app.jf ?: return
    val (items, err, retry) = rememberLoad(id) { jf.personItems(id) }
    val (bio) = rememberLoad(id) { attempt { jf.item(id).overview }.getOrNull() }
    val (tmdb) = rememberLoad(name) { app.seerr?.searchPerson(name) }
    val fr = remember { FocusRequester() }
    LazyColumn(Modifier.reveal(dy = 14.dp).keepFocus(fr), contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 32.dp, bottom = 40.dp)) {
        item {
            Row(Modifier.pageTop()) {
                Box(Modifier.size(150.dp, 200.dp).clip(RoundedCornerShape(14.dp)).background(artBrush())) {
                    AsyncImage(jf.personImage(id), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Spacer(Modifier.width(26.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = Hud.h1.copy(fontSize = 34.sp))
                    Text("${items?.size ?: 0} titles in your library", style = Hud.data.copy(fontSize = 13.sp))
                    bio?.let { Text(it, style = Hud.text, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp).widthIn(max = 700.dp)) }
                    if (tmdb != null) Pill("Full filmography & requests", { app.go(Screen.SeerrPerson(tmdb.id)) }, primary = true,
                        icon = Icons.Default.Movie, focusRequester = fr, modifier = Modifier.padding(top = 14.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        when {
            err != null -> item { ErrorBox(err, retry) }
            items == null -> item { Loading() }
            else -> item { Box(Modifier.pageTop(above = true)) { ShelfRow("In your library", "${items.size}", items) { JfPoster(it, jf, app) } } }
        }
    }
}

// ---------------------------------------------------------------- collection

@Composable
fun SeerrCollectionScreen(id: Int) {
    val app = LocalApp.current
    val s = app.seerr ?: return
    val (c, err, retry) = rememberLoad(id) { s.collection(id) }
    var busy by remember { mutableStateOf(false) }
    val fr = remember { FocusRequester() }
    if (err != null) return ErrorBox(err, retry, take = true)
    if (c == null) return Loading()
    val have = c.parts.count { it.status == 5 }
    val missing = c.parts.filter { it.requestable && (it.year?.let { y -> y <= java.time.Year.now().toString() } ?: false) }

    Box(Modifier.fillMaxSize().reveal(dy = 14.dp).keepFocus(fr)) {
        Backdrop(c.backdropUrl)
        LazyColumn(contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 32.dp, bottom = 40.dp)) {
            item {
                Row(Modifier.pageTop()) {
                    Box(Modifier.size(150.dp, 225.dp).clip(RoundedCornerShape(14.dp)).background(artBrush())) {
                        c.posterUrl?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                    Spacer(Modifier.width(26.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = Hud.h1.copy(fontSize = 34.sp))
                        Text("${c.parts.size} films · $have in your library", style = Hud.data.copy(fontSize = 13.sp), modifier = Modifier.padding(top = 4.dp))
                        // progress bar of how much you own
                        Box(Modifier.padding(top = 8.dp).width(260.dp).height(5.dp).clip(RoundedCornerShape(50)).background(Hud.track)) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(if (c.parts.isEmpty()) 0f else have.toFloat() / c.parts.size).background(Hud.prog))
                        }
                        c.overview?.let { Text(it, style = Hud.text, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp).widthIn(max = 680.dp)) }
                        Spacer(Modifier.height(16.dp))
                        if (missing.isNotEmpty()) Pill(if (busy) "Requesting…" else "Request ${missing.size} missing", {
                            if (busy) return@Pill
                            busy = true
                            app.scope.launch { // goes on if you leave the page
                                var ok = 0
                                missing.forEach { t -> if (attempt { s.request(t, emptyList()) }.isSuccess) ok++ }
                                app.say("Requested $ok of ${missing.size}")
                                busy = false; app.dataVersion++
                            }
                        }, primary = true, icon = Icons.Default.PlaylistAdd, focusRequester = fr)
                        else Pill("You have everything", {}, active = true, icon = Icons.Default.CheckCircle, focusRequester = fr)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
            item { ShelfRow("Films", "in release order", c.parts) { SeerrPoster(it, app, 130.dp) } }
        }
    }
}

// ---------------------------------------------------------------- browse by genre / studio / network

@Composable
fun SeerrBrowseScreen(b: Screen.SeerrBrowse) {
    val app = LocalApp.current
    val s = app.seerr ?: return
    var pages by remember { mutableIntStateOf(1) }
    var items by remember { mutableStateOf<List<SeerrTitle>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(pages, tries) {
        err = null
        attempt { s.browse(b.kind, b.type, b.id, pages) }
            .onSuccess { loaded = true; items = (items + it).distinctBy { t -> t.mediaType to t.tmdbId } }
            .onFailure { err = it.message }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(when (b.kind) { "studio" -> "Studio"; "network" -> "Network"; else -> if (b.type == "tv") "Series genre" else "Film genre" },
                    style = Hud.data)
                Text(b.name, style = Hud.h1)
            }
            Spacer(Modifier.weight(1f))
            Clock()
        }
        Spacer(Modifier.height(12.dp))
        when {
            err != null && items.isEmpty() -> ErrorBox(err!!, { tries++ }, take = true)
            items.isEmpty() -> if (loaded) Message("Nothing here yet") else Loading()
            else -> LazyVerticalGrid(GridCells.Adaptive(126.dp), Modifier.keepFocus(), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp, 12.dp, 8.dp, 40.dp)) {
                items(items, key = { "${it.mediaType}${it.tmdbId}" }) { t ->
                    SeerrPoster(t, app, 126.dp)
                    // Load the next page when the last few are on screen.
                    if (t == items[maxOf(0, items.size - 6)] && pages < 10) LaunchedEffect(items.size) { pages++ }
                }
            }
        }
    }
}

/** A selection of studios and networks to browse (TMDB ids, as Jellyseerr uses). */
val STUDIOS = listOf(2 to "Disney", 3 to "Pixar", 420 to "Marvel Studios", 1 to "Lucasfilm", 174 to "Warner Bros.",
    33 to "Universal", 4 to "Paramount", 34 to "Sony Pictures", 127928 to "20th Century", 521 to "DreamWorks",
    41077 to "A24", 10342 to "Studio Ghibli", 923 to "Legendary", 128064 to "DC")
val NETWORKS = listOf(213 to "Netflix", 49 to "HBO", 2739 to "Disney+", 2552 to "Apple TV+", 1024 to "Prime Video",
    453 to "Hulu", 3186 to "Max", 174 to "AMC", 88 to "FX", 1112 to "Crunchyroll", 80 to "Adult Swim",
    4 to "BBC One", 4330 to "Paramount+", 3353 to "Peacock")
