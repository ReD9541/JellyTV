package app.jellytv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.jellytv.R

private val Rajdhani = FontFamily(
    Font(R.font.rajdhani_medium, FontWeight.Medium),
    Font(R.font.rajdhani_semibold, FontWeight.SemiBold),
    Font(R.font.rajdhani_bold, FontWeight.Bold),
)
private val TechMono = FontFamily(Font(R.font.share_tech_mono))
private val Cinzel = FontFamily(Font(R.font.cinzel, FontWeight.SemiBold))

/** Everything a theme decides. Layout, sizes, focus order and wording are the same in all of them. */
data class Look(
    val bg: Color, val card: Color, val high: Color, val ink: Color, val sub: Color,
    val acc: Color, val onAcc: Color, val head: Color,
    val prog: Color, // bars and shapes only: too light for text in Haruki Day
    val good: Color, val warn: Color, val bad: Color, val edge: Color, val track: Color,
    val sel: Color, val onSel: Color, // the chosen tab, song or option
    val radius: Dp,
    val glow: Color, val glowDrop: Dp,
    val haruki: Boolean, val light: Boolean = false,
    val branch: Float = 1f, // how strongly the cherry branch shows
) {
    // Haruki uses the system font throughout, with digits that line up; Contract has a font for each job.
    private val plain = if (haruki) FontFamily.Default else Rajdhani
    private val caption = if (haruki) FontFamily.Default else TechMono
    private val digits = if (haruki) "tnum" else null

    val h1 = TextStyle(fontFamily = plain, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = ink, lineHeight = 34.sp)
    val h2 = TextStyle(fontFamily = plain, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = ink)
    val section = if (haruki) TextStyle(fontFamily = plain, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = head, letterSpacing = (-.2).sp)
        else TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = head, letterSpacing = 1.sp)
    val hero = if (haruki) TextStyle(fontFamily = plain, fontWeight = FontWeight.ExtraBold, fontSize = 27.sp, lineHeight = 34.sp, color = ink, letterSpacing = (-.6).sp)
        else TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 36.sp, color = ink)
    private val fit = if (haruki) -1 else 0 // the system font is wider and taller than Rajdhani
    val text = TextStyle(fontFamily = plain, fontWeight = if (haruki) FontWeight.Normal else FontWeight.Medium, fontSize = (15 + fit).sp, color = sub, lineHeight = 19.sp)
    val label = TextStyle(fontFamily = plain, fontWeight = FontWeight.SemiBold, fontSize = (14 + fit).sp, color = ink)
    val data = TextStyle(fontFamily = caption, fontSize = 12.sp, color = sub, letterSpacing = if (haruki) 0.sp else 0.5.sp, fontFeatureSettings = digits)
    val dataBig = TextStyle(fontFamily = caption, fontSize = 26.sp, color = ink, fontFeatureSettings = digits)

    companion object {
        val Contract = Look(
            bg = Color(0xFF110C1B), card = Color(0xFF1C1529), high = Color(0xFF2E2147), ink = Color(0xFFF3F5FC), sub = Color(0xFFB4BDD6),
            acc = Color(0xFFB69BFF), onAcc = Color(0xFF1A1030), head = Color(0xFFC9A43A), prog = Color(0xFFA8D94A),
            good = Color(0xFFA8D94A), warn = Color(0xFFF2C94C), bad = Color(0xFFFF5A5F), edge = Color(0x387B57C9), track = Color(0xFF3B2F55),
            sel = Color(0xFF3C2C5F), onSel = Color(0xFFC9B5FF), radius = 20.dp, glow = Color(0x80B69BFF), glowDrop = 0.dp, haruki = false)
        val Day = Look(
            bg = Color(0xFFFFF5F7), card = Color(0xFFFFFFFF), high = Color(0xFFFBE0E8), ink = Color(0xFF2E1E24), sub = Color(0xFF6F5660),
            acc = Color(0xFF8C3A5E), onAcc = Color.White, head = Color(0xFF8C3A5E), prog = Color(0xFFD9577F),
            good = Color(0xFF55723F), warn = Color(0xFF8A5A00), bad = Color(0xFFB3261E), edge = Color(0xFFEFCFD9), track = Color(0xFFEFCFD9),
            sel = Color(0xFF8C3A5E), onSel = Color.White, radius = 16.dp, glow = Color(0x66D9577F), glowDrop = 8.dp, haruki = true, light = true)
        val Night = Look(
            bg = Color(0xFF1A1114), card = Color(0xFF271A20), high = Color(0xFF3A2A31), ink = Color(0xFFEEDFE4), sub = Color(0xFFD2BFC6),
            acc = Color(0xFFF2A7C3), onAcc = Color(0xFF4A1028), head = Color(0xFFF2A7C3), prog = Color(0xFFF48FB1),
            good = Color(0xFFA9C99A), warn = Color(0xFFE8C27A), bad = Color(0xFFFF7B8A), edge = Color(0xFF4A3840), track = Color(0xFF4A3840),
            sel = Color(0xFF5C2440), onSel = Color(0xFFFFD9E4), radius = 16.dp, glow = Color(0x66F48FB1), glowDrop = 6.dp, haruki = true, branch = .6f)

        /** Video always plays on black with white controls; only the accent follows the theme. Plum is hard to see there, so Day borrows Night's. */
        private fun overVideo(l: Look) = l.copy(bg = Color.Black, card = Color(0xFF1D181D), high = Color(0x33FFFFFF), ink = Color.White, sub = Color(0xFFDCDCE2),
            edge = Color(0x26FFFFFF), track = Color(0x40FFFFFF))
        val VideoContract = overVideo(Contract)
        val VideoHaruki = overVideo(Night)

        fun pick(theme: String, brightness: String, hour: Int) = when {
            theme != "haruki" -> Contract
            brightness == "day" || (brightness == "auto" && hour in 7..17) -> Day
            else -> Night
        }
    }
}

/** The current look. Everything on screen reads from here, so changing it restyles the app at once. */
object Hud {
    var page by mutableStateOf(Look.Contract)
    var video by mutableStateOf(false)
    val look get() = if (!video) page else if (page.haruki) Look.VideoHaruki else Look.VideoContract

    val bg get() = look.bg
    val card get() = look.card
    val high get() = look.high
    val edge get() = look.edge
    val sel get() = look.sel
    val onSel get() = look.onSel
    val acc get() = look.acc
    val onAcc get() = look.onAcc
    val prog get() = look.prog
    val good get() = look.good
    val warn get() = look.warn
    val bad get() = look.bad
    val ink get() = look.ink
    val sub get() = look.sub
    val track get() = look.track

    val h1 get() = look.h1
    val h2 get() = look.h2
    val hero get() = look.hero
    val section get() = look.section
    val text get() = look.text
    val label get() = look.label
    val data get() = look.data
    val dataBig get() = look.dataBig

    /** Section headings are capitals in Contract and sentence case in Haruki. */
    fun heading(s: String) = if (look.haruki) s else s.uppercase()
}
