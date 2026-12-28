package app.jellytv.ui

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawscope.Stroke
import app.jellytv.LocalApp
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

/** The highlight: a ring just outside the item, so it shows on any colour or picture. */
private fun Modifier.focusRing(shape: Shape, on: () -> Float) = drawWithContent {
    drawContent()
    val a = on()
    if (a <= .01f) return@drawWithContent
    val out = 3.5.dp.toPx() // 2 dp gap, then a 3 dp line drawn on its centre
    val r = when (val o = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rounded -> o.roundRect.topLeftCornerRadius.x
        else -> 0f
    }
    drawRoundRect(Hud.acc, Offset(-out, -out), Size(size.width + out * 2, size.height + out * 2), CornerRadius(r + out),
        alpha = a.coerceIn(0f, 1f), style = Stroke(3.dp.toPx()))
}

/**
 * Everything the remote can land on. The highlight is a ring with a slight lift. OK acts, and holding it
 * calls [onLongClick]; then a normal press acts on release, so the two don't clash.
 */
@Composable
fun Focusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    color: Color = Hud.card,
    scaleOnFocus: Float = 1.05f,
    focusRequester: FocusRequester? = null,
    edge: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val tapped by src.collectIsPressedAsState()
    // 0 = up, 1 = OK is down, 2 = held long enough for the menu
    var ok by remember { mutableIntStateOf(0) }
    val lift = animateFloatAsState(if (focused) 1f else 0f, FocusSpring, label = "lift")
    val press = animateFloatAsState(if (tapped || ok == 1) .96f else 1f, FocusSpring, label = "press")
    val fill = animateColorAsState(color, tween(140), label = "fill")
    val place = LocalPlace.current
    val own = remember { FocusRequester() }
    val fr = focusRequester ?: own
    Box(
        modifier
            .zIndex(if (focused) 1f else 0f) // so neighbours don't cover the ring
            .focusRequester(fr)
            .onFocusChanged { if (it.isFocused) place.last = fr else ok = 0 }
            .graphicsLayer {
                scaleX = if (reducedMotion) 1f else (1f + (scaleOnFocus - 1f) * lift.value) * press.value
                scaleY = scaleX
            }
            .then(if (scaleOnFocus > 1.03f) Modifier.glow { lift.value } else Modifier)
            .focusRing(shape) { lift.value }
            .clip(shape)
            .drawBehind { drawRect(fill.value) }
            .then(if (edge) Modifier.border(1.dp, Hud.edge, shape) else Modifier)
            .then(if (onLongClick == null) Modifier.onPreviewKeyEvent { e ->
                // Letting go of OK only counts if it was pressed here, not on the page before.
                if (e.key != Key.DirectionCenter && e.key != Key.Enter) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) { if (e.nativeKeyEvent.repeatCount == 0) ok = 1; false }
                else { val mine = ok == 1; ok = 0; !mine }
            } else Modifier.onPreviewKeyEvent { e ->
                if (e.key != Key.DirectionCenter && e.key != Key.Enter) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    if (e.nativeKeyEvent.repeatCount == 0) ok = 1
                    else if (ok == 1) { ok = 2; onLongClick() }
                } else if (e.type == KeyEventType.KeyUp) {
                    val short = ok == 1
                    ok = 0
                    if (short) onClick()
                }
                true
            })
            .clickable(interactionSource = src, indication = null, onClick = onClick),
    ) { content(focused) }
}

/** Handles one arrow key; holding it down doesn't race through. */
fun Modifier.onArrow(key: Key, enabled: Boolean = true, action: () -> Unit) = onPreviewKeyEvent { e ->
    if (!enabled || e.key != key || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    if (e.nativeKeyEvent.repeatCount == 0) action()
    true
}

/** Moves the highlight here, trying again while a page or dialog is still being laid out. */
suspend fun FocusRequester.grab() { for (n in 1..15) { if (runCatching { requestFocus() }.isSuccess) return; delay(40) } }

/** For a whole page: whenever nothing on it has the highlight, gives it to [first], or else to the first thing there is. */
@Composable
fun Modifier.keepFocus(first: FocusRequester? = null): Modifier {
    val group = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    val showing = LocalShowing.current
    val place = LocalPlace.current
    LaunchedEffect(showing) {
        // Android may have picked a spot of its own while the pages changed, so this asks even if something is highlighted.
        // Coming back to a page returns to what was highlighted on it.
        val want = place.back ?: first
        if (!showing || want == null) return@LaunchedEffect
        for (n in 1..12) { if (runCatching { want.requestFocus() }.isSuccess) break; delay(60) }
        place.back = null
    }
    LaunchedEffect(has, showing) {
        while (showing && !has) {
            delay(80)
            if (has) break
            if (first != null) runCatching { first.requestFocus() }
            delay(40)
            if (!has) runCatching { group.requestFocus() }
        }
    }
    return onFocusChanged { has = it.hasFocus }.focusRequester(group).focusGroup()
}

/**
 * For the top of a page: landing on anything in it scrolls to the very top, so the title and text above the buttons show again.
 * [above] is for a first row that has only text over it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pageTop(above: Boolean = false): Modifier {
    var h by remember { mutableIntStateOf(0) }
    val whole = remember { object : BringIntoViewResponder {
        override fun calculateRectForParent(localRect: Rect) = Rect(0f, if (above) -100_000f else 0f, 1f, h.toFloat())
        override suspend fun bringChildIntoView(localRect: () -> Rect?) {}
    } }
    return onSizeChanged { h = it.height }.bringIntoViewResponder(whole)
}

/** For a row: ◀ ▶ stop at its ends instead of jumping to whatever is further along on another line. */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.rowEnds() = focusProperties {
    exit = { if (it == FocusDirection.Left || it == FocusDirection.Right) FocusRequester.Cancel else FocusRequester.Default }
}.focusGroup()

/** For a row of cards: also, coming back to it returns to the card you left. */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.rowFocus() = rowEnds().focusRestorer()

@Composable
fun Panel(modifier: Modifier = Modifier, pad: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(Hud.look.radius)
    Column(modifier.clip(shape).background(Hud.card).border(1.dp, Hud.edge, shape).padding(pad), content = content)
}

@Composable
fun SectionTitle(title: String, meta: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
        Text(Hud.heading(title), style = Hud.section)
        if (meta != null) Text("  $meta", style = Hud.data)
    }
}

/** Pill button (tabs, actions). */
@Composable
fun Pill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    icon: ImageVector? = null,
    primary: Boolean = false,
    danger: Boolean = false,
    focusRequester: FocusRequester? = null,
    hPad: Dp = 16.dp,
    bare: Boolean = false,
) {
    val c = when { primary -> Hud.onAcc; danger -> Hud.bad; active -> Hud.onSel; else -> Hud.sub }
    Focusable(
        onClick, modifier, RoundedCornerShape(50),
        color = when { primary -> Hud.acc; active -> Hud.sel; bare -> Hud.high.copy(alpha = 0f); else -> Hud.high },
        scaleOnFocus = 1.03f, focusRequester = focusRequester, edge = false,
    ) { f ->
        Row(Modifier.padding(horizontal = hPad, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            val tint = if (f && !primary && !danger && !active) Hud.ink else c
            if (icon != null) {
                androidx.compose.material3.Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
                if (text.isNotEmpty()) Spacer(Modifier.width(8.dp))
            }
            if (text.isNotEmpty()) Text(text, style = Hud.label.copy(color = tint), maxLines = 1)
        }
    }
}

/** [label] is what a screen reader says. */
@Composable
fun RoundIcon(icon: ImageVector?, label: String, onClick: () -> Unit, size: Dp = 46.dp, big: Boolean = false,
              modifier: Modifier = Modifier, tint: Color = Hud.ink, focusRequester: FocusRequester? = null,
              text: String? = null, active: Boolean = false) {
    val c = if (big) Hud.onAcc else if (active) Hud.onSel else tint
    Focusable(
        onClick, modifier.size(size).semantics { contentDescription = label }, CircleShape, color = if (big) Hud.acc else if (active) Hud.sel else Hud.high,
        scaleOnFocus = 1.03f, edge = false, focusRequester = focusRequester,
    ) {
        if (icon != null) androidx.compose.material3.Icon(icon, null, tint = c, modifier = Modifier.align(Alignment.Center).size(size * .46f))
        if (text != null) Text(text, style = Hud.label.copy(color = c, fontSize = 17.sp), modifier = Modifier.align(Alignment.Center).clearAndSetSemantics {})
    }
}

/** What a picture's space holds until the picture arrives. */
@Composable
fun artBrush() = Brush.linearGradient(listOf(Hud.high, Hud.card))

/** Poster tile with title underneath. */
@Composable
fun PosterCard(
    title: String, subtitle: String?, image: String?, onClick: () -> Unit,
    width: Dp = 120.dp, aspect: Float = 2f / 3f, progress: Float = 0f, badge: String? = null,
    modifier: Modifier = Modifier, focusRequester: FocusRequester? = null,
    onLongClick: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier.width(width).onFocusChanged { focused = it.hasFocus }) {
        Focusable(onClick, Modifier.fillMaxWidth().aspectRatio(aspect), RoundedCornerShape(12.dp),
            color = Hud.card, focusRequester = focusRequester, scaleOnFocus = 1.07f, onLongClick = onLongClick) {
            Box(Modifier.fillMaxSize().background(artBrush()))
            Text(title, style = Hud.label.copy(color = Hud.sub), maxLines = 3,
                modifier = Modifier.align(Alignment.Center).padding(8.dp))
            if (image != null) AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (badge != null) Text(badge, style = Hud.data.copy(color = Color.White, fontSize = 11.sp),
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color(0xAA000000)).padding(horizontal = 7.dp, vertical = 2.dp))
            if (progress > 0f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Hud.track)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Hud.prog))
            }
        }
        // A title too long for the card scrolls while the card is focused.
        Text(title, style = Hud.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 9.dp).then(if (focused && !reducedMotion) Modifier.basicMarquee(initialDelayMillis = 900) else Modifier))
        if (!subtitle.isNullOrBlank()) Text(subtitle, style = Hud.data, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun <T> ShelfRow(title: String, meta: String? = null, items: List<T>, card: @Composable (T) -> Unit) {
    if (items.isEmpty()) return
    Column(Modifier.padding(bottom = 18.dp)) {
        SectionTitle(title, meta, Modifier.padding(start = 4.dp))
        LazyRow(Modifier.bleed(28.dp).rowFocus(), horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 34.dp, vertical = 8.dp)) {
            items(items) { card(it) }
        }
    }
}

@Composable
fun Clock(modifier: Modifier = Modifier, big: Boolean = true) {
    if (!LocalApp.current.prefs.showClock) return
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { now = Date(); delay(10_000) } }
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(now), style = Hud.dataBig.copy(fontSize = if (big) 28.sp else 20.sp), maxLines = 1, softWrap = false)
        Text(SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(now), style = Hud.data, maxLines = 1, softWrap = false)
    }
}

@Composable
fun Loading(text: String = "Loading…") {
    // Most loads finish at once at home, so only mention it when one takes a while.
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(350); show = true }
    if (show) Message(text)
}

@Composable
fun Message(text: String) {
    Box(Modifier.fillMaxSize().reveal(), contentAlignment = Alignment.Center) { Text(text, style = Hud.data.copy(fontSize = 14.sp)) }
}

/** What went wrong. With [take] it's the whole page, so Try again gets the highlight. */
@Composable
fun ErrorBox(msg: String, retry: (() -> Unit)? = null, take: Boolean = false) {
    val fr = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().then(if (take) Modifier.keepFocus(fr) else Modifier), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(msg, style = Hud.text.copy(color = Hud.bad))
        if (retry != null) { Spacer(Modifier.height(12.dp)); Pill("Try again", retry, focusRequester = fr) }
    }
}

@Composable
fun StatusDot(color: Color) = Box(Modifier.size(8.dp).clip(CircleShape).background(color))

fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun fmtRuntime(ms: Long): String {
    val m = ms / 60000
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}
