package app.jellytv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import app.jellytv.AppState
import app.jellytv.data.SeerrTitle

/** Pick which seasons of a series to ask for. Ones you have, or already asked for, are dimmed. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun SeasonPicker(app: AppState, t: SeerrTitle) {
    val free = t.seasonInfo.filter { it.status <= 1 }
    var picked by remember(t) { mutableStateOf(setOfNotNull(free.firstOrNull()?.number)) }
    val ask = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    LaunchedEffect(t) { delay(60); first.grab() }
    TvDialog({ app.seasonsOf = null }) {
        Panel(Modifier.reveal(fromScale = .94f).width(420.dp).heightIn(max = 480.dp), pad = 20.dp) {
            Text("Request seasons", style = Hud.h2)
            Text(t.title, style = Hud.data, modifier = Modifier.padding(bottom = 10.dp))
            LazyColumn(Modifier.weight(1f, false), rememberLazyListState(t.seasonInfo.indexOfFirst { it.status <= 1 }.coerceAtLeast(0)), verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(6.dp)) {
                if (free.size > 1) item {
                    val all = picked.size == free.size
                    SeasonRow("All missing seasons", "${free.size}", all, true, null) { picked = if (all) emptySet() else free.map { it.number }.toSet() }
                }
                items(t.seasonInfo) { s ->
                    val can = s.status <= 1
                    SeasonRow("Season ${s.number}", when {
                        s.status == 5 -> "Available"; s.status == 4 -> "Partly available"; !can -> "Requested"
                        s.episodes == 1 -> "1 episode"; s.episodes > 0 -> "${s.episodes} episodes"; else -> ""
                    }, s.number in picked, can, if (s == free.firstOrNull()) first else null) {
                        picked = if (s.number in picked) picked - s.number else picked + s.number
                    }
                }
            }
            Row(Modifier.padding(top = 14.dp).focusProperties { enter = { ask } }.focusGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill(if (picked.isEmpty()) "Pick a season" else "Request ${picked.size} season" + if (picked.size > 1) "s" else "", {
                    if (picked.isNotEmpty()) { app.seasonsOf = null; app.sendRequest(t, picked.sorted()) }
                }, primary = picked.isNotEmpty(), focusRequester = ask)
                Pill("Cancel", { app.seasonsOf = null })
            }
        }
    }
}

@Composable
private fun SeasonRow(name: String, note: String, on: Boolean, can: Boolean, fr: FocusRequester?, toggle: () -> Unit) {
    val body: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp)) { if (on) Icon(Icons.Default.Check, null, tint = Hud.onSel, modifier = Modifier.size(18.dp)) }
            Text(name, style = Hud.label.copy(color = if (on) Hud.onSel else Hud.ink), modifier = Modifier.weight(1f))
            Text(note, style = Hud.data.copy(color = if (on) Hud.onSel else Hud.sub))
        }
    }
    if (can) Focusable(toggle, Modifier.fillMaxWidth(), RoundedCornerShape(12.dp), color = if (on) Hud.sel else Hud.card.copy(alpha = 0f), scaleOnFocus = 1.01f, edge = false, focusRequester = fr) { body() }
    else Box(Modifier.alpha(.5f)) { body() }
}
