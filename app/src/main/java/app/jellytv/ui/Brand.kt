package app.jellytv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.jellytv.AppState
import app.jellytv.BuildConfig
import app.jellytv.LocalApp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter

/** Icons to choose from in Settings, Server. The names are saved, so don't rename them. */
val SYMBOLS: List<Pair<String, ImageVector>> = listOf(
    "Play" to Icons.Default.PlayArrow, "Film" to Icons.Default.Movie, "TV" to Icons.Default.Tv, "Popcorn" to Icons.Default.Fastfood,
    "Home" to Icons.Default.Home, "Star" to Icons.Default.Star, "Heart" to Icons.Default.Favorite, "Bolt" to Icons.Default.Bolt,
    "Fire" to Icons.Default.LocalFireDepartment, "Diamond" to Icons.Default.Diamond, "Castle" to Icons.Default.Castle,
    "Rocket" to Icons.Default.RocketLaunch, "Shield" to Icons.Default.Shield, "Moon" to Icons.Default.DarkMode,
    "Planet" to Icons.Default.Public, "Paw" to Icons.Default.Pets, "Leaf" to Icons.Default.Eco, "Waves" to Icons.Default.Waves,
    "Music" to Icons.Default.MusicNote, "Game" to Icons.Default.SportsEsports,
)

/** One or two letters from a name: "Home Server" gives HS, "media-box" MB, "Atlas" A. */
fun initials(name: String): String {
    val words = name.split(' ', '-', '_', '.').filter { w -> w.any { it.isLetterOrDigit() } }
    return words.take(2).map { w -> w.first { it.isLetterOrDigit() }.uppercaseChar() }.joinToString("").ifEmpty { "J" }
}

/** The picture that came with this build (branding/res/drawable-nodpi/server_icon.png), if there is one. */
@Composable
fun builtInIcon(): Int {
    val ctx = LocalContext.current
    return remember { ctx.resources.getIdentifier("server_icon", "drawable", ctx.packageName) }
}

/** The server's icon: the chosen one, else the one built in, else its initials. */
@Composable
fun ServerIcon(app: AppState, height: Dp = 26.dp, icon: String = app.serverIcon) {
    val built = builtInIcon()
    var failed by remember(icon) { mutableStateOf(false) }
    val tint = if (Hud.look.plainStyle) Hud.acc else null
    val symbol = if (icon.startsWith("symbol:")) SYMBOLS.firstOrNull { it.first == icon.removePrefix("symbol:") } else null
    when {
        symbol != null -> Icon(symbol.second, null, tint = Hud.acc, modifier = Modifier.size(height))
        icon.startsWith("http") && !failed -> AsyncImage(icon, null, Modifier.height(height).widthIn(max = height * 1.6f), contentScale = ContentScale.Fit,
            onState = { if (it is AsyncImagePainter.State.Error) failed = true })
        icon.isEmpty() && built != 0 -> Image(painterResource(built), null, Modifier.height(height).widthIn(max = height * 1.6f), contentScale = ContentScale.Fit,
            colorFilter = if (BuildConfig.TINT_ICON && tint != null) ColorFilter.tint(tint) else null)
        else -> {
            val s = initials(app.serverName)
            Box(Modifier.size(height * 1.15f).clip(if (Hud.look.plainStyle) RoundedCornerShape(35) else CutCornerShape(28)).background(Hud.acc), contentAlignment = Alignment.Center) {
                Text(s, style = Hud.section.copy(color = Hud.onAcc, fontSize = (height.value * if (s.length > 1) .5f else .68f).sp, letterSpacing = 0.sp), maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
fun Logo(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        ServerIcon(app)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.widthIn(max = 120.dp)) {
            val name = app.serverName
            Text(name, style = Hud.h2.copy(fontSize = when { name.length <= 9 -> 20.sp; name.length <= 14 -> 16.sp; else -> 13.sp }, lineHeight = if (name.length <= 9) 20.sp else 15.sp),
                maxLines = if (name.length > 14) 2 else 1, overflow = TextOverflow.Ellipsis)
            app.serverTagline?.let { Text(it, style = Hud.data.copy(fontSize = 10.sp), maxLines = 1) }
        }
    }
}
