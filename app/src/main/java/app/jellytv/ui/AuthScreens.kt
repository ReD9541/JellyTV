package app.jellytv.ui

import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import app.jellytv.data.Store
import app.jellytv.data.Http
import app.jellytv.data.findServers
import app.jellytv.data.FoundServer
import app.jellytv.BuildConfig
import android.view.KeyEvent as AKey
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.jellytv.LocalApp
import app.jellytv.Screen
import app.jellytv.data.ApiException
import app.jellytv.data.Profile
import app.jellytv.data.Jellyfin
import app.jellytv.data.Seerr
import app.jellytv.data.attempt

/** Told where the bottom of a field is while someone types in it, so the page can slide clear of the keyboard. */
val LocalTyping = staticCompositionLocalOf<(Float?) -> Unit> { {} }

/**
 * A text field that plays nicely with a D-pad: the remote first lands on the box,
 * OK opens the on-screen keyboard, Done/Next closes it and hands focus back.
 */
@Composable
fun TvTextField(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    password: Boolean = false, keyboard: KeyboardType = KeyboardType.Text, onDone: () -> Unit = {},
    focusRequester: FocusRequester = remember { FocusRequester() },
) {
    var editing by remember { mutableStateOf(false) }
    val inner = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val typing = LocalTyping.current
    val bottom = remember { floatArrayOf(0f) }
    LaunchedEffect(editing) {
        if (!editing) return@LaunchedEffect
        typing(bottom[0])
        try {
            inner.requestFocus(); kb?.show()
            // Back closes the keyboard without telling the field, so watch for it.
            var seen = false
            while (true) {
                delay(150)
                val up = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
                if (up) seen = true else if (seen) { editing = false; runCatching { focusRequester.requestFocus() }; break }
            }
        } finally { typing(null) }
    }
    Column(modifier) {
        Text(label, style = Hud.data, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        Focusable({ editing = true }, Modifier.fillMaxWidth().height(52.dp).onGloballyPositioned { if (!editing) bottom[0] = it.boundsInRoot().bottom }, RoundedCornerShape(14.dp),
            focusRequester = focusRequester, scaleOnFocus = 1.02f) { f ->
            BasicTextField(
                value, onChange, singleLine = true,
                textStyle = Hud.h2.copy(fontSize = 19.sp, color = Hud.ink),
                cursorBrush = SolidColor(Hud.acc),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboard, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { editing = false; kb?.hide(); focusRequester.requestFocus(); onDone() }),
                modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(horizontal = 16.dp)
                    .focusRequester(inner)
                    .focusProperties { canFocus = editing }
                    .onFocusChanged { if (!it.isFocused && editing) editing = false },
            )
            if (value.isEmpty() && !editing) Text(if (f) "Press OK to type" else "", style = Hud.data,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp))
        }
    }
}

// ---------------------------------------------------------------- server setup

@Composable
fun SetupScreen() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var jf by remember { mutableStateOf(app.store.jellyfinUrls.joinToString("  ")) }
    var seerr by remember { mutableStateOf(app.store.seerrUrls.joinToString("  ")) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var skipped by remember { mutableStateOf<String?>(null) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); first.grab() }

    fun split(s: String) = s.split(" ", ",", "\n").map { it.trim().trimEnd('/') }.filter { it.isNotEmpty() }
        .map { if ("://" in it) it else "http://$it" }

    var found by remember { mutableStateOf<List<FoundServer>>(emptyList()) }
    LaunchedEffect(Unit) { found = findServers() }

    fun connect() {
        if (busy) return
        val urls = split(jf)
        if (urls.isEmpty()) { result = "Type your Jellyfin address first."; return }
        busy = true; result = null
        val hadJf = app.store.jellyfinUrls; val hadSeerr = app.store.seerrUrls; val jfWas = app.jfBase; val seerrWas = app.seerrBase
        app.store.jellyfinUrls = urls; app.store.seerrUrls = split(seerr)
        scope.launch {
            var ok = false
            try {
                ok = app.connect()
                if (!ok && urls.none { u -> u.substringAfter("://").contains(":") }) {
                    // Jellyfin's usual port is easy to leave out.
                    app.store.jellyfinUrls = urls + urls.filter { it.startsWith("http://") }.map { "$it:8096" }
                    ok = app.connect()
                }
                if (ok && app.seerrBase == null && app.store.seerrUrls.isEmpty()) {
                    // Jellyseerr often runs next to Jellyfin.
                    val host = runCatching { java.net.URI(app.jfBase!!).host }.getOrNull()
                    if (host != null && Http.pickReachable(listOf("http://$host:5055"), "/api/v1/settings/public") != null) {
                        app.store.seerrUrls = listOf("http://$host:5055"); app.connect()
                    }
                }
            } finally {
                busy = false
                // Addresses that don't work never replace the ones that did.
                if (!ok && app.store.configured) { app.store.jellyfinUrls = hadJf; app.store.seerrUrls = hadSeerr; app.jfBase = jfWas; app.seerrBase = seerrWas }
            }
            if (ok) app.store.configured = true
            if (ok && app.seerrBase == null && app.store.seerrUrls.isNotEmpty() && skipped != seerr) {
                skipped = seerr
                result = "${app.ownName} is connected, but Jellyseerr didn't answer. Try the address you use in a browser, or press Connect again to go on without it."
            } else if (ok) {
                app.say("Connected to ${app.ownName}" + if (app.seerrBase != null) " and Jellyseerr" else "")
                app.signOut() // to "Who's watching?", leaving nobody signed in to the old address
            } else result = "No Jellyfin server answered there. Check the address and that the server is on."
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 56.dp, vertical = 32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Logo(); Spacer(Modifier.weight(1f)); Clock() }
        Spacer(Modifier.height(20.dp))
        Text("Connect to your server", style = Hud.h1)
        Text("For example http://192.168.1.50:8096. You can add more addresses with a space between them, such as one for away from home. The app uses the first that answers.",
            style = Hud.text, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp).widthIn(max = 760.dp))
        if (found.isNotEmpty()) {
            Text("On your network", style = Hud.data, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                found.take(4).forEach { s -> Pill("${s.name}  ${s.address.substringAfter("://")}", { jf = s.address; connect() }, icon = Icons.Default.Dns, active = jf == s.address) }
            }
        }
        TvTextField(jf, { jf = it }, "Jellyfin addresses", Modifier.widthIn(max = 760.dp), focusRequester = first, keyboard = KeyboardType.Uri)
        Spacer(Modifier.height(14.dp))
        TvTextField(seerr, { seerr = it }, "Jellyseerr addresses, if you use it for requests", Modifier.widthIn(max = 760.dp), keyboard = KeyboardType.Uri)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill(if (busy) "Connecting…" else "Connect", { connect() }, primary = true, icon = Icons.Default.Link)
            if (Store.DEFAULT_JELLYFIN.isNotEmpty()) Pill("Reset to defaults", {
                jf = Store.DEFAULT_JELLYFIN.joinToString("  "); seerr = Store.DEFAULT_SEERR.joinToString("  ")
            })
            if (result != null) Text(result!!, style = Hud.text.copy(color = Hud.bad), modifier = Modifier.widthIn(max = 600.dp))
        }
    }
}

// ---------------------------------------------------------------- who's watching

@Composable
fun ProfilesScreen() {
    val app = LocalApp.current
    // Whoever watched last comes first, from the start, so tiles don't move under the highlight.
    fun known() = app.store.profiles().sortedWith(compareByDescending<Profile> { it.id == app.store.lastProfileId }.thenBy { it.name.lowercase() })
    var profiles by remember { mutableStateOf(known()) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val first = remember { FocusRequester() }

    LaunchedEffect(attempt) {
        error = null
        // Just after the TV wakes up its Wi-Fi may not be ready, so this keeps trying.
        while (app.jfBase == null && !app.connect()) { error = "Can't reach your Jellyfin server."; delay(3000) }
        error = null
        attempt { app.guestJf().publicUsers() }.getOrNull()?.let { users ->
            app.store.mergeServerUsers(users.map { Profile(it.id, it.name, it.hasImage) })
        }
        val none = profiles.isEmpty()
        profiles = known()
        if (none) { delay(50); first.grab() }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 32.dp).keepFocus(first)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Logo(); Spacer(Modifier.weight(1f)); Clock() }
        Spacer(Modifier.weight(1f))
        Text("Who's watching?", style = Hud.h1.copy(fontSize = 38.sp), modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(app.jfBase?.let { app.reported.takeIf { n -> n != app.serverName } ?: "" } ?: "Connecting…", style = Hud.data,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp, bottom = 28.dp))
        if (error != null) {
            Column(Modifier.align(Alignment.CenterHorizontally), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error!!, style = Hud.text.copy(color = Hud.bad))
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Pill("Try again", { attempt++ }, focusRequester = first, primary = true)
                    Pill("Server settings", { app.go(Screen.Setup) })
                }
            }
        } else {
            LazyRow(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(28.dp),
                contentPadding = PaddingValues(28.dp)) {
                items(profiles, key = { it.id }) { p ->
                    val pin = p.hasPin && (app.wrongPins[p.id] ?: 0) < MAX_TRIES
                    ProfileTile(p.name, if (p.hasImage && app.jfBase != null) app.guestJf().userImage(p.id) else null,
                        when { p.signedIn && pin -> "PIN"; p.signedIn && !p.hasPin -> "Set PIN"; else -> "Sign in" },
                        if (p.id == profiles.first().id) first else null) {
                        app.go(when {
                            p.signedIn && pin -> Screen.PinEnter(p.id)
                            p.signedIn && !p.hasPin -> Screen.PinCreate(p.id)
                            else -> Screen.Password(p.id, p.name)
                        })
                    }
                }
                item {
                    ProfileTile("Add user", null, "Jellyfin login", if (profiles.isEmpty()) first else null, add = true) {
                        app.go(Screen.Password(null))
                    }
                }
            }
        }
        Spacer(Modifier.weight(1.3f))
        Row(Modifier.align(Alignment.CenterHorizontally)) { Pill("Server settings", { app.go(Screen.Setup) }, icon = Icons.Default.Dns) }
    }
}

@Composable
private fun ProfileTile(name: String, image: String?, hint: String, fr: FocusRequester?, add: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(120.dp)) {
        Focusable(onClick, Modifier.size(104.dp), CircleShape, color = Hud.high,
            focusRequester = fr, scaleOnFocus = 1.07f) { f ->
            if (add) Icon(Icons.Default.Add, null, tint = if (f) Hud.acc else Hud.sub, modifier = Modifier.align(Alignment.Center).size(40.dp))
            else Text(name.take(1).uppercase(), style = Hud.section.copy(fontSize = 44.sp, color = Hud.sub), modifier = Modifier.align(Alignment.Center))
            if (image != null) AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Text(name, style = Hud.h2.copy(fontSize = 18.sp), modifier = Modifier.padding(top = 10.dp), maxLines = 1)
        Text(hint, style = Hud.data)
    }
}

// ---------------------------------------------------------------- password (first sign-in on this device)

@Composable
fun PasswordScreen(s: Screen.Password) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf(s.name) }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val userFr = remember { FocusRequester() }
    val passFr = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(50); if (s.profileId == null) userFr.grab() else passFr.grab() }

    fun submit() {
        if (busy || user.isBlank()) return
        busy = true; error = null
        scope.launch {
            try {
                if (app.jfBase == null && !app.connect()) { error = "Can't reach your Jellyfin server."; return@launch }
                val jf = app.guestJf()
                val (u, token) = jf.login(user.trim(), pass)
                // Jellyseerr uses the same Jellyfin credentials; it's optional, so failures don't block sign-in.
                val cookie = app.reachSeerr()?.let { base ->
                    attempt { Seerr(base).login(user.trim(), pass) }.onFailure {
                        app.say("Signed in to Jellyfin. Jellyseerr sign-in failed: ${it.message}")
                    }.getOrNull()
                }
                val old = app.store.profile(u.id)
                app.store.upsert((old ?: Profile(u.id, u.name, u.hasImage)).copy(
                    name = u.name, hasImage = u.hasImage, token = token, seerrCookie = cookie ?: old?.seerrCookie, isAdmin = u.isAdmin, mayDelete = u.canDelete,
                    pinHash = null, pinSalt = null))
                // An admin can see every account, so all of them show up on "Who's watching?".
                if (u.isAdmin) attempt { jf.allUsers() }.getOrNull()?.let { all ->
                    app.store.mergeServerUsers(all.map { Profile(it.id, it.name, it.hasImage) })
                }
                app.wrongPins.remove(u.id)
                app.replace(Screen.PinCreate(u.id))
            } catch (e: CancellationException) { throw e // left the page
            } catch (e: ApiException) {
                error = if (e.code == 401) "Wrong username or password." else e.message
            } catch (e: Exception) {
                error = "Couldn't reach the server (${e.message})"
            } finally { busy = false }
        }
    }

    Row(Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = 48.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Logo()
            Spacer(Modifier.height(24.dp))
            Text(if (s.profileId == null) "Add a user" else "Sign in as ${s.name}", style = Hud.h1)
            Text("Use your Jellyfin password once. After this you'll pick a 4-digit PIN for this TV.",
                style = Hud.text, modifier = Modifier.padding(top = 8.dp).widthIn(max = 380.dp))
            if (BuildConfig.DELETE_ONLY_FOR.isNotEmpty() && s.name.equals(BuildConfig.DELETE_ONLY_FOR, true))
                Text("This account can delete media", style = Hud.data, modifier = Modifier.padding(top = 10.dp))
        }
        Column(Modifier.weight(1f).widthIn(max = 460.dp)) {
            if (s.profileId == null) {
                TvTextField(user, { user = it }, "Username", focusRequester = userFr, onDone = { passFr.requestFocus() })
                Spacer(Modifier.height(14.dp))
            }
            TvTextField(pass, { pass = it }, "Password", password = true, focusRequester = passFr, onDone = { submit() })
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill(if (busy) "Signing in…" else "Sign in", { submit() }, primary = true, icon = Icons.AutoMirrored.Filled.Login)
            }
            if (error != null) Text(error!!, style = Hud.text.copy(color = Hud.bad), modifier = Modifier.padding(top = 12.dp))
        }
    }
}

// ---------------------------------------------------------------- PINs

@Composable
fun PinCreateScreen(profileId: String) {
    val app = LocalApp.current
    val p = remember { app.store.profile(profileId) } ?: return
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var resetKey by remember { mutableIntStateOf(0) }
    PinPad(
        title = if (first == null) "Create a PIN" else "Confirm your PIN",
        subtitle = if (first == null) "Four digits, asked each time you pick ${p.name}" else "Enter it once more",
        name = p.name, error = error, resetKey = resetKey,
        image = if (p.hasImage && app.jfBase != null) app.guestJf().userImage(p.id) else null,
    ) { pin ->
        if (first == null) { first = pin; error = null; resetKey++ }
        else if (pin == first) {
            app.store.setPin(p.id, pin)
            if (app.activate(app.store.profile(p.id)!!)) {
                app.reset(Screen.Main)
                app.say("PIN set. Welcome, ${p.name}")
            } else { app.reset(Screen.Profiles); app.say("PIN set, but the server can't be reached") }
        } else { first = null; error = "Those didn't match. Start again."; resetKey++ }
    }
}

@Composable
fun PinEnterScreen(profileId: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val p = remember { app.store.profile(profileId) } ?: return
    var error by remember { mutableStateOf<String?>(null) }
    var resetKey by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    PinPad("Enter PIN", if (busy) "Checking…" else p.name, p.name, error, resetKey,
        image = if (p.hasImage && app.jfBase != null) app.guestJf().userImage(p.id) else null,
        extra = { Pill("Forgot PIN? Use your password", { app.replace(Screen.Password(p.id, p.name)) }) }) { pin ->
        if (busy) return@PinPad
        if (app.store.checkPin(p, pin)) {
            busy = true
            scope.launch {
                val base = app.jfBase ?: if (app.connect()) app.jfBase else null
                if (base == null) { busy = false; error = "Can't reach your Jellyfin server."; resetKey++; return@launch }
                // Make sure the saved session is still valid; if not, ask for the password again.
                val me = attempt { Jellyfin(base, app.store.deviceId, p.token, p.id).me() }
                if ((me.exceptionOrNull() as? ApiException)?.code == 401) {
                    app.store.signOut(p.id)
                    app.replace(Screen.Password(p.id, p.name))
                    app.say("Your sign-in has expired. Sign in again.")
                } else {
                    app.wrongPins.remove(p.id)
                    me.getOrNull()?.let { u -> app.store.upsert(p.copy(isAdmin = u.isAdmin, mayDelete = u.canDelete, name = u.name, hasImage = u.hasImage)) }
                    app.activate(app.store.profile(p.id) ?: p)
                    app.reset(Screen.Main)
                }
            }
        } else {
            val tries = (app.wrongPins[p.id] ?: 0) + 1
            app.wrongPins[p.id] = tries
            error = "Wrong PIN"
            if (tries >= MAX_TRIES) { app.replace(Screen.Password(p.id, p.name)); app.say("Too many tries. Use your password.") }
            resetKey++
        }
    }
}

/** Wrong PINs in a row before only the password will do. */
private const val MAX_TRIES = 5

@Composable
private fun PinPad(
    title: String, subtitle: String, name: String, error: String?, resetKey: Int,
    extra: (@Composable () -> Unit)? = null, image: String? = null, onComplete: (String) -> Unit,
) {
    var pin by remember(resetKey) { mutableStateOf("") }
    val shake = remember { Animatable(0f) }
    val firstKey = remember { FocusRequester() }
    LaunchedEffect(resetKey) {
        if (error != null) { for (x in listOf(14f, -12f, 8f, -5f, 0f)) shake.animateTo(x) }
        delay(30); firstKey.grab()
    }
    androidx.activity.compose.BackHandler(LocalShowing.current && pin.isNotEmpty()) { pin = pin.dropLast(1) }
    fun press(d: String) {
        if (pin.length >= 4) return
        pin += d
        if (pin.length == 4) { val done = pin; onComplete(done) }
    }

    Row(
        Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 28.dp)
            .onPreviewKeyEvent { e ->
                // Number keys (keyboard / some remotes) also work.
                if (e.type == KeyEventType.KeyDown) {
                    val code = e.nativeKeyEvent.keyCode
                    if (code in AKey.KEYCODE_0..AKey.KEYCODE_9) { press((code - AKey.KEYCODE_0).toString()); true }
                    else if (code == AKey.KEYCODE_DEL) { pin = pin.dropLast(1); true } else false
                } else false
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Logo()
            Spacer(Modifier.height(28.dp))
            Box(Modifier.size(72.dp).clip(CircleShape).background(Hud.high), contentAlignment = Alignment.Center) {
                Text(name.take(1).uppercase(), style = Hud.section.copy(fontSize = 32.sp))
                if (image != null) AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Spacer(Modifier.height(14.dp))
            Text(title, style = Hud.h1)
            Text(subtitle, style = Hud.text, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(22.dp))
            Row(Modifier.offset(x = shake.value.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(4) { i ->
                    val filled = i < pin.length
                    Box(Modifier.size(22.dp).clip(CircleShape)
                        .background(if (filled) Hud.acc else Hud.high)
                        .border(1.dp, if (filled) Hud.acc else Hud.edge, CircleShape))
                }
            }
            Text(error ?: " ", style = Hud.text.copy(color = Hud.bad), modifier = Modifier.padding(top = 14.dp))
            if (extra != null) { Spacer(Modifier.height(10.dp)); extra() }
        }
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫")
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            keys.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { k ->
                        if (k.isEmpty()) Spacer(Modifier.size(70.dp))
                        else Focusable(
                            { if (k == "⌫") pin = pin.dropLast(1) else press(k) },
                            Modifier.size(70.dp), CircleShape, color = Hud.high, scaleOnFocus = 1.03f, edge = false, focusRequester = if (k == "5") firstKey else null,
                        ) { f ->
                            if (k == "⌫") Icon(Icons.AutoMirrored.Filled.Backspace, null, tint = if (f) Hud.ink else Hud.sub,
                                modifier = Modifier.align(Alignment.Center))
                            else Text(k, style = Hud.dataBig.copy(textAlign = TextAlign.Center),
                                modifier = Modifier.align(Alignment.Center))
                        }
                    }
                }
            }
        }
    }
}
