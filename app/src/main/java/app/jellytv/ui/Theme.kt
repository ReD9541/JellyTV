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

/** Everything a theme decides: Contract (always night), Haruki or Neutral (day and night). Layout, sizes, focus order and wording are the same in all of them. */
data class Look(
    val bg: Color, val card: Color, val high: Color, val ink: Color, val sub: Color,
    val acc: Color, val onAcc: Color, val head: Color,
    val prog: Color, // bars and shapes only: too light for text in Haruki Day
    val good: Color, val warn: Color, val bad: Color, val edge: Color, val track: Color,
    val sel: Color, val onSel: Color, // the chosen tab, song or option
    val radius: Dp,
    val glow: Color, val glowDrop: Dp,
    val id: String, val light: Boolean = false,
    val branch: Float = 1f, // how strongly the cherry branch shows
) {
    val haruki get() = id == "haruki"
    /** Sentence-case headings and the system font: everything but Contract. */
    val plainStyle get() = id != "contract"

    // Haruki and Neutral use the system font throughout, with digits that line up; Contract has a font for each job.
    private val face = if (plainStyle) FontFamily.Default else Rajdhani
    private val caption = if (plainStyle) FontFamily.Default else TechMono
    private val digits = if (plainStyle) "tnum" else null

    val h1 = TextStyle(fontFamily = face, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = ink, lineHeight = 34.sp)
    val h2 = TextStyle(fontFamily = face, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = ink)
    val section = if (plainStyle) TextStyle(fontFamily = face, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = head, letterSpacing = (-.2).sp)
        else TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = head, letterSpacing = 1.sp)
    val hero = if (plainStyle) TextStyle(fontFamily = face, fontWeight = FontWeight.ExtraBold, fontSize = 27.sp, lineHeight = 34.sp, color = ink, letterSpacing = (-.6).sp)
        else TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 36.sp, color = ink)
    private val fit = if (plainStyle) -1 else 0 // the system font is wider and taller than Rajdhani
    val text = TextStyle(fontFamily = face, fontWeight = if (plainStyle) FontWeight.Normal else FontWeight.Medium, fontSize = (15 + fit).sp, color = sub, lineHeight = 19.sp)
    val label = TextStyle(fontFamily = face, fontWeight = FontWeight.SemiBold, fontSize = (14 + fit).sp, color = ink)
    val data = TextStyle(fontFamily = caption, fontSize = 12.sp, color = sub, letterSpacing = if (plainStyle) 0.sp else 0.5.sp, fontFeatureSettings = digits)
    val dataBig = TextStyle(fontFamily = caption, fontSize = 26.sp, color = ink, fontFeatureSettings = digits)

    companion object {
        val Contract = Look(
            bg = Color(0xFF110C1B), card = Color(0xFF1C1529), high = Color(0xFF2E2147), ink = Color(0xFFF3F5FC), sub = Color(0xFFB4BDD6),
            acc = Color(0xFFB69BFF), onAcc = Color(0xFF1A1030), head = Color(0xFFC9A43A), prog = Color(0xFFA8D94A),
            good = Color(0xFFA8D94A), warn = Color(0xFFF2C94C), bad = Color(0xFFFF5A5F), edge = Color(0x387B57C9), track = Color(0xFF3B2F55),
            sel = Color(0xFF3C2C5F), onSel = Color(0xFFC9B5FF), radius = 20.dp, glow = Color(0x80B69BFF), glowDrop = 0.dp, id = "contract")
        val Day = Look(
            bg = Color(0xFFFFF5F7), card = Color(0xFFFFFFFF), high = Color(0xFFFBE0E8), ink = Color(0xFF2E1E24), sub = Color(0xFF6F5660),
            acc = Color(0xFF8C3A5E), onAcc = Color.White, head = Color(0xFF8C3A5E), prog = Color(0xFFD9577F),
            good = Color(0xFF55723F), warn = Color(0xFF8A5A00), bad = Color(0xFFB3261E), edge = Color(0xFFEFCFD9), track = Color(0xFFEFCFD9),
            sel = Color(0xFF8C3A5E), onSel = Color.White, radius = 16.dp, glow = Color(0x66D9577F), glowDrop = 8.dp, id = "haruki", light = true)
        val Night = Look(
            bg = Color(0xFF1A1114), card = Color(0xFF271A20), high = Color(0xFF3A2A31), ink = Color(0xFFEEDFE4), sub = Color(0xFFD2BFC6),
            acc = Color(0xFFF2A7C3), onAcc = Color(0xFF4A1028), head = Color(0xFFF2A7C3), prog = Color(0xFFF48FB1),
            good = Color(0xFFA9C99A), warn = Color(0xFFE8C27A), bad = Color(0xFFFF7B8A), edge = Color(0xFF4A3840), track = Color(0xFF4A3840),
            sel = Color(0xFF5C2440), onSel = Color(0xFFFFD9E4), radius = 16.dp, glow = Color(0x66F48FB1), glowDrop = 6.dp, id = "haruki", branch = .6f)
        val NeutralDay = Look(
            bg = Color(0xFFF3F4F6), card = Color(0xFFFFFFFF), high = Color(0xFFE6E8EC), ink = Color(0xFF1D2024), sub = Color(0xFF4A4F57),
            acc = Color(0xFF3D5A80), onAcc = Color.White, head = Color(0xFF3D5A80), prog = Color(0xFF5B7BA3),
            good = Color(0xFF275B41), warn = Color(0xFF734A00), bad = Color(0xFFA01F18), edge = Color(0xFFDADDE2), track = Color(0xFFDADDE2),
            sel = Color(0xFF3D5A80), onSel = Color.White, radius = 12.dp, glow = Color(0x595B7BA3), glowDrop = 8.dp, id = "neutral", light = true)
        val NeutralNight = Look(
            bg = Color(0xFF141517), card = Color(0xFF1E2023), high = Color(0xFF2A2D31), ink = Color(0xFFECEEF0), sub = Color(0xFFBCC0C6),
            acc = Color(0xFF9DB7D6), onAcc = Color(0xFF14263D), head = Color(0xFF9DB7D6), prog = Color(0xFF7F9FC6),
            good = Color(0xFF8FC3A3), warn = Color(0xFFE0B86A), bad = Color(0xFFFF8A80), edge = Color(0xFF33363B), track = Color(0xFF3A3E44),
            sel = Color(0xFF34445A), onSel = Color(0xFFDBE7F5), radius = 12.dp, glow = Color(0x597F9FC6), glowDrop = 6.dp, id = "neutral")

        /** Video always plays on black with white controls; only the accent follows the theme. Plum is hard to see there, so Day borrows Night's. */
        private fun overVideo(l: Look) = l.copy(bg = Color.Black, card = Color(0xFF1D181D), high = Color(0x33FFFFFF), ink = Color.White, sub = Color(0xFFDCDCE2),
            edge = Color(0x26FFFFFF), track = Color(0x40FFFFFF))
        val VideoContract = overVideo(Contract)
        val VideoHaruki = overVideo(Night)
        val VideoNeutral = overVideo(NeutralNight)

        fun pick(theme: String, brightness: String, hour: Int): Look {
            val day = brightness == "day" || (brightness == "auto" && hour in 7..17)
            return when (theme) {
                "haruki" -> if (day) Day else Night
                "neutral" -> if (day) NeutralDay else NeutralNight
                else -> Contract
            }
        }
    }
}

/** The current look. Everything on screen reads from here, so changing it restyles the app at once. */
object Hud {
    var page by mutableStateOf(Look.Contract)
    var video by mutableStateOf(false)
    val look get() = if (!video) page else when (page.id) { "haruki" -> Look.VideoHaruki; "neutral" -> Look.VideoNeutral; else -> Look.VideoContract }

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

    /** Section headings are capitals in Contract and sentence case in Haruki and Neutral. */
    fun heading(s: String) = if (look.plainStyle) s else s.uppercase()
}
