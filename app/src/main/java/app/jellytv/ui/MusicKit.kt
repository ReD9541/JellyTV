package app.jellytv.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.jellytv.AppState
import app.jellytv.Screen
import app.jellytv.data.JfItem
import app.jellytv.ui.Panel as AppPanel
import app.jellytv.ui.Pill as AppPill
import com.personal.kiku.Act
import com.personal.kiku.Item
import com.personal.kiku.tv.Kit
import com.personal.kiku.tv.Place as MusicPlace

/** This app's buttons, cards, colours and dialogs, lent to KikuEngine's music screens. */
class MusicKit(private val app: AppState) : Kit {
    override val scope get() = app.scope
    override fun say(text: String) = app.say(text)
    override fun go(p: MusicPlace) = app.go(Screen.Music(p))
    override fun back() { app.back() }
    override fun menu(title: String, detail: String, image: String?, acts: List<Act>) { app.menu = QuickMenu(title, detail, image, acts.map { MenuAction(it.name, it.danger, it.run) }) }
    override fun extra(i: Item) = if (app.profile?.canDelete == true && i.type in DELETABLE) listOf(Act("erase", "Delete from the server", danger = true) { app.confirmDelete = JfItem(i.id, i.name, i.type) }) else emptyList()

    override val ink get() = Hud.ink
    override val sub get() = Hud.sub
    override val accent get() = Hud.acc
    override val high get() = Hud.high
    override val chosen get() = Hud.sel
    override val onChosen get() = Hud.onSel
    override val radius get() = Hud.look.radius
    override val big get() = Hud.h1
    override val head get() = Hud.h2
    override val text get() = Hud.text
    override val label get() = Hud.label
    override val small get() = Hud.data
    @Composable override fun showing() = LocalShowing.current

    @Composable override fun Press(onClick: () -> Unit, modifier: Modifier, shape: Shape, color: Color, focus: FocusRequester?, hold: (() -> Unit)?, content: @Composable BoxScope.(Boolean) -> Unit) =
        Focusable(onClick, modifier, shape, if (color == Color.Transparent) Hud.card.copy(alpha = 0f) else color, 1.01f, focus, edge = false, onLongClick = hold, content = content)
    @Composable override fun Pill(text: String, icon: ImageVector?, main: Boolean, on: Boolean, modifier: Modifier, focus: FocusRequester?, onClick: () -> Unit) =
        AppPill(text, onClick, modifier, active = on, icon = icon, primary = main, focusRequester = focus)
    @Composable override fun Round(icon: ImageVector, says: String, size: Dp, main: Boolean, on: Boolean, tint: Color, focus: FocusRequester?, onClick: () -> Unit) =
        RoundIcon(icon, says, onClick, size, big = main, tint = tint, focusRequester = focus, active = on)
    @Composable override fun Card(title: String, sub: String?, image: String?, width: Dp, hold: () -> Unit, onClick: () -> Unit) =
        PosterCard(title, sub, image, onClick, width, 1f, onLongClick = hold)
    @Composable override fun Heading(text: String, note: String?, modifier: Modifier) = SectionTitle(text, note, modifier)
    @Composable override fun Panel(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = AppPanel(modifier, 14.dp, content)
    @Composable override fun Seek(at: Long, long: Long, modifier: Modifier, by: (Long) -> Unit) = SeekBar(at, long, 10_000, by, modifier = modifier, height = 5)
    @Composable override fun Bars(playing: Boolean) = PlayingBars(playing, color = if (Hud.look.light) Hud.onSel else Hud.prog)
    @Composable override fun Wait() = Loading()
    @Composable override fun Note(text: String) = Message(text)
    @Composable override fun Failed(text: String, retry: () -> Unit) = ErrorBox(text, retry)

    @Composable override fun Choose(title: String, options: List<Pair<String, () -> Unit>>, at: Int, close: () -> Unit) = ListPicker(title, options, at, close)
    @Composable override fun Type(title: String, note: String, start: String, action: String, close: () -> Unit, done: (String) -> Unit) = TextDialog(title, note, start, action, onDone = done, close = close)
    @Composable override fun Sure(title: String, body: String, yes: String, close: () -> Unit, done: () -> Unit) = ConfirmDialog(title, body, yes, done, close)

    @Composable override fun page(first: FocusRequester?) = Modifier.keepFocus(first)
    @Composable override fun top() = Modifier.pageTop()
    override fun cards() = Modifier.rowFocus()
    override fun buttons() = Modifier.rowEnds()
    override fun wide(side: Dp) = Modifier.bleed(side)
    @Composable override fun appear() = Modifier.reveal()
}
