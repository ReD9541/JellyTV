package app.jellytv.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Motion modelled on the Google TV home screen: quick to start, soft to settle, no bounce.
// Everything animates in the draw phase, because the Chromecast's CPU can't afford a recomposition per frame.
// Compose skips these animations when the TV's animator scale is 0.

/** Set from the profile's Motion setting: fades stay, movement goes. */
var reducedMotion by mutableStateOf(false)

val Settle = CubicBezierEasing(.1f, .8f, .2f, 1f)
val FocusSpring = spring<Float>(dampingRatio = .85f, stiffness = 420f)

/** Plays once when the content first appears (or when [key] changes). */
@Composable
fun Modifier.reveal(key: Any? = Unit, dx: Dp = 0.dp, dy: Dp = 0.dp, fromScale: Float = 1f): Modifier {
    val p = remember(key) { Animatable(0f) }
    LaunchedEffect(p) { p.animateTo(1f, tween(320, easing = Settle)) }
    return graphicsLayer {
        alpha = p.value
        if (reducedMotion) return@graphicsLayer
        val left = 1f - p.value
        translationX = dx.toPx() * left
        translationY = dy.toPx() * left
        scaleX = 1f - (1f - fromScale) * left
        scaleY = scaleX
    }
}

/** What a page remembers while others are open on top of it: whether it's showing, and where the highlight was. */
class Place {
    var last: FocusRequester? = null
    var back: FocusRequester? = null // [last] at the moment the page was covered
}
val LocalPlace = staticCompositionLocalOf { Place() }
val LocalShowing = compositionLocalOf { true }

/**
 * One page of the stack. A page that's covered stays loaded but isn't drawn and can't be reached, so Back returns
 * to the same row and card. Opening grows a page into place; going back shrinks the previous one down to it.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun StackPage(showing: Boolean, content: @Composable () -> Unit) {
    val place = remember { Place() }
    val covered = remember { booleanArrayOf(false) }
    val from = remember(showing) { if (covered[0]) 1.04f else .96f }
    val focus = LocalFocusManager.current
    LaunchedEffect(showing) { if (!showing) { covered[0] = true; place.back = place.last; focus.clearFocus(force = true) } }
    CompositionLocalProvider(LocalPlace provides place, LocalShowing provides showing) {
        Box(Modifier.fillMaxSize().layout { m, c -> val p = m.measure(c); layout(p.width, p.height) { if (showing) p.place(0, 0) } }
            .reveal(showing, fromScale = from)
            // A covered page may still be loading; it mustn't take the remote when it's done.
            .focusProperties { enter = { if (showing) FocusRequester.Default else FocusRequester.Cancel } }.focusGroup()) { content() }
    }
}

/** Soft light behind the focused card, or in Haruki and Neutral a coloured shadow under it. */
fun Modifier.glow(strength: () -> Float) = drawBehind {
    val color = Hud.look.glow
    val a = strength().coerceIn(0f, 1f)
    if (a <= 0f) return@drawBehind
    val spread = 24.dp.toPx()
    val r = size.width / 2 + spread
    translate(0f, Hud.look.glowDrop.toPx()) {
        scale(1f, (size.height / 2 + spread) / r) {
            drawCircle(Brush.radialGradient(.55f to color.copy(alpha = color.alpha * a), 1f to Color.Transparent, center = center, radius = r), r)
        }
    }
}

/** Lets a row run past its parent's side padding, so cards slide off the edge of the screen. */
fun Modifier.bleed(side: Dp) = layout { m, c ->
    val extra = side.roundToPx()
    val p = m.measure(c.copy(minWidth = 0, maxWidth = c.maxWidth + extra * 2))
    layout(c.maxWidth, p.height) { p.place(-extra, 0) }
}

/** Three bars that move while music plays and rest when it's paused. */
@Composable
fun PlayingBars(playing: Boolean, modifier: Modifier = Modifier, color: Color = Hud.prog) {
    val levels = if (!playing || !LocalShowing.current || reducedMotion) null else {
        val t = rememberInfiniteTransition(label = "bars")
        listOf(420, 560, 490).map { ms ->
            t.animateFloat(.3f, 1f, infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bar")
        }
    }
    Canvas(modifier.size(14.dp, 12.dp)) {
        val w = size.width / 5
        repeat(3) { i ->
            val h = size.height * (levels?.get(i)?.value ?: .3f)
            drawRect(color, Offset(i * 2 * w, size.height - h), Size(w, h))
        }
    }
}
