package com.qalam.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PorterDuffXfermode
import android.graphics.PorterDuff
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.qalam.app.core.*
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// one writer thread for the whole process, so appends never overlap
enum class Special { NONE, LASSO, SHAPE, LASER, SPOTLIGHT, TEMP_INK, SNIP, ERASE_AREA, TYPE, STYLE, TO_TEXT }

/** What was copied with the selection tool, kept while the app is open. */
internal object Clip {
    var strokes by androidx.compose.runtime.mutableStateOf<List<Stroke>>(emptyList())
    var pictures: Map<String, java.io.File> = emptyMap()
}

private class Fading(val points: List<Point>, val color: Int, val width: Float, val laser: Boolean, val born: Long, val life: Long)

private val DESK = android.graphics.Color.rgb(226, 228, 236)

internal val io = Executors.newSingleThreadExecutor()

/** The closest the page can be brought: 5000%. */
private const val MAX_ZOOM = 50f

/** Whole-page pictures shown while the page moves, and the sharp picture drawn after it stops. */
private val sheetWork = Executors.newSingleThreadExecutor()
private val sharpWork = Executors.newSingleThreadExecutor()

/** One page drawn whole: [area] is what the bitmap covers, in page units. The rest says what it was drawn from. */
private class Sheet(
    val bitmap: Bitmap, val area: RectF, val strokes: List<Stroke>,
    val backdrop: Int, val revealed: Set<Long>, val look: Int,
) {
    fun shows(s: List<Stroke>, b: Bitmap?, r: Set<Long>, p: Int) =
        strokes === s && backdrop == (b?.generationId ?: -1) && revealed == r && look == p
}

/** Reading and rendering: kept off the writer thread so opening a page never waits behind covers or thumbnails. */
internal val work = Executors.newFixedThreadPool(2)
internal val thumbs = Executors.newFixedThreadPool(2) { r -> Thread(r).apply { priority = Thread.MIN_PRIORITY } }

private class Nb(val page: Page, val backdrop: Bitmap?)

/** A page read in advance, so the notebook opens already showing it. */
internal class Loaded(val key: String, val page: Page, val backdrop: Bitmap?, val current: Boolean)

internal object Preload { val ready = HashMap<String, Pair<Page, Bitmap?>>() }

/** Blocking: reads the page to open and the pages around it. Call off the main thread, then [applyPreload]. */
internal fun preloadNotebook(library: Library, n: Notebook, pageId: Long): List<Loaded> {
    val idx = n.pages.indexOfFirst { it.id == pageId }.coerceAtLeast(0)
    val info = n.pages[idx]
    val out = ArrayList<Loaded>()
    val page = Journal(library.journalFile(n.id, info.id)).load()
    // a light picture first, so the notebook opens at once; the sharp one and the neighbours follow in the background
    val bg = if (info.pdfPage >= 0) runCatching { Pdf.background(library, n.id, info, 1100) }.getOrNull() else null
    out.add(Loaded("${n.id}/${info.id}", page, bg, true))
    return out
}

/** Forgets every page held in memory, after a notebook was put back to how it was. */
internal fun forgetPages() {
    nbCache.clear()
    Preload.ready.clear()
}

internal fun applyPreload(list: List<Loaded>) {
    for (l in list) if (l.current) Preload.ready[l.key] = l.page to l.backdrop else nbCache[l.key] = Nb(l.page, l.backdrop)
}

/** Pages next to the open one, kept so scrolling into them is instant. */
private val nbCache = object : LinkedHashMap<String, Nb>(8, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Nb>) = size > 8
}

@SuppressLint("ViewConstructor")
class InkView(
    context: Context,
    private val library: Library,
    private val notebook: String,
    private var info: PageInfo,
    private val onHistory: (Boolean, Boolean) -> Unit,
) : View(context) {

    private val pageH get() = PAGE_W * info.aspect
    private val infinite get() = info.aspect <= 0f
    private val deskColor get() = if (infinite) paperColorOf(info) else DESK

    /** The part of the page on screen, in page units. */
    private fun viewRect() = RectF(-offX / scale, -offY / scale, (width - offX) / scale, (height - offY) / scale)

    /** The whole sheet, or on an infinite page whatever is on screen now. */
    private fun extent() = if (infinite) viewRect() else RectF(0f, 0f, PAGE_W, pageH)

    private fun curtainRect(e: RectF) = RectF(e.left, e.bottom - e.height() * curtain, e.right, e.bottom)

    private var panning = false
    private val panEnd = Runnable { panning = false; movedRefresh(); maybeSwitch(); reportView() }

    /** Moves the page under the view while the pen stays as it is (used by the edge strips). */
    fun panBy(dx: Float, dy: Float) {
        offX += dx
        offY += dy
        clampOffset()
        // a page reached by dragging takes over as soon as the hand is past its middle, so the scroll never waits
        if (!infinite && !busy) maybeSwitch()
        panning = true
        removeCallbacks(panEnd)
        postDelayed(panEnd, 160)
        invalidate()
    }
    private val renderer = Renderer().apply { images = Pdf.images(library, notebook) }
    private var backdrop: Bitmap? = null

    var tool = Tool.INK
    var color = Color.BLACK
    var penWidth = 4f
    /** Solid, dashed or dotted; the highlighter is always solid. */
    var lineStyle = 0
    private val liveStyle get() = if (liveTool == Tool.HIGHLIGHTER) 0 else lineStyle
    /** A touch that changed the zoom stops the moment the fingers are lifted; plain scrolling always glides. On: it glides after zooming too. */
    var glide = false

    /** Two fingers are told apart: travelling together scrolls without zooming. */
    var sense = true
    private val twoFingers = TwoFingers()

    /** The finger gestures that are switched on, and what to do for the ones the screen around the page handles. */
    var gestures: Map<Gesture, Int> = Gesture.defaults
    var onGesture: (Gesture, Boolean) -> Unit = { _, _ -> }
    private var swipeX = 0f
    private var swipeY = 0f
    private var held = false
    private val holdTask = Runnable {
        if (gesture && fingers == gestures[Gesture.ERASER] && maxFingers == fingers && !pinched && travelled < 14f * resources.displayMetrics.density) {
            held = true
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            onGesture(Gesture.ERASER, true)
        }
    }
    var erasing = false
    var partialErase = false
    var eraseFilter = EraseFilter.ALL
    var eraseArea = false
    var eraserSize = 14f // radius in dp
    var onErased: () -> Unit = {}
    var onEraseMiss: () -> Unit = {}

    fun zoomTo(target: Float) {
        val z = target.coerceIn(minZoom, MAX_ZOOM)
        val k = z / zoom
        offX = width / 2f - (width / 2f - offX) * k
        offY = height / 2f - (height / 2f - offY) * k
        if (z != zoom) onZoom(z)
        zoom = z
        clampOffset()
        refresh()
    }
    var onSnip: (Bitmap) -> Unit = {}
    /** A tap while typing: the spot on the page where the words should go. */
    var onTypeAt: (Float, Float) -> Unit = { _, _ -> }
    var onZoom: (Float) -> Unit = {}
    var straightHighlighter = false
    /** Lays a slightly slanted highlight flat along the line of writing. */
    var levelHighlighter = false
    /** 0 = off, 1 = snap a drawing when the pen rests at its end, 2 = snap every large drawing. */
    var shapeFix = 0
    var lassoBox = false
    var pickTouched = true
    var pickKind = PickKind.ALL
    private var holdAnchor: Point? = null
    private var holdAt = 0L
    private var holdStart = 0L
    /** When the pen really started to move, for measuring how fast a scribble is. */
    private var moveStart = 0L
    private var pendingBg = false

    /** Work finished in the background: rebuild at once, or after the pen lifts if one is writing. */
    private fun bgRefresh() {
        stamp++
        if (busy) pendingBg = true
        else {
            // only something sharper or a neighbour arrived, so it can be drawn behind the scenes
            if (!cacheDirty) moved = true
            cacheDirty = true
        }
        invalidate()
    }

    // flicking: the page keeps going at the speed of the hand and slows down smoothly
    private var tracker: VelocityTracker? = null
    private var flinging = false
    private var placeholder: Page? = null
    private var vx = 0f
    private var vy = 0f
    private var flingAt = 0L
    private val flinger = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            val dt = (now - flingAt).coerceIn(1L, 40L) / 1000f
            flingAt = now
            val ox = offX
            val oy = offY
            panBy(vx * dt, vy * dt)
            maybeSwitch()
            if (!infinite) {
                if (kotlin.math.abs(offX - ox) < 0.01f) vx = 0f
                if (kotlin.math.abs(offY - oy) < 0.01f) vy = 0f
            }
            val k = kotlin.math.exp(-dt / (if (infinite) 0.55f else 1.0f))
            vx *= k
            vy *= k
            if (hypot(vx, vy) > (if (infinite) 40f else 120f)) postOnAnimation(this) else { vx = 0f; vy = 0f; settle() }
        }
    }

    fun stopFling() { removeCallbacks(flinger); vx = 0f; vy = 0f; if (flinging) settle() }

    /** The flick is over: the page it landed on gets its writing and picture, and the pages around it load. */
    private fun settle() {
        flinging = false
        val ph = placeholder
        val target = info
        if (ph != null && page === ph) {
            val j = journal
            work.execute {
                val r = runCatching { j.load() }.getOrNull()
                post { if (r != null && info === target && page === ph) { page = r; placeholder = null; cacheDirty = true; invalidate() } }
            }
        }
        if (target.pdfPage >= 0 && (backdrop?.width ?: 0) < 1400) work.execute {
            val image = runCatching { Pdf.background(library, notebook, target) }.getOrNull()
            if (image != null) post { if (info === target) { backdrop = image; bgRefresh() } }
        }
        loadAhead()
    }

    fun fling(x: Float, y: Float) {
        stopFling()
        if (hypot(x, y) < 150f || lock == 2) return
        flinging = true
        vx = x
        vy = y
        flingAt = SystemClock.uptimeMillis()
        postOnAnimation(flinger)
    }
    private var carryZoom = 0f
    private var carryX = 0f
    private var carryY = 0f
    private var carryDir = 0
    fun carry(z: Float, x: Float, y: Float, dir: Int) { carryZoom = z; carryX = x; carryY = y; carryDir = dir }

    // neighbouring pages shown above and below the open one, like one long sheet
    private var prevInfo: PageInfo? = null
    private var nextInfo: PageInfo? = null
    private val gap = 14f
    private val nbRenderer = Renderer().apply { images = Pdf.images(library, notebook) }
    private fun nbKey(i: PageInfo) = "$notebook/${i.id}"

    private var pages: List<PageInfo> = emptyList()
    private val loading = HashSet<String>()
    var onSwap: (Int) -> Unit = {}

    /** Where the reader is, so the notebook opens there next time: page, zoom and the centre in page units. */
    var onView: (Long, Float, Float, Float) -> Unit = { _, _, _, _ -> }
    private var pendingView: FloatArray? = null
    fun restoreView(z: Float, cx: Float, cy: Float) { pendingView = floatArrayOf(z, cx, cy) }
    private fun reportView() {
        if (width <= 0 || pendingView != null) return
        onView(info.id, zoom, (width / 2f - offX) / scale, (height / 2f - offY) / scale)
    }

    fun setPages(list: List<PageInfo>) {
        pages = list
        // the open page's own look (paper, colour, background) may have been changed
        val fresh = list.firstOrNull { it.id == info.id }
        if (fresh != null && fresh != info) {
            val resized = fresh.aspect != info.aspect
            info = fresh
            relink()
            if (resized) resetZoom() else refresh()
        } else relink()
    }

    private fun relink() {
        if (infinite) { prevInfo = null; nextInfo = null; return }
        val i = pages.indexOfFirst { it.id == info.id }
        val p = if (i > 0) pages[i - 1].takeIf { it.aspect > 0f } else null
        val n = if (i >= 0) pages.getOrNull(i + 1)?.takeIf { it.aspect > 0f } else null
        if (p == prevInfo && n == nextInfo) return
        prevInfo = p
        nextInfo = n
        loadAhead()
        clampOffset(); movedRefresh()
    }

    private fun loadAhead() {
        if (infinite || scrubbing) return
        val i = pages.indexOfFirst { it.id == info.id }
        val p = prevInfo
        val n = nextInfo
        val ahead = listOfNotNull(
            p, n,
            if (i >= 2) pages[i - 2].takeIf { it.aspect > 0f } else null,
            pages.getOrNull(i + 2)?.takeIf { it.aspect > 0f && i >= 0 },
            if (i >= 3) pages[i - 3].takeIf { it.aspect > 0f } else null,
            pages.getOrNull(i + 3)?.takeIf { it.aspect > 0f && i >= 0 },
        )
        for (pi in if (weak) listOfNotNull(p, n) else ahead) {
            val key = nbKey(pi)
            if (nbCache[key] != null || !loading.add(key)) continue
            work.execute {
                val nb = runCatching {
                    Nb(
                        Journal(library.journalFile(notebook, pi.id)).load(),
                        if (pi.pdfPage >= 0) Pdf.background(library, notebook, pi, if (weak) 1100 else 1400) else null,
                    )
                }.getOrNull()
                post {
                    loading.remove(key)
                    if (nb != null && pi.id != info.id) { nbCache[key] = nb; bgRefresh() }
                }
            }
        }
    }

    private fun drawNeighbors(canvas: Canvas, withStrokes: Boolean = true) {
        if (infinite) return
        val s = scale
        prevInfo?.let { i ->
            val top = -(PAGE_W * i.aspect + gap)
            if (offY - gap * s > 0f) drawNb(canvas, i, top, withStrokes)
        }
        nextInfo?.let { i ->
            val top = pageH + gap
            if (offY + top * s < height) drawNb(canvas, i, top, withStrokes)
        }
    }

    private fun drawNb(canvas: Canvas, i: PageInfo, top: Float, withStrokes: Boolean = true) {
        val nb = nbCache[nbKey(i)]
        canvas.save()
        canvas.translate(0f, top)
        nbRenderer.view = null
        nbRenderer.page(canvas, i, nb?.backdrop, if (withStrokes) nb?.page?.strokes() ?: emptyList() else emptyList())
        canvas.restore()
    }

    /** After a scroll ends past the middle of the gap, the neighbour becomes the open page. */
    private fun maybeSwitch() {
        if (infinite || busy) return
        val s = scale
        nextInfo?.let {
            val y = offY + (pageH + gap) * s
            if (y < height * 0.5f) { handOver(1, y); return }
        }
        prevInfo?.let {
            if (offY > height * 0.5f) { handOver(-1, offY - (PAGE_W * it.aspect + gap) * s); return }
        }
    }

    /** Makes the neighbouring page the open one without rebuilding the view. */
    private fun handOver(dir: Int, newOffY: Float): Boolean {
        val target = (if (dir > 0) nextInfo else prevInfo) ?: return false
        val old = info
        if (!open(target, newOffY)) return false
        cacheMatrix.preTranslate(0f, if (dir > 0) PAGE_W * old.aspect + gap else -(PAGE_W * target.aspect + gap))
        relink()
        clampOffset()
        movedRefresh()
        page?.let { onHistory(it.canUndo, it.canRedo) }
        onSwap(dir)
        reportView()
        if (!flinging && !scrubbing && target.pdfPage >= 0 && (backdrop?.width ?: 0) < 1400) work.execute {
            val image = runCatching { Pdf.background(library, notebook, target) }.getOrNull()
            if (image != null) post { if (info === target) { backdrop = image; bgRefresh() } }
        }
        return true
    }

    /** Puts [target] in place of the open page. */
    private fun open(target: PageInfo, newOffY: Float): Boolean {
        val nb = nbCache.remove(nbKey(target)) ?: Nb(runCatching { Journal(library.journalFile(notebook, target.id)).load() }.getOrElse { return false }, null)
        val old = info
        val oldBackdrop = backdrop
        page?.let { nbCache[nbKey(old)] = Nb(it, oldBackdrop) }
        if (oldBackdrop != null && oldBackdrop.width > 1500) work.execute {
            val small = runCatching { Bitmap.createScaledBitmap(oldBackdrop, 1400, (1400f * oldBackdrop.height / oldBackdrop.width).toInt().coerceAtLeast(1), true) }.getOrNull()
            if (small != null) post { nbCache[nbKey(old)]?.let { if (it.backdrop === oldBackdrop) nbCache[nbKey(old)] = Nb(it.page, small) } }
        }
        info = target
        journal = Journal(library.journalFile(notebook, target.id))
        page = nb.page
        backdrop = nb.backdrop
        revealed.clear()
        selected = emptyList()
        spot = null
        onSelection(false)
        detail = null
        wanted = null
        offY = newOffY
        return true
    }

    // ---- the handle at the side: the whole document from top to bottom ----

    /** Told whenever the page has moved up or down. */
    var onScroll: () -> Unit = {}
    private var shownY = Float.NaN
    /** Told when the handle has taken the reader to another page. */
    var onJump: (Long) -> Unit = {}
    private var scrubbing = false
    private var scrubRange: Pair<Float, Float>? = null

    /** The sheets joined to the open one, above and below. */
    private fun joined(): List<PageInfo> {
        val at = pages.indexOfFirst { it.id == info.id }
        if (at < 0) return listOf(info)
        var a = at
        var b = at
        while (a > 0 && pages[a - 1].aspect > 0f) a--
        while (b < pages.lastIndex && pages[b + 1].aspect > 0f) b++
        return pages.subList(a, b + 1)
    }

    /** The top of the view and the first and last places it can be, in page units from the start of the document. */
    private fun scrollState(): Triple<Float, Float, Float>? {
        if (width <= 0 || lock == 2) return null
        val viewH = height / scale
        val top = -offY / scale
        if (infinite) {
            val here = scrubRange ?: run {
                val box = page?.strokes()?.let { Selection.bounds(it) } ?: return null
                minOf(box.top - 60f, top) to maxOf(box.bottom + 60f - viewH * 0.5f, top)
            }
            return Triple(top, here.first, here.second)
        }
        var before = 0f
        var total = 0f
        for (p in joined()) {
            if (p.id == info.id) before = total
            total += PAGE_W * p.aspect + gap
        }
        total -= gap
        return Triple(before + top, 0f, total - viewH)
    }

    /** Where the view is in the document, from 0 to 1; null when there is nowhere to go. */
    fun scrollPosition(): Float? {
        val (at, lo, hi) = scrollState() ?: return null
        if (hi - lo < 20f) return null
        return ((at - lo) / (hi - lo)).coerceIn(0f, 1f)
    }

    /** The number (from 1) of the page in the middle of the view. */
    fun pageInView(): Int {
        var id = info.id
        val state = scrollState()
        if (state != null && !infinite) {
            val (top, _, last) = state
            val list = joined()
            val y = top + height / scale / 2
            var i = 0
            var start = 0f
            while (i < list.lastIndex && y >= start + PAGE_W * list[i].aspect + gap) { start += PAGE_W * list[i].aspect + gap; i++ }
            // at the very end the last page is meant, however short it is
            if (top >= last - 1f) i = list.lastIndex
            id = list[i].id
        }
        return pages.indexOfFirst { it.id == id }.coerceAtLeast(0) + 1
    }

    fun scrubStart() {
        stopFling()
        if (infinite) scrollState()?.let { scrubRange = it.second to it.third }
        scrubbing = true
    }

    /** Goes to the place [f] (0..1) of the document: the handle's travel matches the length of the document. */
    fun scrubTo(f: Float) {
        if (busy) return
        val (_, lo, hi) = scrollState() ?: return
        var y = lo + (hi - lo) * f.coerceIn(0f, 1f)
        if (!infinite) {
            val list = joined()
            var i = 0
            var start = 0f
            while (i < list.lastIndex && y >= start + PAGE_W * list[i].aspect + gap) { start += PAGE_W * list[i].aspect + gap; i++ }
            y -= start
            val target = list[i]
            if (target.id != info.id && open(target, -y * scale)) {
                cacheValid = false
                relink()
                page?.let { onHistory(it.canUndo, it.canRedo) }
                onJump(target.id)
            }
        }
        offY = -y * scale
        clampOffset()
        panning = true
        removeCallbacks(panEnd)
        postDelayed(panEnd, 250)
        invalidate()
    }

    fun scrubEnd() {
        scrubbing = false
        scrubRange = null
        settle()
        movedRefresh()
        reportView()
    }

    /** Page buttons: flip to the next or previous page instantly when it is already loaded. */
    fun openAdjacent(dir: Int): Boolean {
        if (infinite || busy || !handOver(dir, 0f)) return false
        resetZoom()
        return true
    }

    private fun enterNeighbor(e: MotionEvent, index: Int) {
        if (infinite) return
        val y = (e.getY(index) - offY) / scale
        if (y > pageH + gap && nextInfo != null) handOver(1, offY + (pageH + gap) * scale)
        else if (y < -gap) prevInfo?.let { handOver(-1, offY - (PAGE_W * it.aspect + gap) * scale) }
    }
    private val nibbed get() = liveTool == Tool.TEACHER && liveStyle == LINE_SOLID

    private fun drawLive(canvas: Canvas) {
        if (nibbed) renderer.stroke(canvas, liveTool, color, penWidth, NibPrefs.shape(shown(), penWidth, done = false), LINE_SHAPED)
        else renderer.stroke(canvas, liveTool, color, penWidth, shown(), liveStyle)
    }

    /** Writing waiting to be turned into the chosen font once the pen rests. */
    private val untidied = LinkedHashSet<Long>()
    private var untidiedPage: Page? = null
    private val tidyTask = Runnable { tidyWriting() }

    private fun tidyWriting() {
        val current = page ?: return
        if (current !== untidiedPage) { untidied.clear(); return }
        if (busy) { postDelayed(tidyTask, 400); return }
        val chosen = current.strokes().filter { it.id in untidied }
        untidied.clear()
        if (chosen.isEmpty()) return
        val mark = NibPrefs.font
        val english = NibPrefs.english
        // each line of writing is read by itself, so it stays where it was written
        Handwriting.lines(chosen).forEach { line ->
            Handwriting.read(line, { toast(L("جارٍ تنزيل ملف اللغة…")) }, if (english) "en-US" else "ar") { words ->
                replaceWithType(current, line, words?.replace('\n', ' '), mark, english)
            }
        }
    }

    private fun replaceWithType(current: Page, written: List<Stroke>, words: String?, mark: String, english: Boolean) {
        val still = current.strokes().mapTo(HashSet()) { it.id }
        if (page !== current || written.any { it.id !in still }) return
        if (words.isNullOrBlank()) { toast(L("تعذرت قراءة الكتابة (يلزم الإنترنت في المرة الأولى)")); return }
        // the answer can arrive while the next word is being written
        if (busy) { postDelayed({ replaceWithType(current, written, words, mark, english) }, 300); return }
        val box = Selection.bounds(written) ?: return
        var size = ((box.bottom - box.top) * 0.8f).coerceIn(14f, 160f)
        val marked = mark + words
        // no wider than a little more than the writing it replaces
        val wide = TextFonts.measure(marked, size)
        val room = maxOf(box.right - box.left, 30f) * 1.15f
        if (wide > room) size = maxOf(14f, size * room / wide)
        val w = TextFonts.measure(marked, size) + 10f
        val h = size * 1.4f
        val left = if (english) box.left else box.right - w
        val id = current.newId()
        val typed = Stroke(id, id, Tool.TEXT, written.first().color or (0xFF shl 24), size,
            listOf(Point(left, box.centerY - h / 2), Point(left + w, box.centerY + h / 2)), marked)
        val change = Change(written, listOf(typed))
        current.commit(change)
        save(Op.Commit(change))
        refresh()
    }

    private fun shown(): List<Point> =
        if (straightHighlighter && liveTool == Tool.HIGHLIGHTER && livePoints.size > 1) listOf(livePoints.first(), livePoints.last()) else livePoints
    var fingerDraws = false
    var scribbleErases = true
    var handErases = true
    /** The two ends of a passive pen, told apart by how wide they touch. */
    var tipsOn = false
    var tipThin = 0f
    var tipThick = 0f
    var tipMeasure = 0
    /** The end taken to be writing now, and how wide it has shown itself so far. */
    private var tipNow = -1
    private var tipPeak = 0f
    private var tipLooks = 0
    /** Sets this view up for the end that touched, before its stroke begins. */
    var onTip: (Int) -> Unit = {}
    /** Contact size (dp) above which a touch counts as the back of the hand. */
    var handSize = 36f
    var scribbleLevel = 1
    var laserColor = android.graphics.Color.RED
    var laserSize = 7f // dp on screen
    var laserTrail = true
    var laserSeconds = 1.2f
    private var hover: Point? = null // laser dot while the pen is above the screen
    /** 0: free, 1: zoom locked (fingers only move), 2: page fixed. */
    var lock = 0

    private var handRadius = 0f // greater than zero while the hand is wiping
    private var handMoved = false
    private var handX = 0f
    private var handY = 0f
    private var penLiftedAt = -10_000L

    private fun isHand(e: MotionEvent, i: Int) =
        handErases && e.getToolType(i) == MotionEvent.TOOL_TYPE_FINGER &&
            // a palm resting between two words must not wipe them
            e.eventTime - penLiftedAt > 500 &&
            e.getTouchMajor(i) / resources.displayMetrics.density >= handSize

    private fun startHand(e: MotionEvent, i: Int) {
        val current = page ?: return
        if (cacheDirty) renderCache()
        gesture = false
        penId = e.getPointerId(i)
        penIsFinger = true
        gestureSpecial = Special.NONE
        livePoints.clear()
        lastRaw = null
        handX = e.getX(i)
        handY = e.getY(i)
        handMoved = false
        handRadius = (e.getTouchMajor(i) / 2).coerceAtLeast(24f * resources.displayMetrics.density)
        eraseSession = EraseSession(current, partial = true, highlighterOnly = false)
        invalidate()
    }
    var special = Special.NONE
        set(value) { if (field != value) { field = value; hover = null; clearSelection() } }
    var shape = Shape.AUTO
    /** What the "A" button gives to the writing it touches. */
    var styleColor = android.graphics.Color.RED
    var styleWidth = 3f

    /** The circled pen writing becomes typed words in the same place and colour; one undo brings the writing back. */
    private fun toTyped(around: List<Point>) {
        val current = page ?: return
        write(Selection.lasso(current.strokes(), around))
    }

    private fun write(picked: List<Stroke>) {
        val current = page ?: return
        val chosen = picked.filter { !it.isBox && it.tool != Tool.HIGHLIGHTER }
        if (chosen.isEmpty()) { toast(L("أحط الكتابة المراد تحويلها")); return }
        Handwriting.read(chosen, { toast(L("جارٍ تنزيل ملف اللغة…")) }) { words ->
            // the page may have been turned or the writing changed while it was being read
            val still = current.strokes().mapTo(HashSet()) { it.id }
            if (page !== current || chosen.any { it.id !in still }) return@read
            if (words == null) { toast(L("تعذرت قراءة الكتابة (يلزم الإنترنت في المرة الأولى)")); return@read }
            val box = Selection.bounds(chosen) ?: return@read
            val rows = words.count { it == '\n' } + 1
            val size = ((box.bottom - box.top) / rows / 1.4f).coerceIn(16f, 60f)
            // in the font chosen for tidying handwriting
            val marked = NibPrefs.font + words
            val w = TextFonts.measure(marked, size) + 20f
            val h = rows * size * 1.4f
            val id = current.newId()
            val typed = Stroke(id, id, Tool.TEXT, chosen.first().color, size,
                listOf(Point(box.right - w, box.centerY - h / 2), Point(box.right, box.centerY + h / 2)), marked)
            val change = Change(chosen, listOf(typed))
            current.commit(change)
            save(Op.Commit(change))
            refresh()
        }
    }

    /** A table of coloured cells, placed as a picture in the middle of what is seen, ready to be written on. */
    fun insertTable(columns: Int, rows: Int, style: Int) {
        val current = page ?: return
        if (busy) return
        val wide = width / scale
        val tall = height / scale
        val cellW = minOf(wide * 0.22f, wide * 0.92f / columns)
        val cellH = minOf(cellW * 0.85f, tall * 0.86f / rows)
        val w = cellW * columns
        val h = cellH * rows
        val name = "table-${System.currentTimeMillis()}.png"
        val saved = runCatching {
            val picture = TableArt.draw(columns, rows, w, h, style)
            java.io.File(library.dir(notebook), name).outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.isSuccess
        if (!saved) { toast(L("تعذر إضافة الجدول")); return }
        val left = centerX() - w / 2
        val top = centerY() - h / 2
        val id = current.newId()
        insert(Change(emptyList(), listOf(Stroke(id, id, Tool.IMAGE, 0, 1f, listOf(Point(left, top), Point(left + w, top + h)), name))))
    }

    private fun restyle(path: List<Point>) {
        val current = page ?: return
        val radius = 10f * resources.displayMetrics.density / scale
        val change = Selection.restyle(current, Selection.touched(current.strokes(), path, radius), styleColor, styleWidth)
        if (change.isEmpty) return
        current.commit(change)
        save(Op.Commit(change))
        refresh()
    }
    /** Part of the page covered from the bottom: 0 = none, 1 = all. */
    var curtain = 0f
        set(value) { if (field != value) { field = value; invalidate() } }
    var onSelection: (Boolean) -> Unit = {}
    /** True while an area is marked with the selection tool, even where it holds no writing (a part of a PDF, say). */
    var onRegion: (Boolean) -> Unit = {}
    private var region: List<Point>? = null

    private var selected: List<Stroke> = emptyList()
    private val gesturePoints = ArrayList<Point>() // lasso, shape, laser or temporary ink
    private var gestureSpecial = Special.NONE
    private var moving = false
    /** The chosen things are left out of the page picture while the hand carries them. */
    private var lifted: Set<Long> = emptySet()
    /** What the hand is doing to the selection right now: stretched and turned about (pivotX, pivotY), then shifted. */
    private var pivotX = 0f
    private var pivotY = 0f
    private var stretchX = 1f
    private var stretchY = 1f
    private var turn = 0f
    /** The handle held: 0..3 corners, 4..7 sides, 8 turning, -1 none. */
    private var grip = -1
    private var gripX = 0f
    private var gripY = 0f
    /** Two fingers on the selection resize and turn it instead of the page: their ids, and where they started. */
    private var pinchIds: IntArray? = null
    private var pinchStart = FloatArray(4)
    private var moveX = 0f
    private var moveY = 0f
    private var spot: Point? = null
    private val fading = ArrayList<Fading>()
    private val overlay = Paint(Paint.ANTI_ALIAS_FLAG)
    private val revealed = HashSet<Long>()
    private var replay: List<Stroke>? = null
    private var replayCount = 0
    private val replayStep = object : Runnable {
        override fun run() {
            val all = replay ?: return
            replayCount += 3
            if (replayCount > all.sumOf { if (it.isBox) 3 else it.points.size } + 60) { stopReplay(); return }
            invalidate()
            postDelayed(this, 16)
        }
    }

    /** Shows the page being written again, in the order it was written. */
    fun startReplay() {
        if (busy) return
        clearSelection()
        replay = page?.strokes()?.sortedBy { it.id }
        replayCount = 0
        removeCallbacks(replayStep)
        post(replayStep)
    }

    fun stopReplay() {
        replay = null
        removeCallbacks(replayStep)
        invalidate()
    }

    /** The middle of what is visible, in page coordinates. */
    private fun centerX() = (width / 2f - offX) / scale
    private fun centerY() = (height / 2f - offY) / scale

    private fun insert(change: Change) {
        val current = page ?: return
        if (busy || change.isEmpty) return
        current.commit(change)
        save(Op.Commit(change))
        refresh()
    }

    fun insertText(text: String, textColor: Int, size: Float, dy: Float = 0f, at: Pair<Float, Float>? = null) {
        val current = page ?: return
        if (text.isBlank()) return
        val lines = TextFonts.read(text.trim()).second.split('\n')
        val w = TextFonts.measure(text.trim(), size) + 20f
        val h = lines.size * size * 1.4f
        // a tapped spot is where the line begins, at its right end as Arabic is written
        val x = at?.let { it.first - w / 2 } ?: centerX()
        val y = at?.second ?: (centerY() + dy)
        val id = current.newId()
        insert(Change(emptyList(), listOf(Stroke(
            id, id, Tool.TEXT, textColor, size,
            listOf(Point(x - w / 2, y - h / 2), Point(x + w / 2, y + h / 2)), text.trim(),
        ))))
    }

    /**
     * Puts a photo in the middle of what is seen and leaves it marked, ready to be moved and resized.
     * False while the page is not ready yet, so the caller can try again.
     */
    fun insertPicture(picture: Bitmap): Boolean {
        val current = page ?: return false
        if (busy || width <= 0 || (placeholder != null && current === placeholder)) return false
        val name = "img-${System.currentTimeMillis()}.png"
        val saved = runCatching {
            java.io.File(library.dir(notebook), name).outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.isSuccess
        if (!saved) { toast(L("تعذر إضافة الصورة", "Could not add the picture")); return true }
        val ratio = picture.height.toFloat() / picture.width
        var w = width / scale * 0.6f
        if (w * ratio > height / scale * 0.6f) w = height / scale * 0.6f / ratio
        val left = if (infinite) centerX() - w / 2 else (centerX() - w / 2).coerceIn(0f, (PAGE_W - w).coerceAtLeast(0f))
        val top = centerY() - w * ratio / 2
        val id = current.newId()
        val image = Stroke(id, id, Tool.IMAGE, 0, 1f, listOf(Point(left, top), Point(left + w, top + w * ratio)), name)
        special = Special.LASSO
        insert(Change(emptyList(), listOf(image)))
        selected = listOf(image)
        onSelection(true)
        invalidate()
        return true
    }

    fun insertLegend() = Arabic.functions.forEachIndexed { i, g ->
        insertText("● " + g.name, g.color, 28f, (i - Arabic.functions.size / 2) * 42f)
    }

    fun insertTemplate(template: Template) {
        page?.let { insert(Templates.build(it, template, (centerY() - 200f).coerceAtLeast(20f))) }
    }

    fun saveSnippet(snippets: Snippets, name: String) {
        val strokes = selected.filter { it.tool != Tool.IMAGE } // pictures belong to their notebook
        if (strokes.isEmpty() || name.isBlank()) return
        io.execute { runCatching { snippets.save(name.trim(), strokes) }.onFailure { post { toast(L("تعذر الحفظ")) } } }
    }

    fun insertSnippet(snippets: Snippets, name: String) {
        val current = page ?: return
        runCatching { snippets.insert(name, current, centerX(), centerY()) }
            .onSuccess(::insert).onFailure { toast(L("تعذر الإدراج")) }
    }

    /** A tap on a cover shows or hides what is under it. */
    private fun toggleCover(x: Float, y: Float, hideAgain: Boolean): Boolean {
        val cover = page?.strokes()?.lastOrNull { it.tool == Tool.COVER && it.boxContains(x, y) } ?: return false
        if (cover.id !in revealed) revealed.add(cover.id)
        else if (hideAgain) revealed.remove(cover.id)
        else return false
        refresh()
        return true
    }

    /** A screen length in page units. */
    private fun px(dp: Float) = dp * resources.displayMetrics.density / scale

    /** The frame round the selection stands a little outside it, so the handles do not sit on the writing. */
    private fun frame(b: Box) = RectF(b.left - px(8f), b.top - px(8f), b.right + px(8f), b.bottom + px(8f))

    /** Corners (top left, top right, bottom right, bottom left), then sides (left, top, right, bottom), then the turning knob. */
    private fun handles(b: Box): List<Pair<Float, Float>> {
        val f = frame(b)
        val above = f.top - px(34f)
        // no room above the frame on the screen: the knob goes below
        val knob = if (above * scale + offY > px(16f) * scale) above else f.bottom + px(34f)
        return listOf(
            f.left to f.top, f.right to f.top, f.right to f.bottom, f.left to f.bottom,
            f.left to f.centerY(), f.centerX() to f.top, f.right to f.centerY(), f.centerX() to f.bottom,
            f.centerX() to knob,
        )
    }

    /** The side handles are only there on a frame long enough to hold them apart from the corners. */
    private fun shows(i: Int, b: Box) = when (i) {
        4, 6 -> (b.bottom - b.top) > px(36f)
        5, 7 -> (b.right - b.left) > px(36f)
        else -> true
    }

    private fun gripAt(p: Point, b: Box): Int {
        var best = -1
        var near = px(24f)
        // on a small selection the middle still moves it
        if (frame(b).contains(p.x, p.y)) near = minOf(near, hypot(p.x - b.centerX, p.y - b.centerY))
        handles(b).forEachIndexed { i, (x, y) ->
            val d = hypot(p.x - x, p.y - y)
            if (d <= near && shows(i, b)) { near = d; best = i }
        }
        return best
    }

    private fun onSelectionAt(x: Float, y: Float): Boolean {
        if (special != Special.LASSO || erasing) return false
        val b = Selection.bounds(selected) ?: return false
        val p = Point((x - offX) / scale, (y - offY) / scale)
        return gripAt(p, b) >= 0 || frame(b).contains(p.x, p.y)
    }

    private fun lift() {
        if (lifted.isNotEmpty() || selected.isEmpty()) return
        lifted = selected.mapTo(HashSet()) { it.id }
        cacheDirty = true
    }

    /** True while another note is open beside this one, so what is dragged may leave the page. */
    var canDragOut = false

    /** The picture of what is being carried; it lies over the whole screen, so no edge cuts it. */
    private var ghost: android.graphics.drawable.BitmapDrawable? = null
    private var ghostLeft = 0f
    private var ghostTop = 0f

    private fun carry() {
        val root = rootView
        var picture = ghost
        if (picture == null) {
            val box = Selection.bounds(selected) ?: return
            val margin = 24f
            val wide = box.right - box.left + margin * 2
            val tall = box.bottom - box.top + margin * 2
            val k = minOf(scale, 1800f / maxOf(wide, tall))
            val bitmap = Bitmap.createBitmap((wide * k).toInt().coerceAtLeast(1), (tall * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(k, k)
            canvas.translate(margin - box.left, margin - box.top)
            selected.sortedBy { it.order }.forEach {
                if (it.isBox) renderer.box(canvas, it) else renderer.stroke(canvas, it.tool, it.color, it.width, it.points, it.style)
            }
            ghostLeft = box.left - margin
            ghostTop = box.top - margin
            picture = android.graphics.drawable.BitmapDrawable(resources, bitmap).apply { alpha = 235 }
            ghost = picture
            root.overlay.add(picture)
        }
        val here = IntArray(2)
        getLocationInWindow(here)
        val left = here[0] + offX + (ghostLeft + moveX) * scale
        val top = here[1] + offY + (ghostTop + moveY) * scale
        val box = Selection.bounds(selected) ?: return
        val wide = (box.right - box.left + 48f) * scale
        val tall = (box.bottom - box.top + 48f) * scale
        // lifted off the page: a touch larger while it is in the hand
        picture.setBounds((left - wide * 0.02f).toInt(), (top - tall * 0.02f).toInt(), (left + wide * 1.02f).toInt(), (top + tall * 1.02f).toInt())
        root.invalidate()
    }

    private fun putDown() {
        ghost?.let { rootView.overlay.remove(it); rootView.invalidate() }
        ghost = null
    }

    override fun onDetachedFromWindow() {
        putDown()
        super.onDetachedFromWindow()
    }

    private fun resetDrag() {
        putDown()
        if (lifted.isNotEmpty()) { lifted = emptySet(); cacheDirty = true }
        moving = false
        grip = -1
        stretchX = 1f
        stretchY = 1f
        turn = 0f
        moveX = 0f
        moveY = 0f
    }

    private fun dragGrip(p: Point, b: Box) {
        if (grip == 8) {
            val from = kotlin.math.atan2(gripY - pivotY, gripX - pivotX)
            val to = kotlin.math.atan2(p.y - pivotY, p.x - pivotX)
            var angle = Math.toDegrees((to - from).toDouble()).toFloat()
            angle = ((angle + 540f) % 360f) - 180f
            // it catches at the straight angles
            val straight = Math.round(angle / 90f) * 90f
            turn = if (kotlin.math.abs(angle - straight) < 4f) straight else angle
            return
        }
        val vx = gripX - pivotX
        val vy = gripY - pivotY
        when (grip) {
            4, 6 -> stretchX = ((p.x - pivotX) / vx).coerceIn(0.1f, 10f)
            5, 7 -> stretchY = ((p.y - pivotY) / vy).coerceIn(0.1f, 10f)
            else -> {
                val k = (((p.x - pivotX) * vx + (p.y - pivotY) * vy) / (vx * vx + vy * vy).coerceAtLeast(0.01f)).coerceIn(0.1f, 10f)
                stretchX = k
                stretchY = k
            }
        }
    }

    private fun startPinch(e: MotionEvent) {
        val b = Selection.bounds(selected) ?: return
        pinchIds = intArrayOf(e.getPointerId(0), e.getPointerId(1))
        pinchStart = floatArrayOf(
            (e.getX(0) - offX) / scale, (e.getY(0) - offY) / scale,
            (e.getX(1) - offX) / scale, (e.getY(1) - offY) / scale,
        )
        resetDrag()
        pivotX = b.centerX
        pivotY = b.centerY
        invalidate()
    }

    private fun movePinch(e: MotionEvent) {
        val ids = pinchIds ?: return
        val i = e.findPointerIndex(ids[0])
        val j = e.findPointerIndex(ids[1])
        if (i < 0 || j < 0) return
        val ax = (e.getX(i) - offX) / scale
        val ay = (e.getY(i) - offY) / scale
        val bx = (e.getX(j) - offX) / scale
        val by = (e.getY(j) - offY) / scale
        lift()
        val (cx, cy, dx, dy) = pinchStart.toList()
        val k = (hypot(bx - ax, by - ay) / hypot(dx - cx, dy - cy).coerceAtLeast(1f)).coerceIn(0.1f, 10f)
        stretchX = k
        stretchY = k
        var angle = Math.toDegrees((kotlin.math.atan2(by - ay, bx - ax) - kotlin.math.atan2(dy - cy, dx - cx)).toDouble()).toFloat()
        angle = ((angle + 540f) % 360f) - 180f
        // a plain resize must not tilt the writing
        turn = if (kotlin.math.abs(angle) < 6f) 0f else angle
        // the middle of the selection follows the middle of the fingers
        val box = Selection.bounds(selected) ?: return
        val rad = Math.toRadians(turn.toDouble())
        val rx = (box.centerX - (cx + dx) / 2) * k
        val ry = (box.centerY - (cy + dy) / 2) * k
        moveX = (ax + bx) / 2 + (rx * kotlin.math.cos(rad) - ry * kotlin.math.sin(rad)).toFloat() - box.centerX
        moveY = (ay + by) / 2 + (rx * kotlin.math.sin(rad) + ry * kotlin.math.cos(rad)).toFloat() - box.centerY
        invalidate()
    }

    private fun endPinch(apply: Boolean) {
        if (pinchIds == null) return
        pinchIds = null
        if (apply) applyDrag()
        resetDrag()
        invalidate()
    }

    /** Writes down what the hand did to the selection; a touch that barely moved changes nothing. */
    private fun applyDrag() {
        val current = page ?: return
        if (kotlin.math.abs(stretchX - 1f) < 0.02f && kotlin.math.abs(stretchY - 1f) < 0.02f &&
            turn == 0f && hypot(moveX, moveY) * scale < 1f
        ) return
        applySelection(
            Selection.transform(current, selected, pivotX, pivotY, stretchX, stretchY, turn, moveX, moveY) { s ->
                val from = android.graphics.BitmapFactory.decodeFile(java.io.File(library.dir(notebook), s.text).path)
                // as it looks on the page first (stretched), then turned
                val tall = if (from == null) 1f else
                    ((s.bounds.bottom - s.bounds.top) * stretchY) / ((s.bounds.right - s.bounds.left) * stretchX) *
                        from.width / from.height
                turned(s, Matrix().apply { setScale(1f, tall); postRotate(turn) })
            },
            true,
        )
    }

    /** The selected things where the hand has them now, drawn over the page while dragging. */
    private fun drawDragged(canvas: Canvas) {
        canvas.save()
        canvas.translate(pivotX + moveX, pivotY + moveY)
        canvas.rotate(turn)
        canvas.scale(stretchX, stretchY)
        canvas.translate(-pivotX, -pivotY)
        for (s in selected) {
            if (s.isBox) renderer.box(canvas, s)
            else renderer.stroke(canvas, s.tool, s.color, s.width, s.points, s.style)
        }
        canvas.restore()
    }

    private fun clearSelection() {
        selected = emptyList()
        spot = null
        if (region != null) { region = null; onRegion(false) }
        onSelection(false)
        invalidate()
    }

    private fun applySelection(change: Change, keep: Boolean) {
        val current = page ?: return
        if (change.isEmpty) return
        current.commit(change)
        save(Op.Commit(change))
        selected = if (keep) change.added else emptyList()
        // the marked area belonged to where the writing was before it was moved or removed
        if (region != null) { region = null; onRegion(false) }
        onSelection(selected.isNotEmpty())
        refresh()
    }

    /**
     * Removes the marked area from the page for good, as a part of it: writing that crosses the edge is cut
     * exactly there, and on a PDF or under a picture the place is filled with the colour of the page around
     * it, so it looks as if nothing was ever written or printed there. One undo brings it all back.
     */
    fun cutRegion() {
        val current = page ?: return
        val area = region ?: return
        if (busy) return
        val cut = Selection.cut(current, current.strokes(), area)
        val left = area.minOf { it.x }; val top = area.minOf { it.y }
        val right = area.maxOf { it.x }; val bottom = area.maxOf { it.y }
        val box = Box(left, top, right, bottom)
        // plain paper has nothing to cover: its ruling and grain stay as they are. A PDF or a picture does
        val needsPatch = backdrop != null || current.strokes().any { it.tool == Tool.IMAGE && it.reach.intersects(box) }
        val patch = if (!needsPatch) null else hideBackground(current, area, box)
        val change = Change(cut.removed, cut.added + listOfNotNull(patch))
        if (change.isEmpty) { toast(L("المنطقة فارغة")); return }
        current.commit(change)
        save(Op.Commit(change))
        clearSelection()
        refresh()
    }

    /**
     * What covers [area] so that only background is seen there. Where the surroundings are one colour it is
     * that colour, exactly; where they are shaded or banded, a picture rebuilt from the edges of the area.
     */
    private fun hideBackground(current: Page, area: List<Point>, box: Box): Stroke {
        fun plain(colour: Int): Stroke {
            val id = current.newId()
            return Stroke(id, id, Tool.PATCH, colour, 1f, area)
        }
        return runCatching {
            // the area and a margin around it, at the sharpness of the page picture
            val margin = 24f
            val left = box.left - margin
            val top = box.top - margin
            val wide = box.right - box.left + margin * 2
            val tall = box.bottom - box.top + margin * 2
            val k = minOf((backdrop?.width ?: width).toFloat() / PAGE_W, 1200f / maxOf(wide, tall))
            val w = (wide * k).toInt().coerceAtLeast(1)
            val h = (tall * k).toInt().coerceAtLeast(1)
            fun picture(draw: (Canvas) -> Unit): IntArray {
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.scale(k, k)
                canvas.translate(-left, -top)
                draw(canvas)
                val out = IntArray(w * h)
                bitmap.getPixels(out, 0, w, 0, 0, w, h)
                bitmap.recycle()
                return out
            }
            // the page without any writing
            val under = picture { canvas ->
                canvas.drawColor(paperColorOf(info))
                Renderer().apply { images = Pdf.images(library, notebook); view = RectF(left, top, left + wide, top + tall) }
                    .page(canvas, info, backdrop, current.strokes().filter { it.tool == Tool.IMAGE || it.tool == Tool.PATCH })
            }
            val outline = picture { canvas ->
                val path = android.graphics.Path()
                path.moveTo(area[0].x, area[0].y)
                for (p in area) path.lineTo(p.x, p.y)
                path.close()
                // a little wider than marked, so no rim of the old page is left
                canvas.drawPath(path, android.graphics.Paint().apply {
                    color = Color.BLACK; style = android.graphics.Paint.Style.FILL_AND_STROKE; strokeWidth = 3f; isAntiAlias = false
                })
            }
            val hole = BooleanArray(w * h) { outline[it] != 0 }
            val (colour, share) = Fill.background(under, w, h, hole) ?: return@runCatching plain(paperColorOf(info))
            if (share >= 0.85f) return@runCatching plain(colour)
            val made = Bitmap.createBitmap(Fill.rebuild(under, w, h, hole, colour, share), w, h, Bitmap.Config.ARGB_8888)
            val name = "fill-${System.currentTimeMillis()}.png"
            java.io.File(library.dir(notebook), name).outputStream().use { made.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val id = current.newId()
            Stroke(id, id, Tool.IMAGE, 0, 1f, listOf(Point(left, top), Point(left + w / k, top + h / k)), name)
        }.getOrElse { plain(paperColorOf(info)) }
    }

    fun scaleSelection(factor: Float) { page?.let { applySelection(Selection.scale(it, selected, factor), true) } }
    fun recolorSelection(value: Int) { page?.let { applySelection(Selection.recolor(it, selected, value), true) } }
    fun duplicateSelection() { page?.let { applySelection(Selection.duplicate(it, selected), true) } }
    fun deleteSelection() = applySelection(Change(selected, emptyList()), false)

    fun selectAll() {
        val current = page ?: return
        clearSelection()
        selected = current.strokes().filter { it.tool != Tool.PATCH && !it.isFill && pickKind.allows(it) }
        onSelection(selected.isNotEmpty())
        if (selected.isEmpty()) toast(L("لا يوجد ما يُحدَّد", "Nothing to select"))
        invalidate()
    }

    fun deselect() = clearSelection()

    /** Keeps the chosen things to paste on this page, another page or another notebook. */
    fun copySelection(cut: Boolean) {
        if (selected.isEmpty()) return
        Clip.strokes = selected.toList()
        Clip.pictures = selected.filter { it.tool == Tool.IMAGE }.associate { it.text to java.io.File(library.dir(notebook), it.text) }
        if (cut) deleteSelection()
        toast(if (cut) L("تم القص. افتح الصفحة المطلوبة واضغط «لصق».", "Cut: open a page and press Paste") else L("تم النسخ. افتح الصفحة المطلوبة واضغط «لصق».", "Copied: open a page and press Paste"))
    }

    fun paste() {
        receive(Clip.strokes, Clip.pictures, null)
    }

    /** Screen pixels for one page unit. */
    val onScreenScale get() = scale

    /** What is chosen, with the files of its pictures; null when nothing is. */
    fun picked(): Pair<List<Stroke>, Map<String, java.io.File>>? = if (selected.isEmpty()) null else
        selected.toList() to selected.filter { it.tool == Tool.IMAGE }.associate { it.text to java.io.File(library.dir(notebook), it.text) }

    /** Takes what is chosen off this page; says which page's file it left and what left it. */
    fun removePicked(): Pair<java.io.File, Change>? {
        if (selected.isEmpty() || busy) return null
        val change = Change(selected, emptyList())
        val from = library.journalFile(notebook, info.id)
        applySelection(change, false)
        return from to change
    }

    /** Is this point of the screen over this page? */
    fun contains(x: Float, y: Float): Boolean {
        val at = IntArray(2)
        getLocationOnScreen(at)
        return x >= at[0] && x <= at[0] + width && y >= at[1] && y <= at[1] + height
    }

    /** Puts strokes on this page, centred on the screen point [at] or on the middle of what is seen. */
    fun receive(strokes: List<Stroke>, pictures: Map<String, java.io.File>, at: Pair<Float, Float>?, sourceScale: Float = 0f): Boolean {
        val current = page ?: return false
        if (busy || strokes.isEmpty() || (placeholder != null && current === placeholder)) return false
        val box = Selection.bounds(strokes) ?: return false
        val names = HashMap<String, String>()
        // the pictures come along into this notebook
        for ((name, file) in pictures) runCatching {
            val to = "img-${System.currentTimeMillis()}-${names.size}.png"
            file.copyTo(java.io.File(library.dir(notebook), to))
            names[name] = to
        }
        // it keeps the size it had on the screen, whatever the zoom of each note
        val k = if (sourceScale > 0f && scale > 0f) sourceScale / scale else 1f
        val coming = strokes.mapNotNull { if (it.tool != Tool.IMAGE) it else names[it.text]?.let { n -> it.copy(text = n) } }.map {
            it.copy(width = it.width * k, points = it.points.map { p ->
                p.copy(x = box.centerX + (p.x - box.centerX) * k, y = box.centerY + (p.y - box.centerY) * k)
            })
        }
        // nothing may be left behind: a picture that could not be copied stops the whole transfer
        if (coming.size != strokes.size) { toast(L("تعذر نقل الصورة", "Could not copy the picture")); return false }
        var x = centerX()
        var y = centerY()
        if (at != null) {
            val here = IntArray(2)
            getLocationOnScreen(here)
            x = (at.first - here[0] - offX) / scale
            y = (at.second - here[1] - offY) / scale
        }
        val change = Selection.paste(current, coming, x - box.centerX, y - box.centerY)
        clearSelection()
        insert(change)
        selected = change.added
        onSelection(selected.isNotEmpty())
        invalidate()
        return true
    }

    /** Told where on the screen the chosen writing was let go outside this page; true when it was taken there. */
    var onDropOut: ((Float, Float) -> Boolean)? = null

    /** A tap on an empty place with the selection tool: the hand is done choosing. */
    var onSelectionDone: () -> Unit = {}

    /** A turned or mirrored copy of a picture's file; the old one stays for undo. */
    private fun turned(s: Stroke, matrix: Matrix): String = runCatching {
        val from = android.graphics.BitmapFactory.decodeFile(java.io.File(library.dir(notebook), s.text).path)
        val made = Bitmap.createBitmap(from, 0, 0, from.width, from.height, matrix, true)
        val name = "img-${System.currentTimeMillis()}-${s.id}.png"
        java.io.File(library.dir(notebook), name).outputStream().use { made.compress(Bitmap.CompressFormat.PNG, 100, it) }
        name
    }.getOrDefault(s.text)

    fun rotateSelection() {
        page?.let { p -> applySelection(Selection.rotate(p, selected) { turned(it, Matrix().apply { setRotate(90f) }) }, true) }
    }

    fun flipSelection(sideways: Boolean) {
        page?.let { p ->
            applySelection(Selection.flip(p, selected, sideways) {
                turned(it, Matrix().apply { if (sideways) setScale(-1f, 1f) else setScale(1f, -1f) })
            }, true)
        }
    }

    fun thickenSelection(factor: Float) { page?.let { applySelection(Selection.thicken(it, selected, factor), true) } }
    fun reorderSelection(front: Boolean) { page?.let { applySelection(Selection.reorder(it, selected, front), true) } }
    fun selectionToText() = write(selected)

    /** The chosen things as a picture on the colour of the paper, saved to the gallery and offered for sharing. */
    fun shareSelection() {
        val box = Selection.bounds(selected) ?: return
        val strokes = selected.toList()
        val margin = 24f
        val wide = box.right - box.left + margin * 2
        val tall = box.bottom - box.top + margin * 2
        val k = minOf(3f, 2400f / maxOf(wide, tall))
        runCatching {
            val bitmap = Bitmap.createBitmap((wide * k).toInt().coerceAtLeast(1), (tall * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(paperColorOf(info))
            canvas.scale(k, k)
            canvas.translate(margin - box.left, margin - box.top)
            Renderer().apply { images = Pdf.images(library, notebook); view = RectF(box.left - margin, box.top - margin, box.right + margin, box.bottom + margin) }
                .page(canvas, info, null, strokes, sheet = false)
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "qalam-${System.currentTimeMillis()}.png")
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Qalam")
            }
            val uri = context.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            context.contentResolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/png")
                .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(android.content.Intent.createChooser(send, L("مشاركة", "Share")))
        }.onFailure { toast(L("تعذر حفظ الصورة", "Could not save the picture")) }
    }

    private var journal = Journal(library.journalFile(notebook, info.id))
    private var page: Page? = null

    // view transform: screen = page * scale + offset
    private var fit = 1f
    private var zoom = 1f
    private var offX = 0f
    private var offY = 0f
    private val scale get() = fit * zoom

    private var cache: Bitmap? = null
    private var cacheDirty = true
    private var cacheValid = false // the picture still matches the writing, wherever the view has moved
    private val cacheHas = HashSet<String>() // the pages whose writing is in the picture
    private var moved = false // dirty only because the view moved
    private var stamp = 0 // bumped whenever a picture being drawn behind the scenes goes out of date
    private var spare: Bitmap? = null
    private var sharpening = false
    private val sharpRenderer by lazy { Renderer().apply { images = Pdf.images(library, notebook) } }
    private val sheetRenderer by lazy { Renderer().apply { images = Pdf.images(library, notebook) } }
    private val sheets = LinkedHashMap<String, Sheet>(8, 0.75f, true)

    /** A tablet with little memory (3 or 4 GB) keeps fewer and lighter pictures. */
    private val weak = android.app.ActivityManager.MemoryInfo().also {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(it)
    }.totalMem < 4_500_000_000L
    private val sheetsKept = if (weak) 3 else 5
    private val building = HashSet<String>()
    private var sheetsPosted = false
    private val sheetTask = Runnable { sheetsPosted = false; ensureSheets() }
    private val smoothPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var detail: Bitmap? = null
    private val detailMatrix = Matrix()
    private var wanted: Matrix? = null
    private var version = 0 // bumped whenever the saved content changes
    /** Bumped every time this view draws, so another screen knows when there is something new to show. */
    var drawStamp = 0
        private set
    private val cacheMatrix = Matrix() // transform the cache was rendered with

    private var penId = -1
    private var penIsFinger = false
    private val livePoints = ArrayList<Point>()
    private var liveTool = Tool.INK
    private var lastRaw: Point? = null
    private var rawBefore: Point? = null
    private var lastTime = 0L
    private var eraseSession: EraseSession? = null
    private var styleSession: StyleSession? = null

    private var gesture = false
    private var gestureStart = 0L
    private var maxFingers = 0
    private var pinched = false // this touch changed the zoom
    private var travelled = 0f
    private var focusX = 0f
    private var focusY = 0f
    private var span = 0f
    private var fingers = 0

    init {
        val first = info
        val ready = Preload.ready.remove(nbKey(first)) ?: nbCache.remove(nbKey(first))?.let { it.page to it.backdrop }
        // the writing is read right here, so the page never shows blank and then fills in
        val early = if (ready == null) runCatching { journal.load() }.getOrNull() else null
        if (early != null) page = early
        if (ready != null) {
            page = ready.first
            backdrop = ready.second
            post { relink(); refresh(); reportView() }
            // the notebook opened with the light picture: sharpen it behind the scenes
            if (first.pdfPage >= 0 && (backdrop?.width ?: 0) < 2000) work.execute {
                runCatching { Pdf.background(library, notebook, first) }
                    .onSuccess { full -> post { if (info === first) { backdrop = full; bgRefresh() } } }
            }
        } else work.execute {
            // the writing first, so the page is usable at once; the PDF sharpens in behind it
            val result = if (early != null) Result.success(early) else runCatching { journal.load() }
            post {
                result.onSuccess { page = it; relink(); refresh(); reportView() }
                    .onFailure { toast(L("تعذر فتح الصفحة: ${it.message}", "Could not open the page: ${it.message}")) }
            }
            if (first.pdfPage >= 0) {
                runCatching { Pdf.background(library, notebook, first, 1100) }.onSuccess { low ->
                    post { if (info === first && backdrop == null) { backdrop = low; bgRefresh() } }
                }
                runCatching { Pdf.background(library, notebook, first) }
                    .onSuccess { full -> post { if (info === first) { backdrop = full; bgRefresh() } } }
                    .onFailure { post { toast(L("تعذر عرض صفحة PDF: ${it.message}", "Could not show the PDF page: ${it.message}")) } }
            }
        }
    }

    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    private fun save(op: Op) {
        val j = journal
        io.execute {
            runCatching { j.append(op) }.onFailure { post { toast(L("تعذر الحفظ: ${it.message}", "Could not save: ${it.message}")) } }
        }
    }

    /** The view moved but nothing was written: keep showing what there is while the sharp picture is drawn. */
    private fun movedRefresh() {
        stamp++
        cacheDirty = true
        moved = true
        version++
        invalidate()
    }

    private fun refresh() {
        stamp++
        moved = false
        cacheDirty = true
        version++
        page?.let { onHistory(it.canUndo, it.canRedo) }
        invalidate()
    }

    private val busy get() = penId != -1

    fun undo() {
        if (busy) return
        if (page?.undo() == true) { save(Op.Undo); clearSelection(); refresh() }
    }

    fun redo() {
        if (busy) return
        if (page?.redo() == true) { save(Op.Redo); clearSelection(); refresh() }
    }

    fun resetZoom() {
        zoom = 1f; offX = 0f; offY = 0f
        if (infinite) {
            // show where the writing is, or the origin on an empty page
            val box = page?.strokes()?.let { Selection.bounds(it) }
            offX = -minOf(0f, (box?.left ?: 0f) - 20f) * scale
            offY = -minOf(0f, (box?.top ?: 0f) - 20f) * scale
        }
        clampOffset()
        refresh()
    }

    /** The view the reader chose (zoom, and the centre in page units), and what the last turn of the screen made of it. */
    private var chosenView: FloatArray? = null
    private var adaptedView: FloatArray? = null

    private fun viewAt(w: Int, h: Int) = floatArrayOf(zoom, (w / 2f - offX) / scale, (h / 2f - offY) / scale)

    private fun sameView(a: FloatArray, b: FloatArray) =
        kotlin.math.abs(a[0] - b[0]) < 0.001f && kotlin.math.abs(a[1] - b[1]) < 0.5f && kotlin.math.abs(a[2] - b[2]) < 0.5f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        // turned or resized: remember the zoom and the spot in the middle of the screen. The lock screen
        // is upright, so locking turns the page for a moment: if the reader has not touched the view
        // since, the view they chose is kept, not what the passing size made of it
        val keep = if (oldw > 0 && oldh > 0 && fit > 0f && pendingView == null) {
            val now = viewAt(oldw, oldh)
            val chosen = chosenView
            val adapted = adaptedView
            if (chosen != null && adapted != null && sameView(now, adapted)) chosen else now
        } else null
        chosenView = keep
        adaptedView = null
        cache?.recycle()
        cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        cacheValid = false
        spare = null
        sheets.clear()
        fit = w / PAGE_W
        if (keep != null) {
            zoom = keep[0].coerceIn(minZoom, MAX_ZOOM)
            offX = w / 2f - keep[1] * scale
            offY = h / 2f - keep[2] * scale
            if (zoom != keep[0]) onZoom(zoom)
            clampOffset(); refresh()
            adaptedView = viewAt(w, h)
            // what is saved to reopen on is the chosen view, not the passing one
            onView(info.id, keep[0], keep[1], keep[2])
            return
        }
        if (w != oldw) {
            resetZoom()
            if (carryDir != 0 && !infinite) {
                zoom = carryZoom
                offX = carryX
                offY = carryY
                carryDir = 0
                clampOffset(); refresh()
            }
            pendingView?.let { v ->
                pendingView = null
                zoom = v[0].coerceIn(minZoom, MAX_ZOOM)
                offX = width / 2f - v[1] * scale
                offY = height / 2f - v[2] * scale
                clampOffset(); refresh()
            }
        } else { clampOffset(); refresh() }
    }

    /** Far enough out to see the whole page. */
    private val minZoom get() = if (infinite) 0.1f else minOf(1f, height / (pageH * fit)) * 0.9f

    private fun currentMatrix() = Matrix().apply { setScale(scale, scale); postTranslate(offX, offY) }

    private fun renderCache() {
        val bitmap = cache ?: return
        val canvas = Canvas(bitmap)
        canvas.drawColor(deskColor)
        cacheMatrix.set(currentMatrix())
        canvas.concat(cacheMatrix)
        var strokes = eraseSession?.visible() ?: styleSession?.visible() ?: page?.strokes() ?: emptyList()
        if (lifted.isNotEmpty()) strokes = strokes.filter { it.id !in lifted }
        // the last sharp picture stays under the view until the new one is ready, so it never drops to pixels
        renderer.closeness = zoom
        renderer.view = if (infinite) viewRect() else null
        renderer.page(canvas, info, backdrop, onScreen(strokes), revealed, detail = detail, detailMatrix = detailMatrix)
        drawNeighbors(canvas)
        cacheHas.clear()
        cacheHas.add(nbKey(info))
        listOfNotNull(prevInfo, nextInfo).forEach { if (nbCache[nbKey(it)] != null) cacheHas.add(nbKey(it)) }
        cacheDirty = false
        cacheValid = true
        moved = false
        eraseSession?.takeDirty() // already drawn
        styleSession?.takeDirty()
        sharpenPdf()
    }

    private fun onScreen(strokes: List<Stroke>): List<Stroke> {
        val v = viewRect()
        val area = Box(v.left, v.top, v.right, v.bottom)
        return strokes.filter { it.reach.intersects(area) }
    }

    /**
     * Draws one part of the cached picture again. Erasing changes a small area at a time,
     * and redrawing the whole page for every movement is what made the eraser lag.
     */
    private fun repaint(area: Box) {
        val bitmap = cache ?: return
        val pixels = RectF(area.left, area.top, area.right, area.bottom)
        cacheMatrix.mapRect(pixels)
        // whole pixels, so no faint outline is left around the redrawn part
        val clip = Rect()
        pixels.roundOut(clip)
        clip.inset(-2, -2)
        if (!clip.intersect(0, 0, bitmap.width, bitmap.height)) return
        // the part is drawn apart, with a margin around it, and only its inside is copied onto the picture:
        // drawing straight into the picture left thin white lines along the edges of the redrawn part
        val margin = 8
        val w = clip.width() + margin * 2
        val h = clip.height() + margin * 2
        val part = scratch?.takeIf { it.width >= w && it.height >= h } ?: Bitmap.createBitmap(
            maxOf(w, scratch?.width ?: 0), maxOf(h, scratch?.height ?: 0), Bitmap.Config.ARGB_8888,
        ).also { scratch = it }
        val left = clip.left - margin
        val top = clip.top - margin
        val drawn = RectF(left.toFloat(), top.toFloat(), (left + w).toFloat(), (top + h).toFloat())
        val back = Matrix()
        cacheMatrix.invert(back)
        back.mapRect(drawn)
        val wide = Box(drawn.left, drawn.top, drawn.right, drawn.bottom)
        val canvas = Canvas(part)
        canvas.clipRect(0, 0, w, h)
        canvas.drawColor(deskColor)
        canvas.translate(-left.toFloat(), -top.toFloat())
        canvas.concat(cacheMatrix)
        val strokes = eraseSession?.visible(wide) ?: styleSession?.visible(wide) ?: page?.strokes()?.filter { it.reach.intersects(wide) } ?: emptyList()
        renderer.closeness = zoom
        renderer.view = if (infinite) viewRect() else null
        renderer.page(canvas, info, backdrop, strokes, revealed, detail = detail, detailMatrix = detailMatrix)
        if (!infinite && (wide.top < 0f || wide.bottom > pageH)) drawNeighbors(canvas)
        Canvas(bitmap).drawBitmap(part, Rect(margin, margin, margin + clip.width(), margin + clip.height()), clip, copyPaint)
    }

    private var scratch: Bitmap? = null
    private val copyPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }

    override fun onDraw(canvas: Canvas) {
        drawStamp++
        if (offY != shownY) { shownY = offY; post { onScroll() } }
        val bitmap = cache ?: return
        replay?.let {
            drawReplay(canvas, it)
            return
        }
        if (gesture || panning) {
            ensureSheets()
            refine()
            drawGesture(canvas, bitmap)
            return
        }
        if (cacheDirty) {
            if (moved && cacheValid && !busy && page?.let { sheets[nbKey(info)] != null } == true) {
                sharpen()
                drawGesture(canvas, bitmap)
                drawOverlay(canvas)
                return
            }
            renderCache()
        } else {
            eraseSession?.takeDirty()?.let(::repaint)
            styleSession?.takeDirty()?.let(::repaint)
        }
        canvas.drawBitmap(cache ?: bitmap, 0f, 0f, null)
        if (!busy) scheduleSheets()
        if (livePoints.isNotEmpty() && eraseSession == null) {
            canvas.save()
            canvas.concat(currentMatrix())
            renderer.step = 3f
            renderer.live = true
            drawLive(canvas)
            renderer.step = 1.5f
            renderer.live = false
            canvas.restore()
        }
        drawOverlay(canvas)
    }

    /**
     * What the teacher sees on this screen, zoom and scrolling included, fitted into another screen.
     * It is made from the pictures this view already keeps, so it never redraws the page by itself
     * and never slows the writing. Toolbars and the selection box are left out.
     */
    fun drawForAudience(canvas: Canvas, w: Int, h: Int) {
        val bitmap = cache ?: return
        if (w <= 0 || h <= 0 || width <= 0 || height <= 0) return
        val k = minOf(w.toFloat() / width, h.toFloat() / height)
        val keepView = renderer.view
        canvas.save()
        canvas.translate((w - width * k) / 2f, (h - height * k) / 2f)
        canvas.scale(k, k)
        canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
        val replaying = replay
        // while the view moves (or is about to be redrawn) the whole-page pictures are used, the same as on this screen
        if (replaying != null) drawReplay(canvas, replaying)
        else if ((gesture || panning || cacheDirty) && sheets[nbKey(info)] != null) drawGesture(canvas, bitmap)
        else canvas.drawBitmap(bitmap, 0f, 0f, null)
        renderer.closeness = zoom
        renderer.view = keepView
        canvas.save()
        canvas.concat(currentMatrix())
        if (livePoints.isNotEmpty() && eraseSession == null) {
            renderer.step = 3f
            renderer.live = true
            drawLive(canvas)
            renderer.step = 1.5f
            renderer.live = false
        }
        drawFading(canvas)
        drawLiveLaser(canvas)
        if (busy && gestureSpecial == Special.TEMP_INK) {
            renderer.stroke(canvas, Tool.BALLPOINT, color, penWidth, gesturePoints)
        }
        if (curtain > 0f) {
            overlay.style = Paint.Style.FILL
            overlay.color = android.graphics.Color.rgb(55, 65, 81)
            canvas.drawRect(curtainRect(extent()), overlay)
        }
        canvas.restore()
        spot?.let {
            val ring = (width + height).toFloat()
            overlay.style = Paint.Style.STROKE
            overlay.strokeWidth = ring * 2
            overlay.color = android.graphics.Color.argb(190, 0, 0, 0)
            canvas.drawCircle(it.x * scale + offX, it.y * scale + offY, 110f * resources.displayMetrics.density + ring, overlay)
        }
        canvas.restore()
    }

    /** A moving page: whole-page pictures drawn once, so all the writing is there at any zoom without reloading. */
    private fun drawGesture(canvas: Canvas, bitmap: Bitmap) {
        canvas.drawColor(deskColor)
        canvas.save()
        canvas.concat(currentMatrix())
        val strokes = page?.strokes() ?: emptyList()
        if (infinite) {
            renderer.closeness = zoom
            renderer.view = viewRect()
            renderer.page(canvas, info, null, emptyList())
            val sheet = sheets[nbKey(info)]
            if (sheet != null) canvas.drawBitmap(sheet.bitmap, null, sheet.area, smoothPaint)
            else renderer.page(canvas, info, null, onScreen(strokes), revealed, sheet = false)
        } else {
            drawSheet(canvas, info, backdrop, strokes, renderer)
            val v = viewRect()
            prevInfo?.let { i ->
                val top = -(PAGE_W * i.aspect + gap)
                if (v.top < 0f) drawNeighborSheet(canvas, i, top)
            }
            nextInfo?.let { i ->
                if (v.bottom > pageH) drawNeighborSheet(canvas, i, pageH + gap)
            }
        }
        canvas.restore()
        // (a page read after the picture was taken is blank in it, so it must not cover the writing)
        if (!cacheValid || nbKey(info) !in cacheHas) return
        // the last sharp picture on top, over the open page only
        canvas.save()
        if (!infinite) {
            canvas.concat(currentMatrix())
            canvas.clipRect(0f, 0f, PAGE_W, pageH)
            val back = Matrix()
            currentMatrix().invert(back)
            canvas.concat(back)
        }
        val delta = Matrix()
        cacheMatrix.invert(delta)
        delta.postConcat(currentMatrix())
        canvas.drawBitmap(bitmap, delta, smoothPaint)
        canvas.restore()
    }

    private fun drawSheet(canvas: Canvas, i: PageInfo, background: Bitmap?, strokes: List<Stroke>, fallback: Renderer) {
        val sheet = sheets[nbKey(i)]
        if (sheet != null) canvas.drawBitmap(sheet.bitmap, null, sheet.area, smoothPaint)
        else {
            fallback.view = null
            fallback.page(canvas, i, background, strokes, revealed)
        }
    }

    private fun drawNeighborSheet(canvas: Canvas, i: PageInfo, top: Float) {
        val nb = nbCache[nbKey(i)]
        canvas.save()
        canvas.translate(0f, top)
        drawSheet(canvas, i, nb?.backdrop, nb?.page?.strokes() ?: emptyList(), nbRenderer)
        canvas.restore()
    }

    /** Once the pen is up, brings out-of-date pictures up to date after a short pause. */
    private fun scheduleSheets() {
        if (sheets[nbKey(info)] == null) ensureSheets()
        else if (!sheetsPosted) { sheetsPosted = true; postDelayed(sheetTask, 250) }
    }

    private fun ensureSheets() {
        if (width <= 0) return
        page?.let { wantSheet(info, it.strokes(), backdrop) }
        if (infinite) return
        val at = pages.indexOfFirst { it.id == info.id }
        val near = listOfNotNull(prevInfo, nextInfo, pages.getOrNull(at - 2), pages.getOrNull(at + 2))
        // never ask for more than are kept, or they push each other out and are drawn again for ever
        for (i in near.take(sheetsKept - 1)) if (i.aspect > 0f) nbCache[nbKey(i)]?.let { wantSheet(i, it.page.strokes(), it.backdrop) }
    }

    private fun lookOf(i: PageInfo) = listOf<Any>(i.paper, i.tint, i.bg, i.fill, i.fillType, i.grid).hashCode()

    private fun wantSheet(i: PageInfo, strokes: List<Stroke>, background: Bitmap?) {
        val key = nbKey(i)
        if (sheets[key]?.shows(strokes, background, revealed, lookOf(i)) == true || key in building) return
        val area = if (i.aspect > 0f) RectF(0f, 0f, PAGE_W, PAGE_W * i.aspect) else {
            if (strokes.isEmpty()) { sheets.remove(key); return }
            var box = strokes[0].reach
            for (s in strokes) box = box.union(s.reach)
            RectF(box.left, box.top, box.right, box.bottom)
        }
        // sharp at the size of the screen, without letting a few pages eat the memory
        val most = if (i.aspect > 0f) width * (if (weak) 1.05f else 1.3f) / PAGE_W else 2f
        val k = minOf(most, kotlin.math.sqrt((if (weak) 2_000_000f else 3_000_000f) / (area.width() * area.height())))
        val shownCovers = HashSet(revealed)
        val id = background?.generationId ?: -1
        building.add(key)
        sheetWork.execute {
            val made = runCatching {
                val bitmap = Bitmap.createBitmap(
                    (area.width() * k).toInt().coerceAtLeast(1), (area.height() * k).toInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
                val canvas = Canvas(bitmap)
                canvas.scale(k, k)
                canvas.translate(-area.left, -area.top)
                sheetRenderer.view = null
                sheetRenderer.page(canvas, i, background, strokes, shownCovers, sheet = i.aspect > 0f)
                bitmap.setHasMipMap(true) // stays clean when zoomed far out
                bitmap.prepareToDraw()
                Sheet(bitmap, area, strokes, id, shownCovers, lookOf(i))
            }.getOrNull()
            post {
                building.remove(key)
                if (made != null) {
                    sheets[key] = made
                    while (sheets.size > sheetsKept) sheets.remove(sheets.keys.first())
                    invalidate()
                }
            }
        }
    }

    private var refinedAt = 0L

    /**
     * While the fingers are still zooming or dragging, fresh sharp pictures are made on another thread
     * and put under them as they arrive, so the writing never stays in squares and the fingers never wait.
     */
    private fun refine() {
        if (sharpening || busy || !cacheValid || sheets[nbKey(info)] == null || currentMatrix() == cacheMatrix) return
        val now = SystemClock.uptimeMillis()
        // the picture just replaced is left alone until the screen has let go of it
        if (now - refinedAt < 130) return
        refinedAt = now
        sharpen()
    }

    /** Draws the sharp picture of where the view stopped on another thread, so lifting the fingers never stalls. */
    private fun sharpen() {
        if (sharpening) return
        val current = page ?: return
        val w = width
        val h = height
        val target = spare?.takeIf { it.width == w && it.height == h }
        spare = null
        sharpening = true
        val at = stamp
        val matrix = currentMatrix()
        val view = viewRect()
        val inf = info
        val image = backdrop
        val strokes = onScreen(current.strokes())
        val shownCovers = HashSet(revealed)
        val sharpDetail = detail
        val sharpMatrix = Matrix(detailMatrix)
        val desk = deskColor
        // the neighbours that are in view, each with the height it starts at
        val near = ArrayList<Triple<PageInfo, Float, Nb?>>()
        if (!infinite) {
            prevInfo?.let { if (view.top < -gap) near.add(Triple(it, -(PAGE_W * it.aspect + gap), nbCache[nbKey(it)])) }
            nextInfo?.let { if (view.bottom > pageH + gap) near.add(Triple(it, pageH + gap, nbCache[nbKey(it)])) }
        }
        val nearStrokes = near.map { it.third?.page?.strokes() ?: emptyList() }
        val endless = infinite
        // an imported PDF page is read again for this very view, so it is sharp while the fingers still zoom
        val closer = info.pdfPage >= 0 && zoom > 1.2f
        val s = scale
        val x = offX
        val y = offY
        val has = near.filter { it.third != null }.map { nbKey(it.first) } + nbKey(inf)
        sharpWork.execute {
            val fresh = if (closer) runCatching { Pdf.region(library, notebook, inf, w, h, s, x, y) }.getOrNull() else null
            val made = runCatching {
                val bitmap = target ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(desk)
                canvas.concat(matrix)
                sharpRenderer.closeness = zoom
                sharpRenderer.view = if (endless) view else null
                sharpRenderer.page(canvas, inf, image, strokes, shownCovers, detail = fresh ?: sharpDetail, detailMatrix = if (fresh != null) matrix else sharpMatrix)
                near.forEachIndexed { n, (i, top, nb) ->
                    canvas.save()
                    canvas.translate(0f, top)
                    sharpRenderer.closeness = zoom
                    sharpRenderer.view = null
                    sharpRenderer.page(canvas, i, nb?.backdrop, nearStrokes[n])
                    canvas.restore()
                }
                bitmap
            }.getOrNull()
            post {
                sharpening = false
                if (fresh != null && inf === info) {
                    detail = fresh
                    detailMatrix.set(matrix)
                }
                if (made == null) {
                    moved = false // no memory for a second picture: draw it the direct way
                } else if (at == stamp && cacheDirty && moved && !busy && !gesture && !panning && matrix == currentMatrix() &&
                    made.width == width && made.height == height
                ) {
                    spare = cache
                    cache = made
                    cacheMatrix.set(matrix)
                    cacheHas.clear()
                    cacheHas.addAll(has)
                    cacheDirty = false
                    cacheValid = true
                    moved = false
                    sharpenPdf()
                } else if (at == stamp && (gesture || panning) && !busy && made.width == width && made.height == height) {
                    // still moving: slightly behind the fingers, but far sharper than the stored picture
                    spare = cache
                    cache = made
                    cacheMatrix.set(matrix)
                    cacheHas.clear()
                    cacheHas.addAll(has)
                    cacheDirty = true
                    moved = true
                    cacheValid = true
                } else spare = made
                invalidate()
            }
        }
    }

    /** Re-renders only the visible part of an imported PDF at screen resolution. */
    private fun sharpenPdf() {
        if (info.pdfPage < 0 || width <= 0 || zoom <= 1.2f) { detail = null; wanted = null; return }
        val matrix = currentMatrix()
        if (detail != null && matrix == detailMatrix) return
        if (matrix == wanted) return
        wanted = Matrix(matrix)
        val w = width
        val h = height
        val s = scale
        val x = offX
        val y = offY
        val inf = info
        work.execute {
            val image = runCatching { Pdf.region(library, notebook, inf, w, h, s, x, y) }.getOrNull() ?: return@execute
            post {
                if (inf === info && matrix == currentMatrix()) {
                    detail = image
                    detailMatrix.set(matrix)
                    bgRefresh()
                } else if (inf === info) { wanted = null; bgRefresh() }
            }
        }
    }

    private fun drawReplay(canvas: Canvas, all: List<Stroke>) {
        canvas.drawColor(deskColor)
        canvas.save()
        canvas.concat(currentMatrix())
        renderer.closeness = zoom
        renderer.view = if (infinite) viewRect() else null
        var left = replayCount
        val shown = ArrayList<Stroke>()
        for (s in all) {
            if (left <= 0) break
            val cost = if (s.isBox) 3 else s.points.size
            shown.add(if (cost <= left || s.isBox) s else s.copy(points = s.points.take(left)))
            left -= cost
        }
        renderer.page(canvas, info, backdrop, shown, revealed)
        canvas.restore()
    }

    private fun laserWidth() = laserSize * resources.displayMetrics.density / scale

    /** A laser looks like light: a wide faint halo, a strong colour and a white-hot centre. */
    private fun laser(canvas: Canvas, points: List<Point>, color: Int, width: Float, strength: Float) {
        fun layer(size: Float, alpha: Int, tint: Int) = renderer.stroke(
            canvas, Tool.BALLPOINT,
            (tint and 0x00FFFFFF) or ((alpha * strength).toInt().coerceIn(0, 255) shl 24),
            width * size, points,
        )
        layer(3.2f, 40, color)
        layer(2f, 90, color)
        layer(1.1f, 255, color)
        layer(0.4f, 235, android.graphics.Color.WHITE)
    }

    private fun drawFading(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        fading.forEach {
            if (!it.laser) renderer.stroke(canvas, Tool.BALLPOINT, it.color, it.width, it.points)
            else {
                // full strength for the first half of its life, then it fades out
                val left = 1f - (now - it.born).toFloat() / it.life.coerceAtLeast(1)
                laser(canvas, it.points, it.color, it.width, (left * 2).coerceIn(0f, 1f))
            }
        }
    }

    private fun drawLiveLaser(canvas: Canvas) {
        if (special != Special.LASER) return
        val drawing = busy && gestureSpecial == Special.LASER && gesturePoints.isNotEmpty()
        if (drawing && laserTrail) laser(canvas, gesturePoints, laserColor, laserWidth(), 1f)
        val tip = if (drawing) gesturePoints.last() else hover
        if (tip != null) laser(canvas, listOf(tip), laserColor, laserWidth() * 1.5f, 1f)
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (special != Special.LASER) {
            hover = null
            return super.onHoverEvent(event)
        }
        hover = if (event.actionMasked == MotionEvent.ACTION_HOVER_EXIT) null
        else Point((event.x - offX) / scale, (event.y - offY) / scale)
        invalidate()
        return true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        applyFrameRate()
    }

    /** Android 15 and later: keep the screen at its high refresh rate while this view draws, or at 60 while sharing. */
    fun applyFrameRate() {
        if (android.os.Build.VERSION.SDK_INT < 35) return
        // the screen's own top rate (144 Hz where it has it), not just "high"
        requestedFrameRate = if (Sharing.limit) 60f
        else display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
    }

    private fun drawOverlay(canvas: Canvas) {
        val density = resources.displayMetrics.density
        canvas.save()
        canvas.concat(currentMatrix())
        val now = SystemClock.uptimeMillis()
        fading.removeAll { now - it.born > it.life }
        drawFading(canvas)
        drawLiveLaser(canvas)
        if (busy && gesturePoints.isNotEmpty()) {
            when (gestureSpecial) {
                Special.SHAPE -> {
                    val lines = if (shape == Shape.AUTO) listOf(gesturePoints) else Shapes.build(shape, gesturePoints)
                    lines.forEach { renderer.stroke(canvas, Tool.BALLPOINT, color, penWidth, it) }
                    Shapes.hidden(shape, gesturePoints).forEach { renderer.stroke(canvas, Tool.BALLPOINT, color, penWidth, it, LINE_DASHED) }
                }
                                Special.TEMP_INK -> renderer.stroke(canvas, Tool.BALLPOINT, color, penWidth, gesturePoints)
                Special.TO_TEXT -> renderer.stroke(canvas, Tool.BALLPOINT, android.graphics.Color.GRAY, 1.5f / zoom, gesturePoints)
                Special.STYLE -> {}
                Special.LASSO -> if (!moving && grip < 0 && gesturePoints.isNotEmpty()) {
                    if (lassoBox) {
                        val a = gesturePoints.first()
                        val b = gesturePoints.last()
                        overlay.style = Paint.Style.STROKE
                        overlay.strokeWidth = 1.5f * density / scale
                        overlay.color = android.graphics.Color.GRAY
                        canvas.drawRect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y), overlay)
                    } else renderer.stroke(canvas, Tool.BALLPOINT, android.graphics.Color.GRAY, 1.5f / zoom, gesturePoints)
                }
                Special.ERASE_AREA -> renderer.stroke(canvas, Tool.BALLPOINT, android.graphics.Color.RED, 1.5f / zoom, gesturePoints)
                Special.SNIP -> {
                    val a = gesturePoints.first()
                    val b = gesturePoints.last()
                    overlay.style = Paint.Style.STROKE
                    overlay.strokeWidth = 2f * density / scale
                    overlay.color = android.graphics.Color.rgb(0, 102, 255)
                    canvas.drawRect(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y), overlay)
                }
                else -> {}
            }
        }
        region?.let { outline ->
            val path = Path().apply {
                moveTo(outline[0].x, outline[0].y)
                for (i in 1 until outline.size) lineTo(outline[i].x, outline[i].y)
                close()
            }
            overlay.style = Paint.Style.STROKE
            overlay.strokeWidth = 1.5f * density / scale
            overlay.color = android.graphics.Color.rgb(198, 40, 40)
            overlay.pathEffect = DashPathEffect(floatArrayOf(10f * density / scale, 6f * density / scale), 0f)
            canvas.drawPath(path, overlay)
            overlay.pathEffect = null
        }
        Selection.bounds(selected)?.let { box ->
            val dragging = moving || grip >= 0 || pinchIds != null
            if (lifted.isNotEmpty()) drawDragged(canvas)
            val blue = android.graphics.Color.rgb(21, 101, 192)
            overlay.style = Paint.Style.STROKE
            overlay.strokeWidth = px(1.5f)
            overlay.color = blue
            val f = frame(box)
            canvas.save()
            if (dragging) {
                canvas.translate(pivotX + moveX, pivotY + moveY)
                canvas.rotate(turn)
                canvas.translate(-pivotX, -pivotY)
                f.set(
                    pivotX + (f.left - pivotX) * stretchX, pivotY + (f.top - pivotY) * stretchY,
                    pivotX + (f.right - pivotX) * stretchX, pivotY + (f.bottom - pivotY) * stretchY,
                )
            }
            canvas.drawRect(f, overlay)
            canvas.restore()
            if (special == Special.LASSO && !dragging) {
                val at = handles(box)
                val (kx, ky) = at[8]
                canvas.drawLine(kx, if (ky < f.top) f.top else f.bottom, kx, ky, overlay)
                at.forEachIndexed { i, (x, y) ->
                    if (!shows(i, box)) return@forEachIndexed
                    val r = px(if (i == 8) 10f else if (i < 4) 8f else 6f)
                    overlay.style = Paint.Style.FILL
                    overlay.color = android.graphics.Color.WHITE
                    canvas.drawCircle(x, y, r, overlay)
                    overlay.style = Paint.Style.STROKE
                    overlay.strokeWidth = px(2f)
                    overlay.color = blue
                    canvas.drawCircle(x, y, r, overlay)
                    // the turning knob carries an arrow round it
                    if (i == 8) canvas.drawArc(x - r / 2, y - r / 2, x + r / 2, y + r / 2, -60f, 290f, false, overlay)
                }
            }
        }
        if (curtain > 0f) {
            overlay.style = Paint.Style.FILL
            overlay.color = android.graphics.Color.rgb(55, 65, 81)
            canvas.drawRect(curtainRect(extent()), overlay)
        }
        canvas.restore()
        val wiping = lastRaw
        if (eraseSession != null && handRadius == 0f && wiping != null) {
            overlay.style = Paint.Style.STROKE
            overlay.strokeWidth = 1.5f * density
            overlay.color = android.graphics.Color.GRAY
            canvas.drawCircle(wiping.x * scale + offX, wiping.y * scale + offY, eraserSize * density, overlay)
        }
        if (handRadius > 0f && handMoved && wiping != null) {
            overlay.style = Paint.Style.STROKE
            overlay.strokeWidth = 2f * density
            overlay.color = android.graphics.Color.GRAY
            canvas.drawCircle(wiping.x * scale + offX, wiping.y * scale + offY, handRadius, overlay)
        }
        spot?.let {
            val x = it.x * scale + offX
            val y = it.y * scale + offY
            val r = 110f * density
            // a very wide ring leaves a clear circle in the middle
            val ring = (width + height).toFloat()
            overlay.style = Paint.Style.STROKE
            overlay.strokeWidth = ring * 2
            overlay.color = android.graphics.Color.argb(190, 0, 0, 0)
            canvas.drawCircle(x, y, r + ring, overlay)
        }
        if (fading.isNotEmpty()) postInvalidateOnAnimation()
    }

    private fun point(e: MotionEvent, index: Int, history: Int = -1): Point {
        val x = if (history < 0) e.getX(index) else e.getHistoricalX(index, history)
        val y = if (history < 0) e.getY(index) else e.getHistoricalY(index, history)
        val pressure = if (history < 0) e.getPressure(index) else e.getHistoricalPressure(index, history)
        val tilt = e.getAxisValue(MotionEvent.AXIS_TILT, index) / (PI.toFloat() / 2)
        return Point(
            (x - offX) / scale, (y - offY) / scale,
            if (penIsFinger) 0.5f
            else pressure.coerceIn(0f, 1f),
            tilt.coerceIn(0f, 1f),
        )
    }

    private val onScreenAt = IntArray(2)

    private fun underCircle(x: Float, y: Float): Boolean {
        getLocationInWindow(onScreenAt)
        return Guard.zones.covers(x + onScreenAt[0], y + onScreenAt[1])
    }

    private fun startPen(e: MotionEvent, index: Int) {
        // rubbing out and choosing still work beside the circle; only writing is shut out
        val rubs = erasing || e.getToolType(index) == MotionEvent.TOOL_TYPE_ERASER ||
            e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY != 0
        val writes = special == Special.NONE || special == Special.SHAPE || special == Special.TEMP_INK
        if (!rubs && writes && underCircle(e.getX(index), e.getY(index))) return
        removeCallbacks(tidyTask)
        enterNeighbor(e, index)
        holdAnchor = null
        holdAt = SystemClock.uptimeMillis()
        holdStart = e.eventTime
        moveStart = 0L
        val current = page ?: return
        penId = e.getPointerId(index)
        // a finger too: batched touches are re-timed to the screen and overshoot the turns of small letters
        requestUnbufferedDispatch(e)
        val type = e.getToolType(index)
        penIsFinger = type == MotionEvent.TOOL_TYPE_FINGER
        gesture = false
        endPinch(false)
        // the pen may land right after a pinch: make sure the picture matches the view
        if (cacheDirty) renderCache()
        invalidate()
        livePoints.clear()
        lastRaw = null
        gesturePoints.clear()
        gestureSpecial = Special.NONE
        val buttonErase = type == MotionEvent.TOOL_TYPE_ERASER ||
            e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY != 0
        if (erasing && eraseArea && !buttonErase) {
            gestureSpecial = Special.ERASE_AREA
        } else if (erasing || buttonErase) {
            eraseSession = EraseSession(current, partialErase, false, eraseFilter)
        } else if (special != Special.NONE) {
            gestureSpecial = special
            if (special == Special.STYLE) styleSession = StyleSession(current, styleColor, styleWidth)
            val p = point(e, index)
            val box = Selection.bounds(selected)
            resetDrag()
            if (special == Special.LASSO && box != null) {
                grip = gripAt(p, box)
                moving = grip < 0 && frame(box).contains(p.x, p.y)
                if (grip >= 0) {
                    gripX = p.x
                    gripY = p.y
                    // a handle stretches away from the one facing it; turning is about the middle
                    pivotX = when (grip) { 0, 3, 4 -> box.right; 1, 2, 6 -> box.left; else -> box.centerX }
                    pivotY = when (grip) { 0, 1, 5 -> box.bottom; 2, 3, 7 -> box.top; else -> box.centerY }
                }
            }
            if (special == Special.LASSO && !moving && grip < 0) clearSelection()
        } else {
            liveTool = tool
            rawBefore = null
            lastRaw = null
        }
        addSample(point(e, index), e.eventTime)
    }

    private fun addSample(p: Point, time: Long) {
        val session = eraseSession
        if (session != null) {
            // step along the drag so a fast movement does not jump over strokes
            val radius = (if (handRadius > 0f) handRadius else eraserSize * resources.displayMetrics.density) / scale
            val from = lastRaw ?: p
            val steps = (hypot(p.x - from.x, p.y - from.y) / radius).toInt() + 1
            for (i in 1..steps) {
                val t = i.toFloat() / steps
                if (session.erase(from.x + (p.x - from.x) * t, from.y + (p.y - from.y) * t, radius)) {
                    version++
                }
            }
        } else if (gestureSpecial != Special.NONE) {
            gesturePoints.add(p)
            if (styleSession?.touch(lastRaw ?: p, p, 10f * resources.displayMetrics.density / scale) == true) version++
            if (gestureSpecial == Special.SPOTLIGHT) spot = p
            if (moving) { moveX = p.x - gesturePoints[0].x; moveY = p.y - gesturePoints[0].y }
            if (moving && canDragOut && lifted.isNotEmpty()) carry()
            if (grip >= 0) Selection.bounds(selected)?.let { dragGrip(p, it) }
            if ((moving || grip >= 0) && gesturePoints.size > 1 && hypot(p.x - gesturePoints[0].x, p.y - gesturePoints[0].y) > px(3f)) lift()
        } else {
            // exactly what the pen did: nothing is smoothed, guessed or added
            livePoints.add(p)
            val anchor = holdAnchor
            if (anchor == null || hypot(p.x - anchor.x, p.y - anchor.y) * scale > 8f) {
                // resting the pen before scratching must not count against its speed
                if (anchor != null && moveStart == 0L) moveStart = lastTime
                holdAnchor = p
                holdAt = time
            }
        }
        lastRaw = p
        lastTime = time
    }

    private fun region(y: Float) = when {
        y > pageH + gap / 2 && nextInfo != null -> 1
        y < -gap / 2 && prevInfo != null -> -1
        else -> 0
    }

    private fun boundary(from: Int, to: Int): Float = if (to > from) {
        if (from == 0) pageH + gap / 2 else -gap / 2
    } else {
        if (from == 0) -gap / 2 else pageH + gap / 2
    }

    /** A line that runs from one page into the next is cut at the edge: each page keeps its own part. */
    private fun splitAtPages(pts: List<Point>): List<Pair<Int, List<Point>>> {
        if (infinite || pts.none { region(it.y) != 0 }) return listOf(0 to pts)
        val out = ArrayList<Pair<Int, List<Point>>>()
        var current = region(pts[0].y)
        var run = ArrayList<Point>().apply { add(pts[0]) }
        for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val b = pts[i]
            var r = region(b.y)
            while (current != r) {
                val step = if (r > current) current + 1 else current - 1
                val y = boundary(current, step)
                val t = if (b.y == a.y) 0f else ((y - a.y) / (b.y - a.y)).coerceIn(0f, 1f)
                val c = Point(a.x + (b.x - a.x) * t, y, a.pressure + (b.pressure - a.pressure) * t, a.tilt)
                run.add(c)
                out.add(current to run)
                run = ArrayList<Point>().apply { add(c) }
                current = step
            }
            run.add(b)
        }
        out.add(current to run)
        return out.filter { it.second.size >= 2 || out.size == 1 }
    }

    /** The last stroke ran into a neighbouring page, so that page must be drawn again too. */
    private var crossedPages = false

    /** The stroke just finished was straightened into a shape. */
    private var shaped = false

    private fun strokeChange(page: Page): Change {
        var pts = shown().toList()
        if (levelHighlighter && liveTool == Tool.HIGHLIGHTER) pts = Shapes.level(pts)
        shaped = false
        if (shapeFix > 0 && liveTool != Tool.HIGHLIGHTER && liveTool != Tool.TEXT && pts.size >= 6) {
            val size = maxOf(pts.maxOf { it.x } - pts.minOf { it.x }, pts.maxOf { it.y } - pts.minOf { it.y })
            val held = SystemClock.uptimeMillis() - holdAt >= 450
            // resting the pen asks for a shape, so a rougher drawing is accepted than when every drawing is read
            if ((shapeFix == 1 && held && size * scale >= 90f * resources.displayMetrics.density) || (shapeFix == 2 && size >= 60f)) {
                val found = Shapes.recognize(pts, lineRatio = 0.9f, open = shapeFix == 1, tolerance = if (shapeFix == 1) 0.065f else 0.05f)
                if (found !== pts) {
                    val corners = page.strokes().filter { it.tool != Tool.HIGHLIGHTER && !it.isBox && it.points.size <= 11 }
                        .flatMap { it.points }
                    pts = ShapeMore.join(found, corners, 16f * resources.displayMetrics.density / scale)
                    shaped = true
                }
            }
        }
        var style = liveStyle
        if (!shaped && nibbed) {
            pts = NibPrefs.shape(pts, penWidth)
            style = LINE_SHAPED
        }
        val parts = splitAtPages(pts)
        val placeable = parts.size > 1 && parts.all { (dir, _) ->
            dir == 0 || (if (dir > 0) nextInfo else prevInfo)?.let { nbCache[nbKey(it)] } != null
        }
        val mine = ArrayList<Stroke>()
        if (!placeable) {
            val id = page.newId()
            mine.add(Stroke(id, id, liveTool, color, penWidth, pts, style = style))
            return Change(emptyList(), mine)
        }
        crossedPages = true
        for ((dir, run) in parts) {
            if (dir == 0) {
                val id = page.newId()
                mine.add(Stroke(id, id, liveTool, color, penWidth, run, style = style))
                continue
            }
            val target = (if (dir > 0) nextInfo else prevInfo)!!
            val nb = nbCache[nbKey(target)]!!
            val dy = if (dir > 0) -(pageH + gap) else PAGE_W * target.aspect + gap
            val sid = nb.page.newId()
            val ch = Change(emptyList(), listOf(Stroke(sid, sid, liveTool, color, penWidth, run.map { it.copy(y = it.y + dy) }, style = style)))
            nb.page.commit(ch)
            val j = Journal(library.journalFile(notebook, target.id))
            io.execute { runCatching { j.append(Op.Commit(ch)) } }
        }
        return Change(emptyList(), mine)
    }

    private fun finishPen(cancelled: Boolean) {
        // a palm coming down right after writing with a finger-type pen must not count as a wipe either
        if (!cancelled && penIsFinger && handRadius == 0f && eraseSession == null) penLiftedAt = lastTime
        val current = page
        val session = eraseSession
        var appended: Stroke? = null
        crossedPages = false
        val missed = !cancelled && handRadius == 0f && session != null && session.result().isEmpty
        val erased = !cancelled && handRadius == 0f &&
            (session != null && !session.result().isEmpty || gestureSpecial == Special.ERASE_AREA)
        // a short pen tap on a hidden answer reveals it instead of leaving a dot
        val start = livePoints.firstOrNull()
        if (!cancelled && session == null && gestureSpecial == Special.NONE && start != null &&
            livePoints.all { hypot(it.x - start.x, it.y - start.y) < 6f } &&
            toggleCover(start.x, start.y, hideAgain = false)
        ) livePoints.clear()
        var droppedOut = false
        val drop = onDropOut
        val last = lastRaw
        if (!cancelled && moving && drop != null && last != null) {
            val x = last.x * scale + offX
            if (x < 0f || x > width) {
                val here = IntArray(2)
                getLocationOnScreen(here)
                val sx = here[0] + x
                val sy = here[1] + last.y * scale + offY
                resetDrag()
                // the pen is up: the transfer may change the page now
                penId = -1
                droppedOut = true
                drop(sx, sy)
                refresh()
            }
        }
        if (!droppedOut && !cancelled && current != null && gestureSpecial != Special.NONE) finishSpecial(current)
        if (!cancelled && current != null && gestureSpecial == Special.NONE) {
            val change = if (session != null) {
                session.result()
            } else if (livePoints.isNotEmpty()) {
                // end exactly where the pen lifted
                lastRaw?.let { if (it != livePoints.last()) livePoints.add(it) }
                val scratched = if (scribbleErases && moveStart > 0L && liveTool != Tool.HIGHLIGHTER && Scribble.isScribble(
                        livePoints, durationMs = holdAt - moveStart, dpPerUnit = scale / resources.displayMetrics.density,
                        minSize = 16f / zoom, level = scribbleLevel,
                    )) {
                    Scribble.covered(current.strokes(), livePoints, liveTool)
                } else emptyList()
                if (scratched.isNotEmpty()) Change(scratched, emptyList())
                else {
                    strokeChange(current)
                }
            } else null
            if (change != null && !change.isEmpty) {
                current.commit(change)
                save(Op.Commit(change))
                if (session != null) clearSelection()
                else appended = change.added.singleOrNull()
            }
        }
        penId = -1
        handRadius = 0f
        gestureSpecial = Special.NONE
        gesturePoints.clear()
        resetDrag()
        spot = null
        // the part erased since the last frame, drawn once the eraser is gone
        val rubbed = if (cancelled) null else session?.takeDirty()
        styleSession = null
        eraseSession = null
        livePoints.clear()
        holdAnchor = null
        if (pendingBg) { pendingBg = false; cacheDirty = true }
        val added = appended
        if (added != null && NibPrefs.beautify && !shaped && added.tool != Tool.HIGHLIGHTER) {
            if (untidiedPage !== current) { untidied.clear(); untidiedPage = current }
            untidied.add(added.id)
        }
        // an eraser or a cancelled touch must not leave earlier writing waiting for ever
        if (untidied.isNotEmpty()) postDelayed(tidyTask, 1500)
        if (erased) onErased()
        if (missed) onEraseMiss()
        val upToDate = session != null && !cancelled && !cacheDirty
        if (upToDate) rubbed?.let(::repaint)
        if (upToDate || (added != null && !crossedPages && drawOnCache(added))) {
            version++
            page?.let { onHistory(it.canUndo, it.canRedo) }
            invalidate()
        } else refresh()
    }

    /**
     * Adds one new stroke to the cached picture instead of redrawing thousands.
     * One that goes behind the ink or under a cover has its own area drawn again.
     */
    private fun drawOnCache(s: Stroke): Boolean {
        val bitmap = cache ?: return false
        if (cacheDirty) return false
        if (s.tool == Tool.HIGHLIGHTER || s.isBox || page?.strokes()?.any { it.tool == Tool.COVER } != false) {
            repaint(s.reach)
            return true
        }
        val canvas = Canvas(bitmap)
        canvas.concat(cacheMatrix)
        renderer.stroke(canvas, s.tool, s.color, s.width, s.points, s.style)
        return true
    }

    /** Reads the pages again after their files were changed from outside this view. */
    /** Draws everything again after the look of a pen was changed. */
    fun restyle() = refresh()

    fun reload() {
        if (busy) finishPen(cancelled = true)
        nbCache.clear()
        Preload.ready.clear()
        clearSelection()
        page = runCatching { journal.load() }.getOrNull() ?: page
        loadAhead()
        refresh()
    }

    /** Removes everything on the page except pasted pictures; one undo brings it back. */
    fun clearPage() {
        val current = page ?: return
        clearSelection()
        insert(Change(current.strokes().filter { it.tool != Tool.IMAGE }, emptyList()))
    }

    /** Copies the rectangle (PDF, pictures and writing) into an image. The page is not changed. */
    private fun snip(a: Point, b: Point) {
        fun cx(v: Float) = if (infinite) v else v.coerceIn(0f, PAGE_W)
        fun cy(v: Float) = if (infinite) v else v.coerceIn(0f, pageH)
        val left = cx(minOf(a.x, b.x))
        val right = cx(maxOf(a.x, b.x))
        val top = cy(minOf(a.y, b.y))
        val bottom = cy(maxOf(a.y, b.y))
        if (right - left < 20f || bottom - top < 20f) return
        val k = minOf(3f, 2400f / maxOf(right - left, bottom - top))
        val w = ((right - left) * k).toInt()
        val h = ((bottom - top) * k).toInt()
        val strokes = page?.strokes() ?: return
        val shown = HashSet(revealed)
        work.execute {
            val result = runCatching {
                // render the PDF part again at full sharpness instead of enlarging pixels
                val pdf = if (info.pdfPage >= 0) Pdf.region(library, notebook, info, w, h, k, -left * k, -top * k) else null
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                val matrix = Matrix().apply { setScale(k, k); postTranslate(-left * k, -top * k) }
                canvas.concat(matrix)
                Renderer().apply { images = Pdf.images(library, notebook); view = RectF(left, top, right, bottom) }
                    .page(canvas, info, null, strokes, shown, detail = pdf, detailMatrix = matrix)
                bitmap
            }
            post { result.onSuccess { onSnip(it) }.onFailure { toast(L("تعذر القص: ${it.message}", "Could not cut: ${it.message}")) } }
        }
    }

    private fun finishSpecial(current: Page) {
        val points = gesturePoints.toList()
        if (points.isEmpty()) return
        when (gestureSpecial) {
            Special.LASSO -> if (moving || grip >= 0) applyDrag() else {
                val region = if (lassoBox) {
                    val a = points.first()
                    val b = points.last()
                    val l = minOf(a.x, b.x); val r = maxOf(a.x, b.x); val t = minOf(a.y, b.y); val d = maxOf(a.y, b.y)
                    listOf(a.copy(x = l, y = t), a.copy(x = r, y = t), a.copy(x = r, y = d), a.copy(x = l, y = d))
                } else points
                selected = Selection.pick(current.strokes(), region, 12f * resources.displayMetrics.density / scale, pickTouched, pickKind)
                onSelection(selected.isNotEmpty())
                val wide = region.isNotEmpty() && region.maxOf { it.x } - region.minOf { it.x } > 12f &&
                    region.maxOf { it.y } - region.minOf { it.y } > 12f
                this.region = if (region.size >= 3 && wide) Selection.simplify(region) else null
                onRegion(this.region != null)
                val tapped = points.all { hypot(it.x - points[0].x, it.y - points[0].y) * scale < 10f * resources.displayMetrics.density }
                if (tapped && selected.isEmpty()) post { onSelectionDone() }
            }
            Special.SHAPE -> {
                val dashed = Shapes.hidden(shape, points)
                val added = (Shapes.build(shape, points) + dashed).map {
                    val id = current.newId()
                    Stroke(id, id, if (shape == Shape.COVER) Tool.COVER else Tool.BALLPOINT, color, penWidth, it,
                        style = if (it in dashed) LINE_DASHED else lineStyle)
                }
                val change = Change(emptyList(), added)
                if (!change.isEmpty) { current.commit(change); save(Op.Commit(change)) }
            }
            Special.LASER -> if (laserTrail) fading.add(Fading(
                points, laserColor, laserWidth(), true, SystemClock.uptimeMillis(), (laserSeconds * 1000).toLong(),
            ))
            Special.TEMP_INK -> fading.add(Fading(points, color, penWidth, false, SystemClock.uptimeMillis(), 4000))
            Special.ERASE_AREA -> {
                val gone = Selection.lasso(current.strokes().filter { eraseFilter.allows(it) }, points)
                val change = Change(gone, emptyList())
                if (change.isEmpty) onEraseMiss() else { current.commit(change); save(Op.Commit(change)) }
            }
            Special.SNIP -> snip(points.first(), points.last())
            Special.STYLE -> styleSession?.result()?.takeIf { !it.isEmpty }?.let { change ->
                page?.commit(change)
                save(Op.Commit(change))
            }
            Special.TO_TEXT -> toTyped(points)
            else -> {}
        }
    }

    private fun trackFingers(e: MotionEvent, skip: Int) {
        var n = 0
        var x = 0f
        var y = 0f
        for (i in 0 until e.pointerCount) if (i != skip) { x += e.getX(i); y += e.getY(i); n++ }
        if (n == 0) return
        x /= n; y /= n
        var s = 0f
        for (i in 0 until e.pointerCount) if (i != skip) s += hypot(e.getX(i) - x, e.getY(i) - y)
        s /= n
        // only move when the finger count is unchanged, to avoid jumps
        if (n == fingers) {
            travelled += hypot(x - focusX, y - focusY) + kotlin.math.abs(s - span)
            if (n >= 3) { swipeX += x - focusX; swipeY += y - focusY }
            // three fingers that mean a gesture must not drag the page along (nor must the two left while lifting)
            val most = maxOf(n, maxFingers)
            val swiping = gestures[Gesture.TURN] == most || gestures[Gesture.BAR] == most
            if (swiping || held) { focusX = x; focusY = y; span = s; return }
            if (lock == 2) { fingers = n; focusX = x; focusY = y; span = s; return }
            val d = resources.displayMetrics.density
            val meant = !sense || n < 2 || twoFingers.feed(x / d, y / d, s * 2f / d)
            val newZoom = if (meant && lock == 0 && n > 1 && span > 0f && s > 0f) (zoom * s / span).coerceIn(minZoom, MAX_ZOOM) else zoom
            val k = newZoom / zoom
            offX = x - (focusX - offX) * k
            offY = y - (focusY - offY) * k
            if (newZoom != zoom) { onZoom(newZoom); pinched = true }
            zoom = newZoom
            clampOffset()
        }
        else {
            twoFingers.reset()
            if (n > 1) twoFingers.feed(x / resources.displayMetrics.density, y / resources.displayMetrics.density, s * 2f / resources.displayMetrics.density)
        }
        if (n != fingers) {
            removeCallbacks(holdTask)
            if (n == gestures[Gesture.ERASER] && maxFingers <= n && special != Special.TYPE) postDelayed(holdTask, 500)
        }
        fingers = n
        maxFingers = maxOf(maxFingers, n)
        focusX = x; focusY = y; span = s
        invalidate()
    }

    private fun clampOffset() {
        if (infinite) return
        // a page smaller than the screen stays centred
        val w = PAGE_W * scale
        val h = pageH * scale
        offX = if (w <= width) (width - w) / 2 else offX.coerceIn(width - w, 0f)
        val s = scale
        val up = prevInfo?.let { (PAGE_W * it.aspect + gap) * s } ?: 0f
        val down = nextInfo?.let { (PAGE_W * it.aspect + gap) * s } ?: 0f
        offY = if (h <= height) {
            val c = (height - h) / 2
            offY.coerceIn(c - down, c + up)
        } else offY.coerceIn(height - h - down, up)
    }

    /** The wide end often shows its width only after it has settled: take the stroke over to it then. */
    private fun lookAgain(e: MotionEvent, i: Int) {
        tipLooks++
        tipPeak = maxOf(tipPeak, widestOf(e, i, resources.displayMetrics.density, tipMeasure))
        val tip = tipFor(tipPeak, tipThin, tipThick)
        if (tip < 0 || tip == tipNow) return
        tipNow = tip
        val written = livePoints.toList()
        if (eraseSession != null || styleSession != null) cacheDirty = true
        finishPen(cancelled = true)
        onTip(tip)
        startPen(e, i)
        if (eraseSession == null && gestureSpecial == Special.NONE && written.isNotEmpty()) {
            livePoints.clear()
            livePoints.addAll(written)
        }
    }

    /** The line under way is long enough, in time or distance, not to be the start of a pinch. */
    private fun travelled(e: MotionEvent): Boolean {
        val first = livePoints.firstOrNull() ?: return false
        val last = livePoints.last()
        return e.eventTime - holdStart > 180 ||
            hypot(last.x - first.x, last.y - first.y) * scale > 16f * resources.displayMetrics.density
    }

    /** No hand moves a pen this far in a couple of frames. */
    private fun jumped(p: Point, time: Long): Boolean {
        val from = lastRaw ?: return false
        return eraseSession == null && gestureSpecial == Special.NONE && time - lastTime < 25 &&
            hypot(p.x - from.x, p.y - from.y) * scale > 140f * resources.displayMetrics.density
    }

    private fun isStylus(e: MotionEvent, i: Int) =
        e.getToolType(i) == MotionEvent.TOOL_TYPE_STYLUS || e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val away = onTapAway
        if (away != null) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { tapX = e.x; tapY = e.y; tapStill = true }
            else if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN ||
                hypot(e.x - tapX, e.y - tapY) > 10f * resources.displayMetrics.density
            ) tapStill = false
            if (e.actionMasked == MotionEvent.ACTION_UP && tapStill && e.eventTime - e.downTime < 250) {
                // the tap only closes: it leaves no dot behind
                val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                touched(cancel)
                cancel.recycle()
                post(away)
                return true
            }
        }
        val used = touched(e)
        if (busy) Guard.wrote()
        return used
    }

    /** When set, a short tap calls this instead of writing. */
    var onTapAway: (() -> Unit)? = null
    private var tapX = 0f
    private var tapY = 0f
    private var tapStill = false

    private fun touched(e: MotionEvent): Boolean {
        if (page == null || (placeholder != null && page === placeholder)) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) stopFling()
            return true
        }
        val index = e.actionIndex
        if (replay != null) {
            if (e.actionMasked == MotionEvent.ACTION_UP) stopReplay()
            return true
        }
        tracker?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                    stopFling()
                    tracker?.recycle()
                    tracker = VelocityTracker.obtain()
                    if (busy) finishPen(cancelled = true)
                    gesture = false
                    fingers = 0
                    maxFingers = 0
                    pinched = false
                    travelled = 0f
                    swipeX = 0f; swipeY = 0f; held = false
                    removeCallbacks(holdTask)
                    gestureStart = e.eventTime
                }
                if (special == Special.TYPE) {
                    // while typing, fingers and pen only move the page or choose the spot
                    if (!gesture) { if (!cacheValid) renderCache(); gesture = true }
                    trackFingers(e, -1)
                    return true
                }
                val tip = if (tipsOn && !busy && !gesture && e.pointerCount == 1 && !isStylus(e, index)) {
                    tipPeak = contactOf(e, index, resources.displayMetrics.density, tipMeasure)
                    tipFor(tipPeak, tipThin, tipThick)
                } else -1
                tipNow = tip
                tipLooks = 0
                if (tip >= 0) {
                    onTip(tip)
                    requestUnbufferedDispatch(e)
                    startPen(e, index)
                } else if (busy && penIsFinger && !isStylus(e, index) && handRadius == 0f &&
                    (travelled(e) || e.getTouchMajor(index) / resources.displayMetrics.density >= handSize)
                ) {
                    // the side of the hand touching while a line is being written must not cancel it
                } else if (handRadius > 0f && !handMoved && !isStylus(e, index) && fingerDraws &&
                    e.getTouchMajor(index) / resources.displayMetrics.density < handSize
                ) {
                    // the hand rested first and the pen came after it: write with the pen
                    finishPen(cancelled = true)
                    startPen(e, index)
                } else if (handRadius > 0f && !isStylus(e, index)) {
                    // more knuckles touching: keep wiping with the first one
                } else if (isHand(e, index) && !busy) {
                    startHand(e, index)
                } else if (isStylus(e, index)) {
                    // the pen always wins over a resting palm
                    if (busy) finishPen(cancelled = true)
                    requestUnbufferedDispatch(e)
                    startPen(e, index)
                } else if (!busy && e.pointerCount == 1 && (fingerDraws || onSelectionAt(e.getX(index), e.getY(index)))) {
                    // the selection is dragged by a finger even when fingers do not write
                    gesture = false
                    startPen(e, index)
                } else if (e.pointerCount == 2 && (!busy || penIsFinger) && !pinched && travelled < px(12f) * scale &&
                    (onSelectionAt(e.getX(0), e.getY(0)) || onSelectionAt((e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2))
                ) {
                    if (busy) finishPen(cancelled = true)
                    gesture = false
                    startPinch(e)
                } else if (pinchIds != null) {
                    // another finger while resizing: nothing changes
                } else if (!busy || penIsFinger) {
                    if (busy) finishPen(cancelled = true)
                    if (!gesture) { if (!cacheValid) renderCache(); gesture = true }
                    trackFingers(e, -1)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (pinchIds != null && !busy) {
                    movePinch(e)
                } else if (busy) {
                    val i = e.findPointerIndex(penId)
                    if (i >= 0 && handRadius > 0f && !handMoved) {
                        // nothing is erased until the hand really wipes
                        handMoved = hypot(e.getX(i) - handX, e.getY(i) - handY) > 20f * resources.displayMetrics.density
                    }
                    if (i >= 0 && handRadius == 0f && tipNow >= 0 && tipLooks < TIP_LOOKS) lookAgain(e, i)
                    if (i >= 0 && (handRadius == 0f || handMoved)) {
                        for (h in 0 until e.historySize) {
                            if (jumped(point(e, i, h), e.getHistoricalEventTime(h))) break
                            addSample(point(e, i, h), e.getHistoricalEventTime(h))
                        }
                        // only a touch that starts at the circle is shut out; a touch that leaps across
                        // the screen is another contact, so the line ends where it was
                        if (jumped(point(e, i), e.eventTime)) finishPen(cancelled = false)
                        else addSample(point(e, i), e.eventTime)
                        invalidate()
                    }
                } else if (gesture && special != Special.TYPE && e.pointerCount == 1 && maxFingers == 1 && isHand(e, 0)) {
                    // the contact grows after the first touch
                    startHand(e, 0)
                } else if (gesture) {
                    trackFingers(e, -1)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (pinchIds?.contains(e.getPointerId(index)) == true) {
                    endPinch(e.flags and MotionEvent.FLAG_CANCELED == 0)
                } else if (busy && e.getPointerId(index) == penId) {
                    // FLAG_CANCELED: the system decided this touch was a palm
                    if (isStylus(e, index)) penLiftedAt = e.eventTime
                    finishPen(cancelled = e.flags and MotionEvent.FLAG_CANCELED != 0)
                } else if (gesture && e.actionMasked == MotionEvent.ACTION_POINTER_UP) {
                    trackFingers(e, index)
                }
                if (e.actionMasked == MotionEvent.ACTION_UP && gesture) {
                    gesture = false
                    maybeSwitch()
                    removeCallbacks(holdTask)
                    reportView()
                    val d = resources.displayMetrics.density
                    val meant = if (held || special == Special.TYPE) null
                        else Gesture.of(maxFingers, e.eventTime - gestureStart, travelled / d, swipeX / d, swipeY / d, gestures)
                    val tap = e.eventTime - gestureStart < 300 &&
                        travelled < 12f * resources.displayMetrics.density
                    movedRefresh()
                    if (tap && maxFingers == 1 && special == Special.TYPE) {
                        onTypeAt((e.x - offX) / scale, (e.y - offY) / scale)
                    } else if (tap && maxFingers == 1 && special == Special.STYLE) {
                        restyle(listOf(Point((e.x - offX) / scale, (e.y - offY) / scale)))
                    } else if (tap && maxFingers == 1) {
                        toggleCover((e.x - offX) / scale, (e.y - offY) / scale, hideAgain = true)
                    }
                    when (meant) {
                        Gesture.UNDO -> undo()
                        Gesture.REDO -> redo()
                        null -> {}
                        // after this touch is over, because turning the page changes what the view shows
                        else -> { val forward = if (meant == Gesture.TURN) swipeX > 0f else swipeY > 0f; post { onGesture(meant, forward) } }
                    }
                    if ((glide || !pinched) && !tap && !held && meant == null && penId == -1) tracker?.let {
                        it.computeCurrentVelocity(1000, 12000f)
                        fling(it.xVelocity * 1.6f, it.yVelocity * 1.6f)
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                endPinch(false)
                removeCallbacks(holdTask)
                gesture = false
                if (busy) finishPen(cancelled = true) else movedRefresh()
            }
        }
        return true
    }
}
