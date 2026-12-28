package app.jellytv.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.jellytv.AppState
import app.jellytv.BuildConfig
import app.jellytv.LocalApp
import app.jellytv.Screen
import app.jellytv.data.DeviceProfiles
import app.jellytv.data.QUALITIES

private class Choice(val title: String, val labels: List<String>, val selected: Int, val pick: (Int) -> Unit)

private val SECTIONS = listOf("Appearance", "Server", "Top bar", "Playback", "Subtitles and audio", "Account", "Connection", "About")

/**
 * Sections on the left, shown as you move over them; ▶ goes in and ◀ or Back comes out.
 * Each row is one stop: OK flips a choice of two, or opens a list when there are more.
 */
@OptIn(ExperimentalCoilApi::class)
@Composable
fun SettingsScreen() {
    val app = LocalApp.current
    val prefs = app.prefs
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var section by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf(false) }
    var forget by remember { mutableStateOf(false) }
    var choice by remember { mutableStateOf<Choice?>(null) }
    var mbps by remember { mutableIntStateOf(app.store.remoteMbps) }
    var home by remember { mutableIntStateOf(app.store.homeMbps) }
    var editing by remember { mutableStateOf<String?>(null) }
    val builtIn = builtInIcon() != 0
    var inside by remember { mutableStateOf(false) }
    val sideFrs = remember { SECTIONS.map { FocusRequester() } }
    val inFr = remember { FocusRequester() }
    fun out() { runCatching { sideFrs[section].requestFocus() } }
    BackHandler(LocalShowing.current && inside) { out() }

    @Composable
    fun Row1(title: String, detail: String? = null, value: String? = null, more: Boolean = false, danger: Boolean = false, onClick: () -> Unit = {}) =
        SettingRow(title, detail, value, more, danger, ::out, onClick)

    @Composable
    fun <T> Pick(title: String, detail: String?, options: List<Pair<T, String>>, now: T, set: (T) -> Unit) {
        val i = options.indexOfFirst { it.first == now }
        Row1(title, detail, options.getOrNull(i)?.second ?: "$now", more = options.size > 2) {
            if (options.size == 2) set(options[if (i == 0) 1 else 0].first)
            else choice = Choice(title, options.map { it.second }, i.coerceAtLeast(0)) { set(options[it].first) }
        }
    }
    val onOff = listOf(true to "On", false to "Off")

    Column(Modifier.fillMaxSize().padding(start = 44.dp, end = 44.dp, top = 24.dp).keepFocus(sideFrs[section])) {
        Row(Modifier.height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", style = Hud.h1)
            Spacer(Modifier.weight(1f))
            Clock()
        }
        Spacer(Modifier.height(14.dp))
        Row {
            Column(Modifier.width(220.dp).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SECTIONS.forEachIndexed { i, name ->
                    val on = i == section
                    Focusable({ runCatching { inFr.requestFocus() } }, Modifier.fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) section = i }
                        .onArrow(Key.DirectionRight) { runCatching { inFr.requestFocus() } },
                        RoundedCornerShape(12.dp), color = if (on) Hud.sel else Hud.card.copy(alpha = 0f), scaleOnFocus = 1.01f, edge = false, focusRequester = sideFrs[i]) {
                        Text(name, style = Hud.label.copy(fontSize = 15.sp, color = if (on) Hud.onSel else Hud.sub), modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp))
                    }
                }
            }
            Spacer(Modifier.width(20.dp))
            key(section) {
                LazyColumn(Modifier.weight(1f).fillMaxHeight().onFocusChanged { inside = it.hasFocus }.focusRequester(inFr).focusGroup().reveal(dx = 16.dp),
                    contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    fun row(content: @Composable LazyItemScope.() -> Unit) = item { content() }
                    when (section) {
                        0 -> {
                            row {
                                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    ThemeCard("Contract", "Violet night, gold trim", Look.Contract, prefs.theme != "haruki" && prefs.theme != "neutral", Modifier.weight(1f).onArrow(Key.DirectionLeft) { out() }) {
                                        prefs.theme = "contract"; themeMoment++
                                    }
                                    ThemeCard("Haruki", "Blush paper, plum ink", Look.Day, prefs.theme == "haruki", Modifier.weight(1f)) {
                                        prefs.theme = "haruki"; themeMoment++
                                    }
                                    ThemeCard("Neutral", "Quiet greys, steel blue", Look.NeutralDay, prefs.theme == "neutral", Modifier.weight(1f)) {
                                        prefs.theme = "neutral"; themeMoment++
                                    }
                                }
                            }
                            if (prefs.theme == "haruki" || prefs.theme == "neutral") row {
                                Pick("Brightness", "Auto is Day from 7 am to 6 pm, then Night", listOf("auto" to "Auto", "day" to "Day", "night" to "Night"), prefs.brightness) { prefs.brightness = it }
                            }
                            row { Pick("Interface size", "Smaller fits more on the screen. Applies to everyone on this TV", listOf(75, 80, 85, 90, 95, 100).map { it to "$it%" }, app.uiScale) { app.resize(it) } }
                            row { Pick("Motion", "Reduced keeps fades and drops movement", listOf(true to "Full", false to "Reduced"), prefs.fullMotion) { prefs.fullMotion = it } }
                            row { Pick("Featured banner turns by itself", "To the next title every 9 seconds", onOff, prefs.bannerTurns) { prefs.bannerTurns = it } }
                            row { Pick("Show the clock", null, onOff, prefs.showClock) { prefs.showClock = it } }
                        }
                        1 -> {
                            row {
                                Panel(Modifier.fillMaxWidth(), pad = 18.dp) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        ServerIcon(app, 48.dp)
                                        Spacer(Modifier.width(18.dp))
                                        Column {
                                            Text(app.serverName, style = Hud.h1)
                                            app.serverTagline?.let { Text(it, style = Hud.data) }
                                        }
                                    }
                                }
                            }
                            row { Row1("Name", when {
                                app.serverName == app.reported -> "From the server"
                                app.reported.isEmpty() -> null
                                else -> "The server calls itself ${app.reported}"
                            }, app.serverName) { editing = "name" } }
                            row { Row1("Icon", "Shown in the top bar and when signing in", iconLabel(app.serverIcon, builtIn), more = true) { editing = "icon" } }
                            row { Row1("Picture from the web", "Use a PNG or JPG by its address", if (app.serverIcon.startsWith("http")) "In use" else null) { editing = "url" } }
                            if (app.serverName != app.ownName || app.serverIcon.isNotEmpty()) row {
                                Row1("Reset name and icon", "Goes back to how it was") { runCatching { inFr.requestFocus() }; app.rename(""); app.changeIcon("") }
                            }
                        }
                        2 -> {
                            // Home always stays, so there's somewhere to go back to.
                            Tab.entries.filter { it != Tab.Home }.forEach { t ->
                                row {
                                    val shown = t.name !in prefs.hiddenTabs
                                    Row1(t.label, when (t) {
                                        Tab.Movies, Tab.Shows, Tab.Music -> "Also its Recently added row on Home"
                                        Tab.Discover -> "New films and shows to request"
                                        Tab.Requests -> "What's been asked for"
                                        else -> null
                                    }, if (shown) "Shown" else "Hidden") { prefs.showTab(t.name, !shown) }
                                }
                            }
                        }
                        3 -> {
                            row { Pick("Quality at home", "Original plays files as they are, without converting", QUALITIES.map { it.mbps to it.label }, home) { home = it; app.store.homeMbps = it; app.pickedQuality = null } }
                            row { Pick("Quality away from home", "Lower uses less internet. You can also change it while watching", QUALITIES.map { it.mbps to it.label }, mbps) { mbps = it; app.store.remoteMbps = it; app.pickedQuality = null } }
                            row { Pick("Skip intros", "Works when Jellyfin knows where the intro is", listOf("button" to "Show button", "auto" to "Automatic", "off" to "Off"), prefs.intro) { prefs.intro = it } }
                            row { Pick("Next episode", "Shown when the credits start", listOf("countdown" to "Countdown", "ask" to "Ask", "off" to "Off"), prefs.next) { prefs.next = it } }
                            row { Pick("Skip length", "For left and right while watching", listOf(10 to "10 s", 30 to "30 s"), prefs.skipSeconds) { prefs.skipSeconds = it } }
                            DeviceProfiles.caps?.let { c ->
                                row { Row1("This TV can play", "${c.videoCodecs.joinToString()} up to ${c.maxWidth}×${c.maxHeight}\nAudio: ${c.audioCodecs.joinToString()}") }
                            }
                        }
                        4 -> {
                            row { Pick("Audio", "Original is the track the video starts with", listOf("original" to "Original") + LANGUAGES, prefs.audio) { prefs.audio = it } }
                            row { Pick("Subtitles", "Foreign parts only covers dialogue you would miss",
                                listOf("off" to "Off", "forced" to "Foreign parts") + LANGUAGES, prefs.subs) { prefs.subs = it } }
                            row { Pick("Size", null, listOf("small" to "Small", "medium" to "Medium", "large" to "Large"), prefs.subSize) { prefs.subSize = it } }
                            row { Pick("Style", null, listOf(false to "Shadow", true to "Dark box"), prefs.subBox) { prefs.subBox = it } }
                            row {
                                Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(14.dp))
                                    .background(Brush.linearGradient(listOf(Color(0xFF31577A), Color(0xFF7A3F63), Color(0xFFC1764A)))), contentAlignment = Alignment.BottomCenter) {
                                    Text("This is how subtitles will look", style = Look.Night.label.copy(fontSize = (22 * subScale(prefs.subSize)).sp, color = Color.White,
                                        shadow = if (prefs.subBox) null else Shadow(Color.Black, Offset(2f, 3f), 6f)),
                                        modifier = Modifier.padding(bottom = 16.dp).background(if (prefs.subBox) Color(0xCC000000) else Color.Transparent).padding(horizontal = 8.dp, vertical = 2.dp))
                                }
                            }
                            row { Text("Subtitles that are pictures, as on some Blu-rays, keep their own size and style.", style = Hud.data) }
                        }
                        5 -> {
                            row {
                                Panel(Modifier.fillMaxWidth(), pad = 16.dp) {
                                    Text(app.profile?.name ?: "", style = Hud.h2)
                                    Text(listOfNotNull(if (app.profile?.isAdmin == true) "Server admin." else null,
                                        if (app.profile?.canDelete == true) "This account can delete media." else "This account can't delete media.").joinToString(" "), style = Hud.data)
                                }
                            }
                            row { Row1("Switch user", "Music stops and you go back to “Who's watching?”") { app.signOut() } }
                            row { Row1("Change PIN", "Four digits, asked each time you pick this profile") { app.profile?.let { app.go(Screen.PinCreate(it.id)) } } }
                            row { Row1("Sign out of this TV", "Removes the saved session and PIN from this TV", danger = true) { forget = true } }
                        }
                        6 -> {
                            row {
                                Panel(Modifier.fillMaxWidth(), pad = 16.dp) {
                                    Server("Jellyfin", app.jfBase, null)
                                    Spacer(Modifier.height(10.dp))
                                    Server("Jellyseerr", app.seerrBase, app.seerrUser?.name, set = app.store.seerrUrls.isNotEmpty())
                                }
                            }
                            if (app.seerrBase != null && app.profile != null) row {
                                Row1("Sign in to Jellyseerr", "With ${app.profile?.name}'s Jellyfin password, to discover and request titles", if (app.seerrUser != null) "Signed in" else null) { editing = "seerr" }
                            }
                            row {
                                Row1("Check again", "Tries your addresses and uses the first that answers", if (checking) "Checking…" else null) {
                                    if (!checking) {
                                        checking = true
                                        scope.launch {
                                            app.connect()
                                            app.profile?.let { if (app.jfBase != null) app.activate(it) }
                                            checking = false
                                            app.say(app.jfBase?.let { "Using $it" } ?: "Can't reach Jellyfin. Check that the server is on.")
                                        }
                                    }
                                }
                            }
                            row { Row1("Server addresses", "Add another one for watching away from home") { app.go(Screen.Setup) } }
                        }
                        else -> {
                            row { Row1(BuildConfig.APP_NAME, "Version " + remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }) }
                            app.updater?.let { u ->
                                row { Row1(u.title, u.note, if (u.ready != null && !u.busy) "Install" else null) { u.press() } }
                                row { Pick("Look for updates by itself", "Once a day", onOff, u.auto) { u.setAutomatic(it) } }
                            }
                            row {
                                val (v) = rememberLoad(app.jf, app.seerr) { app.jf?.version() to app.seerr?.version() }
                                Row1(app.serverName, listOfNotNull(v?.first?.let { "Jellyfin $it" }, v?.second?.let { "Jellyseerr $it" }).joinToString(", ").ifEmpty { if (v == null) "Checking…" else "Didn't answer" })
                            }
                            row { Row1("Device", "${Build.MODEL}, Android ${Build.VERSION.RELEASE}") }
                            row {
                                Row1("Clear stored artwork", "Pictures load again as you browse") {
                                    ctx.imageLoader.memoryCache?.clear(); ctx.imageLoader.diskCache?.clear(); app.say("Cleared stored artwork")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    when (editing) {
        "icon" -> IconPicker(app, builtIn) { editing = null }
        "name" -> TextDialog("Server name", "Leave it empty to use the server's own name", if (app.serverName == app.ownName) "" else app.serverName,
            onDone = { app.rename(it); editing = null }) { editing = null }
        "seerr" -> TextDialog("Sign in to Jellyseerr", "Jellyfin password for ${app.profile?.name}", "", action = "Sign in", password = true,
            onDone = { app.signInSeerr(it); editing = null }) { editing = null }
        "url" -> TextDialog("Picture address", "Starts with http:// or https://", app.serverIcon.takeIf { it.startsWith("http") }.orEmpty(), onDone = {
            val url = it.trim()
            if (url.startsWith("http")) { app.changeIcon(url); editing = null } else if (url.isEmpty()) editing = null else app.say("The address has to start with http:// or https://")
        }) { editing = null }
    }
    choice?.let { c -> ListPicker(c.title, c.labels.mapIndexed { i, l -> l to { c.pick(i) } }, c.selected) { choice = null } }
    if (forget) ConfirmDialog("Sign ${app.profile?.name} out?", "Removes the saved session and PIN from this TV. You'll need the Jellyfin password next time.",
        "Sign out", onConfirm = { forget = false; app.profile?.let { app.store.signOut(it.id) }; app.signOut() }, onDismiss = { forget = false })
}

fun subScale(size: String) = when (size) { "small" -> .8f; "large" -> 1.3f; else -> 1f }

@Composable
private fun Server(name: String, address: String?, user: String?, set: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusDot(if (address != null) Hud.good else if (set) Hud.bad else Hud.sub)
        Text("  $name", style = Hud.label.copy(fontSize = 16.sp))
    }
    Text((address ?: if (set) "Not connected. Check that the server is on." else "Not set up. Add its address to request films and shows.") + (user?.let { ", signed in as $it" } ?: ""), style = Hud.data, modifier = Modifier.padding(start = 16.dp, top = 2.dp))
}

@Composable
private fun SettingRow(title: String, detail: String?, value: String?, more: Boolean, danger: Boolean, out: () -> Unit, onClick: () -> Unit) {
    Focusable(onClick, Modifier.fillMaxWidth().onArrow(Key.DirectionLeft) { out() }, RoundedCornerShape(Hud.look.radius), scaleOnFocus = 1.01f) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Hud.label.copy(fontSize = 15.sp, color = if (danger) Hud.bad else Hud.ink))
                if (detail != null) Text(detail, style = Hud.text.copy(fontSize = 13.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (value != null) Text(value, style = Hud.label.copy(fontSize = 15.sp, color = Hud.acc), modifier = Modifier.padding(start = 16.dp))
            if (more) Icon(Icons.Default.ExpandMore, null, tint = Hud.acc, modifier = Modifier.size(18.dp))
        }
    }
}

/** Previews the theme it stands for, whichever one is in use. */
@Composable
private fun ThemeCard(name: String, note: String, look: Look, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Focusable(onClick, modifier, RoundedCornerShape(Hud.look.radius), scaleOnFocus = 1.01f, color = if (on) Hud.high else Hud.card) {
        Column(Modifier.padding(12.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(look.bg)) { ThemeBackdrop(look.copy(branch = 1.6f)) }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text(name, style = Hud.label.copy(fontSize = 17.sp))
                Text(if (on) "In use" else note, style = Hud.data.copy(color = if (on) Hud.acc else Hud.sub), maxLines = 1)
            }
        }
    }
}

private fun iconLabel(icon: String, builtIn: Boolean) = when {
    icon.startsWith("symbol:") -> icon.removePrefix("symbol:")
    icon.startsWith("http") -> "Picture"
    icon.isEmpty() && builtIn -> "Original"
    else -> "Initials"
}

/** Every icon at a glance; OK chooses one. */
@Composable
private fun IconPicker(app: AppState, builtIn: Boolean, close: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); first.grab() }
    val all = (if (builtIn) listOf("" to "Original") else emptyList()) + ("initials" to "Initials") + SYMBOLS.map { "symbol:${it.first}" to it.first }
    val now = if (app.serverIcon.isEmpty() && !builtIn) "initials" else app.serverIcon
    TvDialog(close) {
        Panel(Modifier.reveal(fromScale = .94f).width(620.dp), pad = 20.dp) {
            Text("Icon", style = Hud.h2, modifier = Modifier.padding(bottom = 14.dp))
            all.chunked(6).forEach { line ->
                Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    line.forEach { (key, label) ->
                        val on = key == now
                        Focusable({ app.changeIcon(key); close() }, Modifier.size(88.dp, 72.dp), RoundedCornerShape(12.dp), color = if (on) Hud.high else Hud.card,
                            scaleOnFocus = 1.03f, focusRequester = if (on || (key == all.first().first && all.none { it.first == now })) first else null) {
                            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) { ServerIcon(app, 26.dp, key) }
                                Text(label, style = Hud.data.copy(fontSize = 11.sp, color = if (on) Hud.acc else Hud.sub), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun TextDialog(title: String, note: String, start: String, action: String = "Save", password: Boolean = false, onDone: (String) -> Unit, close: () -> Unit) {
    var text by remember { mutableStateOf(start) }
    val save = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); first.grab() }
    TvDialog(close) {
        Panel(Modifier.reveal(fromScale = .94f).width(520.dp), pad = 20.dp) {
            Text(title, style = Hud.h2)
            TvTextField(text, { text = it }, note, Modifier.padding(vertical = 12.dp), focusRequester = first, password = password)
            Row(Modifier.focusProperties { enter = { save } }.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pill(action, { onDone(text) }, primary = true, focusRequester = save)
                Pill("Cancel", close)
            }
        }
    }
}
