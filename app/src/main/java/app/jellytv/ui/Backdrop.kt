package app.jellytv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.sin
import kotlin.random.Random

/** Counts up when someone chooses a theme, which plays that theme's one-time animation. */
var themeMoment by mutableIntStateOf(0)

private val petal = PathParser().parsePathString(
    "M0 0C-2.2-2.2-5.5-5.2-5.3-7.2-5.2-9.4-3-10.4-1.6-10L0-8.2 1.6-10C3-10.4 5.2-9.4 5.3-7.2 5.5-5.2 2.2-2.2 0 0z").toPath()
private val twigs = PathParser().parsePathString("M970 105C900 62 850 92 730 58M862 78q12 34-4 66").toPath()
private val slab = PathParser().parsePathString("M0 0H610L358 540H0z").toPath()
private val pink = Color(0xFFF4A6BE)

private class Petal(r: Random) {
    val x = 700f + r.nextFloat() * 240f; val y = 60f + r.nextFloat() * 100f
    val start = r.nextFloat() * .35f; val drift = 260f + r.nextFloat() * 380f
    val sway = 20f + r.nextFloat() * 40f; val spin = 200f + r.nextFloat() * 500f; val size = 1.1f + r.nextFloat() * .9f
}

/** What sits behind every page: the violet cut with a gold edge, the cherry branch, or Neutral's two soft lights. */
@Composable
fun ThemeBackdrop(look: Look) {
    val p = remember { Animatable(1f) }
    val petals = remember { Random(4).let { r -> List(22) { Petal(r) } } }
    LaunchedEffect(themeMoment) {
        if (themeMoment == 0 || reducedMotion) return@LaunchedEffect
        p.snapTo(0f)
        p.animateTo(1f, tween(if (look.haruki) 4200 else 1100, easing = if (look.haruki) LinearEasing else Settle))
    }
    Canvas(Modifier.fillMaxSize()) {
        scale(size.width / 960f, size.height / 540f, Offset.Zero) {
            if (look.haruki) {
                translate(0f, 26f) {
                    drawPath(twigs, Color(0xFF6B4A4F), alpha = .25f * look.branch, style = Stroke(5f, cap = StrokeCap.Round))
                    val a = .45f * look.branch
                    blossom(858f, 144f, 2f, a); blossom(915f, 84f, 2.5f, a); blossom(790f, 74f, 1.6f, a); blossom(732f, 58f, 1.2f, a)
                }
                if (p.value < 1f) petals.forEach { t ->
                    val k = ((p.value - t.start) / .65f).coerceIn(0f, 1f)
                    if (k > 0f && k < 1f) translate(t.x - k * t.drift + sin(k * 9f) * t.sway, t.y + k * 470f) {
                        rotate(k * t.spin, Offset.Zero) { scale(t.size, t.size, Offset.Zero) { drawPath(petal, pink, alpha = (1f - k) * .9f) } }
                    }
                }
            } else if (look.id == "neutral") {
                val k = p.value // the lights slide into place when you choose the theme
                listOf(Offset(60f + 100f * k, 50f) to 400f, Offset(960f - 120f * k, 500f) to 460f).forEach { (o, r) ->
                    drawCircle(Brush.radialGradient(listOf(look.prog.copy(alpha = if (look.light) .20f else .16f), look.prog.copy(alpha = 0f)), o, r), r, o)
                }
            } else {
                drawPath(slab, Brush.verticalGradient(listOf(Color(0xFF33235C), Color(0x40241A3A)), 0f, 540f))
                val k = p.value
                drawLine(Brush.verticalGradient(listOf(Color(0xCCC9A43A), Color(0x1AC9A43A)), 0f, 540f),
                    Offset(610.7f, 0f), Offset(610.7f - 252f * k, 540f * k), 1.4f)
            }
        }
    }
}

private fun DrawScope.blossom(x: Float, y: Float, s: Float, a: Float) = translate(x, y) {
    scale(s, s, Offset.Zero) {
        repeat(5) { rotate(72f * it, Offset.Zero) { drawPath(petal, pink, alpha = a) } }
        drawCircle(Color(0xFFD9577F), 2.2f, Offset.Zero, alpha = a)
    }
}
