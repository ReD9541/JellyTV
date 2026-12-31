package app.jellytv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import app.jellytv.AppState
import com.personal.kiku.Api
import com.personal.kiku.Deck
import java.text.SimpleDateFormat
import java.util.*

/** When the remote was last used, for the screensaver. */
object Idle {
    private var last = android.os.SystemClock.elapsedRealtime()
    fun touch() { last = android.os.SystemClock.elapsedRealtime() }
    val ms get() = android.os.SystemClock.elapsedRealtime() - last
}

/** The theme's backdrop, the time and the current song. It moves a little every minute to protect the screen. */
@Composable
fun Screensaver(app: AppState) {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { delay(10_000); now = Date() } }
    val minute = (now.time / 60_000).toInt()
    Box(Modifier.fillMaxSize().background(Hud.bg).reveal()) {
        ThemeBackdrop(Hud.look)
        key(minute) {
            Column(Modifier.align(Alignment.BottomStart).padding(start = (44 + minute * 37 % 260).dp, bottom = (44 + minute * 23 % 150).dp).reveal()) {
                Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(now), style = Hud.dataBig.copy(fontSize = 84.sp, lineHeight = 88.sp))
                Text(SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(now), style = Hud.text.copy(fontSize = 18.sp))
                Deck.current?.let { t ->
                    Row(Modifier.padding(top = 26.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(artBrush())) {
                            Api.image(t.imageId, 200, t.tag)?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(t.name, style = Hud.h2)
                            Text(t.artist, style = Hud.data)
                        }
                    }
                }
            }
        }
    }
}
