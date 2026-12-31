package app.jellytv

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import app.jellytv.data.DeviceProfiles
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import app.jellytv.player.Music
import com.personal.kiku.Connect
import com.personal.kiku.Deck
import com.personal.kiku.tv.Page
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import kotlinx.coroutines.delay
import java.time.LocalTime
import app.jellytv.ui.*

@OptIn(ExperimentalFoundationApi::class)
class MainActivity : ComponentActivity() {
    private lateinit var app: AppState
    private var resting by mutableStateOf(false)
    private var waking = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Music.init(this)
        DeviceProfiles.detect(this)
        app = AppState(this)
        // Artwork fades in instead of popping.
        coil.Coil.setImageLoader(coil.ImageLoader.Builder(this).crossfade(220).build())
        setContent {
            // Lay out on the same 960×540 dp canvas a 1080p/4K Google TV uses, whatever the screen.
            val base = LocalDensity.current
            val cfg = LocalConfiguration.current
            // The size setting then makes everything smaller or larger, leaving room for more or less.
            val tvDensity = Density(base.density * minOf(cfg.screenHeightDp / 540f, cfg.screenWidthDp / 960f) * app.uiScale / 100f, base.fontScale)
            CompositionLocalProvider(LocalApp provides app, LocalDensity provides tvDensity, LocalBringIntoViewSpec provides TvScroll) {
                Hud.video = app.screen is Screen.Video
                reducedMotion = !app.prefs.fullMotion
                var hour by remember { mutableIntStateOf(LocalTime.now().hour) }
                LaunchedEffect(Unit) { while (true) { delay(30_000); hour = LocalTime.now().hour } }
                Hud.page = Look.pick(app.prefs.theme, app.prefs.brightness, hour)
                Box(Modifier.fillMaxSize().background(Hud.bg)) {
                    if (!Hud.video) ThemeBackdrop(Hud.look)
                    // Typing slides the page up, only as far as the field needs to clear the keyboard.
                    var field by remember { mutableStateOf<Float?>(null) }
                    var tall by remember { mutableIntStateOf(0) }
                    val lift by animateFloatAsState(field?.let { minOf(0f, tall * .52f - it) } ?: 0f, label = "typing")
                    Box(Modifier.fillMaxSize().onSizeChanged { tall = it.height }.graphicsLayer { translationY = lift }) {
                        CompositionLocalProvider(LocalTyping provides { field = it }) { Router(app) }
                    }
                    AppDialogs(app)
                    app.music.Watch()
                    app.music.Windows()
                    // After four quiet minutes, unless a video is on.
                    LaunchedEffect(Unit) {
                        while (true) { delay(5000); if (app.screen is Screen.Video) Idle.touch() else if (Idle.ms > REST_AFTER) resting = true }
                    }
                    if (resting) Screensaver(app)
                    AnimatedVisibility(app.toast != null, Modifier.align(Alignment.BottomCenter).padding(24.dp),
                        enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
                        Text(app.toast ?: "", style = Hud.label.copy(color = Hud.onSel),
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Hud.sel)
                                .padding(horizontal = 20.dp, vertical = 10.dp))
                    }
                }
            }
        }
    }

    /** Time spent in another app isn't quiet time in this one. */
    override fun onStart() { super.onStart(); Idle.touch(); resting = false; app.keepSeerr(); Connect.screens++ }
    override fun onStop() { super.onStop(); Connect.screens-- }

    /** Media keys on the remote (play/pause etc.) drive music when no video is on screen. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Idle.touch()
        if (event.keyCode in VOLUME) return super.dispatchKeyEvent(event)
        // The press that wakes the screen does nothing else.
        if (resting) { resting = false; waking = true }
        if (waking) { if (event.action == KeyEvent.ACTION_UP) waking = false; return true }
        if (event.action == KeyEvent.ACTION_DOWN && app.screen !is Screen.Video && Deck.current != null) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { if (event.repeatCount == 0) Deck.toggle(); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { if (!Deck.playing) Deck.toggle(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { if (Deck.playing) Deck.toggle(); return true }
                KeyEvent.KEYCODE_MEDIA_NEXT -> { if (event.repeatCount == 0) Deck.next(); return true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { if (event.repeatCount == 0) Deck.prev(); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

private val VOLUME = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)
private const val REST_AFTER = 4 * 60_000L

/**
 * TV-style scrolling: leave focus alone while it's fully on screen; otherwise bring the
 * focused card to ~30% in from the edge so the whole row (and its title) is visible.
 */
@OptIn(ExperimentalFoundationApi::class)
private object TvScroll : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val margin = containerSize * 0.06f
        if (offset >= margin && offset + size <= containerSize - margin) return 0f
        val target = ((containerSize - size) * 0.3f).coerceAtLeast(0f)
        return offset - target
    }
}

@Composable
fun Router(app: AppState) {
    BackHandler(enabled = app.stack.size > 1) { app.back() }
    val top = app.stack.lastIndex
    app.stack.forEachIndexed { i, s ->
        // Very deep trails drop their oldest pages, which then load again on the way back.
        if (i < top - 6) return@forEachIndexed
        key(i, s) {
            // Video draws on its own surface, which can't fade, so it opens directly.
            if (s is Screen.Video) { if (i == top) VideoScreen(s) } else StackPage(i == top) { Page(s) }
        }
    }
}

@Composable
private fun Page(s: Screen) {
    when (s) {
        Screen.Setup -> SetupScreen()
        Screen.Profiles -> ProfilesScreen()
        is Screen.Password -> PasswordScreen(s)
        is Screen.PinCreate -> PinCreateScreen(s.profileId)
        is Screen.PinEnter -> PinEnterScreen(s.profileId)
        Screen.Main -> MainScreen()
        is Screen.JfDetail -> key(s) { JfDetailScreen(s.id) }
        is Screen.SeerrDetail -> key(s) { SeerrDetailScreen(s.type, s.tmdbId) }
        is Screen.SeerrPerson -> key(s) { SeerrPersonScreen(s.id) }
        is Screen.SeerrCollection -> key(s) { SeerrCollectionScreen(s.id) }
        is Screen.SeerrBrowse -> key(s) { SeerrBrowseScreen(s) }
        is Screen.JfPerson -> key(s) { JfPersonScreen(s.id, s.name) }
        is Screen.Video -> Unit
        is Screen.Music -> LocalApp.current.music.Page(s.place)
        Screen.Settings -> SettingsScreen()
    }
}
