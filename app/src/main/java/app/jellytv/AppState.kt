package app.jellytv

import android.content.Context
import androidx.compose.runtime.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.jellytv.data.*
import com.personal.kiku.Api
import com.personal.kiku.Item
import com.personal.kiku.Likes
import com.personal.kiku.tryTo
import com.personal.kiku.tv.TvMusic
import app.jellytv.player.item
import app.jellytv.ui.MusicKit
import app.jellytv.ui.QuickMenu
import app.jellytv.ui.forgetTabs

sealed interface Screen {
    data object Setup : Screen
    data object Profiles : Screen
    data class Password(val profileId: String?, val name: String = "") : Screen
    data class PinCreate(val profileId: String) : Screen
    data class PinEnter(val profileId: String) : Screen
    data object Main : Screen
    data class JfDetail(val id: String) : Screen
    data class SeerrDetail(val type: String, val tmdbId: Int) : Screen
    data class SeerrPerson(val id: Int) : Screen
    data class SeerrCollection(val id: Int) : Screen
    data class SeerrBrowse(val kind: String, val type: String, val id: Int, val name: String) : Screen
    data class JfPerson(val id: String, val name: String) : Screen
    data class Video(val itemId: String, val startMs: Long, val queue: List<String> = emptyList()) : Screen
    /** A page of the music section, which KikuEngine draws. */
    data class Music(val place: com.personal.kiku.tv.Place) : Screen
    data object Settings : Screen
}

/** App-wide state: servers, signed-in profile, and a simple back stack. */
class AppState(ctx: Context) {
    val store = Store(ctx)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    /** None in a copy built with updates=off. */
    val updater = BuildConfig.UPDATES.takeIf { it.startsWith("http") }?.let { AppUpdater.of(ctx, it) }

    var jfBase by mutableStateOf<String?>(null)
    var seerrBase by mutableStateOf<String?>(null)
    var profile by mutableStateOf<Profile?>(null)
    var jf by mutableStateOf<Jellyfin?>(null)
        private set
    var seerr by mutableStateOf<Seerr?>(null)
        private set
    var seerrUser by mutableStateOf<SeerrUser?>(null)
    var toast by mutableStateOf<String?>(null)
    /** Bumped after deletes/requests so lists reload. */
    var dataVersion by mutableIntStateOf(0)

    /** Wrong PINs in a row, by profile, so leaving the page and coming back doesn't start the count again. */
    val wrongPins = mutableStateMapOf<String, Int>()

    /** Hold-OK menu and delete question, drawn over whatever screen is open. */
    var menu by mutableStateOf<QuickMenu?>(null)
    var seasonsOf by mutableStateOf<SeerrTitle?>(null)
    var confirmDelete by mutableStateOf<JfItem?>(null)

    /** The signed-in person's settings; on "Who's watching?", those of whoever watched last. */
    var prefs by mutableStateOf(store.prefs(store.lastProfileId ?: ""))
        private set

    /** What the server last called itself. */
    var reported by mutableStateOf(store.serverName)
        private set
    private var customName by mutableStateOf(store.customName)
    var serverIcon by mutableStateOf(store.serverIcon)
        private set
    /** The server's own name, tidied: Docker containers are called things like 3f9c2a7be01d until someone names them. */
    val ownName get() = BuildConfig.SERVER_NAME.ifEmpty { reported.takeUnless { it.matches(Regex("[0-9a-f]{12}")) }.orEmpty().ifEmpty { BuildConfig.APP_NAME } }
    val serverName get() = customName.ifEmpty { ownName }
    val serverTagline get() = BuildConfig.TAGLINE.takeIf { it.isNotEmpty() && customName.isEmpty() }
    fun rename(name: String) { customName = name.trim().take(40); store.customName = customName }
    fun changeIcon(icon: String) { serverIcon = icon; store.serverIcon = icon }

    /** Size of the whole interface on this TV, in percent. */
    var uiScale by mutableIntStateOf(store.uiScale)
        private set
    fun resize(percent: Int) { uiScale = percent; store.uiScale = percent }

    val stack = mutableStateListOf<Screen>(if (store.configured) Screen.Profiles else Screen.Setup)
    val screen get() = stack.lastOrNull() ?: Screen.Profiles

    private var lastGo = 0L
    /** Opens a screen; a second press within 700 ms (remote double-tap) is ignored. */
    fun go(s: Screen) {
        val now = android.os.SystemClock.elapsedRealtime() // the wall clock can jump back when the TV sets its time
        if (now - lastGo < 700) return
        lastGo = now
        stack += s
    }
    fun replace(s: Screen) { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex); stack += s }
    fun reset(s: Screen) { stack.clear(); stack += s }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false

    private var toastEnds: Job? = null
    fun say(msg: String) {
        toast = msg
        toastEnds?.cancel()
        toastEnds = scope.launch { delay(3500); toast = null }
    }

    /** The music section: its tab, pages, player and menus. */
    val music = TvMusic(MusicKit(this))
    /** Plays a song, or opens the page of an album, artist or playlist. */
    fun openMusic(it: JfItem) = if (it.type == "Audio") withSong(it) { s -> music.play(listOf(s), from = s.album) } else music.open(it.item())
    fun holdMusic(it: JfItem) = if (it.type == "Audio") withSong(it) { s -> music.menu(s) } else music.menu(it.item())
    /** The engine knows more about a song than this app's own lists do. */
    private fun withSong(it: JfItem, then: (Item) -> Unit) = music.tryTo { Api.byIds(listOf(it.id)).firstOrNull()?.let(then) }

    /** Does something on a server, says how it went, and refreshes what's on screen. Finishes even if you leave the page. */
    fun run(done: String?, block: suspend () -> Unit) {
        scope.launch {
            attempt { block() }.onSuccess { done?.let(::say); dataVersion++ }.onFailure { say("That didn't work: ${it.message}") }
        }
    }

    fun playNextEpisode(seriesId: String) {
        val j = jf ?: return
        scope.launch {
            val next = attempt { j.nextUp() }.getOrDefault(emptyList()).firstOrNull { it.seriesId == seriesId }
                ?: attempt { j.episodes(seriesId, null) }.getOrElse { return@launch say("That didn't work: ${it.message}") }
                    // Specials come first in the list, but nobody means to start with them.
                    .let { all -> all.filter { it.parentIndex != 0 }.ifEmpty { all } }.let { all -> all.firstOrNull { !it.played } ?: all.firstOrNull() }
            if (jf !== j) return@launch // someone else has signed in meanwhile
            if (next != null) go(Screen.Video(next.id, next.positionMs)) else say("No episodes yet")
        }
    }

    /** Marks an episode and everything before it as watched. */
    fun watchedUpTo(e: JfItem) {
        val j = jf ?: return
        run("Marked watched up to ${e.epCode() ?: e.name}") {
            val all = j.episodes(e.seriesId!!, null)
            all.take(all.indexOfFirst { it.id == e.id } + 1).filter { !it.played && (it.parentIndex != 0 || e.parentIndex == 0) }.forEach { j.setPlayed(it.id, true) }
        }
    }

    /** Asks for a film straight away; for a series, first asks which seasons. */
    fun request(t: SeerrTitle) {
        val s = seerr ?: return
        scope.launch {
            // Lists only carry a summary, without seasons.
            val full = attempt { s.details(t.mediaType, t.tmdbId) }.getOrNull() ?: return@launch say("Can't reach Jellyseerr")
            if (seerr !== s) return@launch
            val free = full.seasonInfo.filter { it.status <= 1 }
            if (full.mediaType == "tv" && full.seasonInfo.size > 1 && free.isNotEmpty()) seasonsOf = full
            else if (full.mediaType == "tv" && free.isEmpty()) say("Every season is already here or requested")
            else sendRequest(full, free.map { it.number })
        }
    }
    fun sendRequest(t: SeerrTitle, seasons: List<Int>) {
        val s = seerr ?: return
        run("Requested ${t.title}") { s.request(t, seasons) }
    }

    /** Opens the Jellyfin page of something Jellyseerr says is available. */
    fun openInLibrary(title: String, type: String, tmdbId: Int) {
        prefs.opened += "$type$tmdbId"
        scope.launch {
            val j = jf ?: return@launch
            val kind = if (type == "tv") "Series" else "Movie"
            val hits = attempt { j.search(title) }.getOrElse { return@launch say("That didn't work: ${it.message}") }.filter { it.type == kind }
            // A title the server hasn't matched to TMDB has no number to compare; a different number is a different title.
            val hit = hits.firstOrNull { it.tmdbId == tmdbId.toString() } ?: hits.firstOrNull { it.tmdbId == null }
            if (jf !== j) return@launch
            if (hit != null) go(Screen.JfDetail(hit.id)) else say("Not found in Jellyfin yet")
        }
    }

    fun delete(target: JfItem) {
        val j = jf ?: return
        scope.launch {
            attempt {
                // Tell Seerr first (removes from Radarr/Sonarr), then delete in Jellyfin.
                val s = seerr
                val tmdb = target.tmdbId?.toIntOrNull()
                if (s != null && tmdb != null && target.type in setOf("Movie", "Series"))
                    attempt { s.mediaIdFor(if (target.type == "Movie") "movie" else "tv", tmdb)?.let { s.deleteMedia(it) } }
                attempt { j.delete(target.id) }.onFailure { e ->
                    // Seerr/Radarr may already have removed it, in which case Jellyfin answers 404.
                    if ((e as? ApiException)?.code != 404) throw e
                }
            }.onSuccess {
                say("Deleted ${target.name}")
                stack.removeAll { it is Screen.JfDetail && it.id == target.id || it is Screen.Music && it.place.item?.id == target.id }
                Likes.changed()
                dataVersion++
            }.onFailure { say("Delete failed: ${it.message}") }
        }
    }

    /** Pick the fastest reachable address for each server (home LAN first, remote second). */
    suspend fun connect(): Boolean {
        // Both at once, so a slow Jellyseerr doesn't hold up signing in.
        coroutineScope {
            launch { seerrBase = findSeerr() }
            jfBase = Http.pickReachable(store.jellyfinUrls, "/System/Info/Public")
        }
        if (jfBase != null) attempt { guestJf().serverName() }.getOrNull()?.let { reported = it; store.serverName = it }
        return jfBase != null
    }

    // Not /status: that one also asks GitHub for a newer version, which can take longer than we wait.
    private suspend fun findSeerr() = Http.pickReachable(store.seerrUrls, "/api/v1/settings/public")?.also { store.lastSeerr = it }

    suspend fun reachSeerr() = seerrBase ?: findSeerr()?.also { seerrBase = it }

    private var seerrJob: Job? = null
    /**
     * Gets Jellyseerr connected and signed in for whoever is watching, and keeps trying while it doesn't answer:
     * right after the TV wakes up, its Wi-Fi often isn't ready yet.
     */
    fun keepSeerr() {
        seerrJob?.cancel()
        val p = profile ?: return
        if (store.seerrUrls.isEmpty()) return
        seerrJob = scope.launch {
            var wait = 1000L
            while (true) {
                val s = seerr
                val me = attempt { s?.me() }
                me.getOrNull()?.let {
                    val late = seerrUser == null && wait > 1000L
                    seerrUser = it; seerrBase = s?.base
                    if (late) dataVersion++ // pages that loaded without it load again
                    return@launch
                }
                // Reached, but the session has run out: only the password helps.
                if ((me.exceptionOrNull() as? ApiException)?.code in listOf(401, 403)) { seerrUser = null; seerrBase = s?.base; return@launch }
                val base = findSeerr()
                if (base != null && base != s?.base) { seerrBase = base; seerr = Seerr(base, p.seerrCookie) }
                delay(wait)
                wait = (wait * 2).coerceAtMost(60_000)
            }
        }
    }

    /** What was picked in the player; it lasts until someone else signs in or the app closes. */
    var pickedQuality by mutableStateOf<Quality?>(null)
    /** How the picture fills the screen, kept the same way: "Default", "Fill" or "Stretch". */
    var pictureShape by mutableStateOf("Default")
    val quality get() = pickedQuality ?: quality(if (atHome) store.homeMbps else store.remoteMbps)

    /** Whether the server is on the same network, or on a private one such as a VPN. */
    val atHome: Boolean get() = isHomeHost(runCatching { java.net.URI(jfBase).host }.getOrNull().orEmpty())

    /** Anonymous client, used before anyone is signed in. */
    fun guestJf() = Jellyfin(jfBase!!, store.deviceId)

    /** Signs a profile in. False if there's no server to sign in to. */
    fun activate(p: Profile): Boolean {
        val base = jfBase ?: jf?.base ?: return false
        profile = p
        prefs = store.prefs(p.id)
        store.lastProfileId = p.id
        jf = Jellyfin(base, store.deviceId, p.token, p.id)
        // Each person has their own music queue and settings. The addresses are tried again in this order when the connection drops.
        val all = (store.jellyfinUrls.map { it.trimEnd('/') } + base).distinct()
        com.personal.kiku.Store.enter(p.id, p.name, p.token, base, all, store.deviceId, android.os.Build.MODEL)
        // It may not have answered yet; then start with the address that worked last time.
        val at = seerrBase ?: store.seerrUrls.map { it.trimEnd('/') }.let { all -> all.firstOrNull { it == store.lastSeerr } ?: all.firstOrNull() }
        seerr = at?.let { Seerr(it, p.seerrCookie) }
        seerrUser = null
        keepSeerr()
        updater?.daily(::say)
        return true
    }

    /** Signs this profile in to Jellyseerr on its own, for when its address was added later or the session ran out. */
    fun signInSeerr(password: String) {
        val p = profile ?: return
        val base = seerrBase ?: return
        scope.launch {
            attempt { Seerr(base).login(p.name, password) }.onSuccess { c ->
                val now = (store.profile(p.id) ?: p).copy(seerrCookie = c)
                store.upsert(now)
                if (profile?.id == p.id && jfBase != null) activate(now)
                say("Signed in to Jellyseerr")
            }.onFailure { say(if ((it as? ApiException)?.code in listOf(401, 403)) "Jellyseerr didn't accept that password" else "Jellyseerr sign-in failed: ${it.message}") }
        }
    }

    fun signOut() {
        com.personal.kiku.Store.leave()
        music.close(); menu = null; seasonsOf = null; confirmDelete = null
        forgetTabs()
        seerrJob?.cancel()
        pickedQuality = null; pictureShape = "Default"
        profile = null; jf = null; seerr = null; seerrUser = null
        reset(Screen.Profiles)
    }
}

val LocalApp = staticCompositionLocalOf<AppState> { error("no app") }
