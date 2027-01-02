package com.qalam.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.qalam.app.core.Change
import com.qalam.app.core.Journal
import com.qalam.app.core.Library
import com.qalam.app.core.Notebook
import com.qalam.app.core.Op
import com.qalam.app.core.Paper
import java.io.File

/** A second note shown beside the open one: which, how wide, and on which side. Remembered between launches. */
class SplitState(context: Context, private val mainId: String) {
    private val prefs = context.getSharedPreferences("qalam", Context.MODE_PRIVATE)
    var other by mutableStateOf(prefs.getString("split_$mainId", null))
        private set
    var share by mutableStateOf(prefs.getFloat("splitShare", 0.5f))
        private set
    var onRight by mutableStateOf(prefs.getBoolean("splitRight", false))
        private set
    var view by mutableStateOf<InkView?>(null)

    val open get() = other != null

    fun show(id: String?) {
        other = id
        if (id == null) view = null
        prefs.edit().putString("split_$mainId", id).apply()
    }

    fun resize(value: Float) { share = value.coerceIn(0.2f, 0.8f) }
    fun keepSize() = prefs.edit().putFloat("splitShare", share).apply()
    fun swap() { onRight = !onRight; prefs.edit().putBoolean("splitRight", onRight).apply() }

    /** Gives the open note the room the second one leaves. Sides are the screen's own, whatever the language. */
    fun roomForMain(): Modifier = if (!open) Modifier else Modifier.layout { measurable, limits ->
        val width = (limits.maxWidth * (1f - share)).toInt()
        val placed = measurable.measure(limits.copy(minWidth = width, maxWidth = width))
        layout(limits.maxWidth, placed.height) { placed.place(if (onRight) 0 else limits.maxWidth - width, 0) }
    }
}

/**
 * Writing taken out of the second note and put into the open one. Leaving the open note without keeping
 * its changes gives that writing back, so it is never lost from both.
 */
object Moves {
    private val taken = ArrayList<Pair<File, Change>>()

    fun add(journal: File, change: Change) = synchronized(taken) { taken.add(journal to change); Unit }
    fun forget() = synchronized(taken) { taken.clear() }

    /** Runs on the writing thread. */
    fun giveBack() = synchronized(taken) {
        taken.forEach { (file, change) ->
            runCatching {
                val journal = Journal(file)
                val there = journal.load().strokes().mapTo(HashSet()) { it.id }
                val back = change.removed.filter { it.id !in there }
                if (back.isNotEmpty()) journal.append(Op.Commit(Change(emptyList(), back)))
            }
        }
        taken.clear()
    }
}

/** Sends what is chosen in one note to the other. With [move] it leaves the first, but only once it has arrived. */
fun send(from: InkView, to: InkView, move: Boolean, fromSecond: Boolean, drop: Pair<Float, Float>? = null): Boolean {
    val (strokes, pictures) = from.picked() ?: return false
    if (!to.receive(strokes, pictures, drop, from.onScreenScale)) return false
    if (move) {
        val removed = from.removePicked()
        if (fromSecond && removed != null) Moves.add(removed.first, removed.second)
    }
    return true
}

/** The list of notes to open beside this one. */
@Composable
fun SplitPicker(library: Library, mainId: String, close: () -> Unit, choose: (String) -> Unit) {
    val notes = remember { library.list().filter { it.id != mainId && !library.isHtml(it.id) } }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(L("فتح ملاحظة بجانب هذه", "Open a note beside this one")) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text(
                    L("＋ ملاحظة جديدة", "＋ New note"),
                    Modifier.fillMaxWidth().clickable {
                        choose(library.create(L("ملاحظة جديدة", "New note"), "", Paper.LINED).id)
                    }.padding(vertical = 10.dp),
                    color = Pick,
                )
                notes.forEach { n ->
                    Text(n.title, Modifier.fillMaxWidth().clickable { choose(n.id) }.padding(vertical = 10.dp))
                }
            }
        },
        confirmButton = { TextButton(close) { Text(L("إلغاء")) } },
    )
}

/** The second note, its own small bar, and the edge that is dragged to change the two sizes. */
@Composable
fun SplitPane(
    library: Library, state: SplitState, setUp: (InkView) -> Unit, main: () -> InkView?, change: () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val id = state.other ?: return@BoxWithConstraints
    val note = remember(id) { library.list().firstOrNull { it.id == id } }
    if (note == null) {
        LaunchedEffect(id) { state.show(null) }
        return@BoxWithConstraints
    }
    key(id) { Pane(library, state, note, setUp, main, change, constraints.maxWidth.toFloat()) }
}

@Composable
private fun BoxWithConstraintsScope.Pane(
    library: Library, state: SplitState, start: Notebook, setUp: (InkView) -> Unit, main: () -> InkView?,
    change: () -> Unit, full: Float,
) {
    var note by remember { mutableStateOf(start) }
    var index by remember { mutableIntStateOf(0) }
    // the view is built anew only for a page it did not move to by itself
    val nav = remember { object { var shown = start.pages[0].id; var built = 0 } }
    val info = note.pages[index.coerceIn(note.pages.indices)]
    if (nav.shown != info.id) { nav.shown = info.id; nav.built++ }
    var picked by remember { mutableStateOf(false) }
    val view = state.view

    @Composable
    fun Word(text: String, on: Boolean = true, click: () -> Unit) = Text(
        text, Modifier.clickable(enabled = on, onClick = click).padding(horizontal = 9.dp, vertical = 8.dp),
        color = if (on) Color(0xFF232744) else Color(0xFFADB1C2), fontSize = 14.sp, maxLines = 1,
    )

    Row(
        Modifier.align(if (state.onRight) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft)
            .width(maxWidth * state.share).fillMaxHeight().shadow(8.dp).background(Color.White),
    ) {
        @Composable
        fun Edge() = Box(
            Modifier.width(30.dp).fillMaxHeight().background(Color(0xFFE3E5EE)).pointerInput(full, state.onRight) {
                detectHorizontalDragGestures(onDragEnd = { state.keepSize() }) { c, d ->
                    c.consume()
                    // the edge faces the open note: pulling it that way widens this one
                    state.resize(state.share + (if (state.onRight) -d else d) / full)
                }
            },
            Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(5.dp, 34.dp).background(Color(0xFF8D92A8), RoundedCornerShape(3.dp)))
                Box(
                    Modifier.size(28.dp).shadow(3.dp, CircleShape).background(Color.White, CircleShape).clickable { state.swap() },
                    Alignment.Center,
                ) { Text("⇆", color = Color(0xFF111111), fontSize = 16.sp) }
                Box(Modifier.size(5.dp, 34.dp).background(Color(0xFF8D92A8), RoundedCornerShape(3.dp)))
            }
        }

        // a row runs from the right in Arabic, so the first child is the one on the right
        val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
        val edgeFirst = state.onRight != rtl
        if (edgeFirst) Edge()
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xFFF1F2F7))
                    .horizontalScrollRow(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Word("✕") { state.show(null) }
                Text(note.title + " ▾", Modifier.clickable(onClick = change).padding(8.dp).widthIn(max = 140.dp),
                    color = Color(0xFF232744), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Word("‹", index > 0) { index-- }
                Text("${index + 1}/${note.pages.size}", color = Color(0xFF232744), fontSize = 13.sp)
                Word("›", index < note.pages.lastIndex) { index++ }
                Word("＋") {
                    note = library.addPage(note, index, info.paper.takeIf { info.pdfPage < 0 } ?: Paper.WHITE, info.tint)
                    view?.setPages(note.pages)
                    index++
                }
                Word("↶") { view?.undo() }
                Word("↷") { view?.redo() }
                if (picked) {
                    Word(L("انقل إلى الأخرى", "Move across")) { val a = view; val b = main(); if (a != null && b != null) send(a, b, true, true) }
                    Word(L("حذف")) { view?.deleteSelection() }
                }
            }
            key(nav.built) {
                DisposableEffect(Unit) { picked = false; onDispose {} }
                AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
                    factory = { context -> InkView(context, library, note.id, info) { _, _ -> }.also { state.view = it } },
                    update = {
                        setUp(it)
                        it.setPages(note.pages)
                        it.onSwap = { dir ->
                            val to = index + dir
                            if (to in note.pages.indices) { nav.shown = note.pages[to].id; index = to }
                        }
                        it.onJump = { page ->
                            val to = note.pages.indexOfFirst { p -> p.id == page }
                            if (to >= 0) { nav.shown = page; index = to }
                        }
                        it.onSelection = { value -> picked = value }
                        // dragging the chosen writing over to the open note drops it there
                        it.canDragOut = true
                        it.onSelectionDone = { main()?.onSelectionDone?.invoke() }
                        it.onDropOut = { x, y ->
                            val from = state.view
                            val to = main()
                            from != null && to != null && to.contains(x, y) && send(from, to, false, true, x to y)
                        }
                    },
                )
            }
        }
        if (!edgeFirst) Edge()
    }
}

@Composable
private fun Modifier.horizontalScrollRow(): Modifier = this.then(Modifier.horizontalScroll(rememberScrollState()))
