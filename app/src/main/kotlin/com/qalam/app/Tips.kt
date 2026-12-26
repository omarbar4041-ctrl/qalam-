package com.qalam.app

import android.content.Context
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.qalam.app.core.Tool
import kotlin.math.abs
import kotlin.math.ln

/**
 * A figure the screen reports about a touch. Devices differ in which one of them, if any,
 * tells the two ends of a pen apart: contact length, size, tool length, contact width or pressure.
 */
fun contactOf(e: MotionEvent, i: Int, density: Float, measure: Int): Float = when (measure) {
    1 -> e.getSize(i) * 1000f
    2 -> e.getToolMajor(i) / density
    3 -> e.getTouchMinor(i) / density
    4 -> e.getPressure(i) * 100f
    else -> e.getTouchMajor(i) / density
}

/** The widest the contact has been within this event: a touch is narrow as it lands and settles a moment later. */
fun widestOf(e: MotionEvent, i: Int, density: Float, measure: Int): Float {
    var most = contactOf(e, i, density, measure)
    for (h in 0 until e.historySize) {
        most = maxOf(most, when (measure) {
            1 -> e.getHistoricalSize(i, h) * 1000f
            2 -> e.getHistoricalToolMajor(i, h) / density
            3 -> e.getHistoricalTouchMinor(i, h) / density
            4 -> e.getHistoricalPressure(i, h) * 100f
            else -> e.getHistoricalTouchMajor(i, h) / density
        })
    }
    return most
}

private const val MEASURES = 5

/** How many movements after landing are read to tell the ends apart. */
const val TIP_LOOKS = 8

/**
 * Where the line between the two ends lies for one measure: the value that sorts most of the learning
 * touches rightly. Returns the two figures [tipFor] is to be given, and how many it then sorts rightly.
 */
private fun splitOf(thin: List<Float>, thick: List<Float>): Triple<Float, Float, Int> {
    val a = thin.sorted()[thin.size / 2]
    val b = thick.sorted()[thick.size / 2]
    if (a <= 0f || b <= 0f || abs(ln(b / a)) <= 0.05f) return Triple(a, b, 0)
    val all = (thin + thick).filter { it > 0f }.distinct().sorted()
    var best = Triple(a, b, thin.count { tipFor(it, a, b) == 0 } + thick.count { tipFor(it, a, b) == 1 })
    for (n in 0 until all.size - 1) {
        val line = kotlin.math.sqrt(all[n] * all[n + 1])
        // tipFor cuts half way (in proportion) between the two figures, so place the thin one opposite the thick
        val low = line * line / b
        if ((low < b) != (a < b)) continue
        val right = thin.count { tipFor(it, low, b) == 0 } + thick.count { tipFor(it, low, b) == 1 }
        if (right > best.third) best = Triple(low, b, right)
    }
    return best
}

/** Which end touched: 0 thin, 1 thick, -1 neither (far wider than the thick end, so a hand). */
fun tipFor(contact: Float, thin: Float, thick: Float): Int = when {
    contact <= 0f || contact > maxOf(thin, thick) * 2.2f -> -1
    abs(ln(contact / thin)) <= abs(ln(contact / thick)) -> 0
    else -> 1
}

/** What one end of the pen does. A null tool is the eraser. */
data class TipUse(val tool: Tool?, val color: Int)

class TipSettings(context: Context) {
    private val prefs = context.getSharedPreferences("qalam", Context.MODE_PRIVATE)
    var thin by mutableFloatStateOf(prefs.getFloat("tipThin", 0f))
        private set
    var thick by mutableFloatStateOf(prefs.getFloat("tipThick", 0f))
        private set
    var measure by mutableIntStateOf(prefs.getInt("tipMeasure", if (prefs.getBoolean("tipBySize", false)) 1 else 0))
        private set
    /** A button on the page that changes between the two ends, for screens that cannot tell them apart. */
    private var button by mutableStateOf(prefs.getBoolean("tipButton", false))
    var switchButton: Boolean
        get() = button
        set(value) { button = value; prefs.edit().putBoolean("tipButton", value).apply() }
    private var switched by mutableStateOf(prefs.getBoolean("tipsOn", false))
    var on: Boolean
        get() = switched && thin > 0f && thick > 0f
        set(value) { switched = value; prefs.edit().putBoolean("tipsOn", value).apply() }
    private val uses = mutableStateListOf(load(0, Tool.TEACHER, VIVID_RED), load(1, Tool.BALLPOINT, 0xFF0A5BD3.toInt()))

    private fun load(i: Int, tool: Tool, color: Int): TipUse {
        val name = prefs.getString("tipTool$i", tool.name)
        return TipUse(Tool.entries.firstOrNull { it.name == name }, prefs.getInt("tipColor$i", color))
    }

    fun use(i: Int) = uses[i]

    fun set(i: Int, use: TipUse) {
        uses[i] = use
        prefs.edit().putString("tipTool$i", use.tool?.name ?: "ERASER").putInt("tipColor$i", use.color).apply()
    }

    fun learn(thinSize: Float, thickSize: Float, by: Int) {
        measure = by
        prefs.edit().putInt("tipMeasure", by).apply()
        thin = thinSize
        thick = thickSize
        prefs.edit().putFloat("tipThin", thinSize).putFloat("tipThick", thickSize).apply()
        on = true
    }
}

private const val TOUCHES = 10

/** Teaches the two ends by touching with each a few times, then chooses what each one does. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TipsDialog(tips: TipSettings, close: () -> Unit) {
    val density = LocalContext.current.resources.displayMetrics.density
    // every touch is measured every way the screen offers
    val thinTouches = remember { mutableStateListOf<FloatArray>() }
    val thickTouches = remember { mutableStateListOf<FloatArray>() }
    var learning by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val widest = remember { FloatArray(MEASURES) }
    val moves = remember { IntArray(1) }

    fun median(values: List<Float>) = values.sorted()[values.size / 2]
    fun finished() {
        val results = (0 until MEASURES).map { m ->
            val thin = thinTouches.map { it[m] }
            val thick = thickTouches.map { it[m] }
            val split = splitOf(thin, thick)
            Triple(m, split.first to split.second, split.third)
        }
        val (measure, ends, right) = results.maxWith(compareBy<Triple<Int, Pair<Float, Float>, Int>> { it.third }
            .thenBy { if (it.third > 0) abs(ln(it.second.second / it.second.first)) else 0f })
        val numbers = results.joinToString(" | ") { L("${"%.1f".format(it.second.first)} و ${"%.1f".format(it.second.second)} (${it.third}/${TOUCHES * 2})", "${"%.1f".format(it.second.first)} and ${"%.1f".format(it.second.second)} (${it.third}/${TOUCHES * 2})") }
        learning = false
        if (right >= TOUCHES * 2 * 17 / 20) {
            tips.learn(ends.first, ends.second, measure)
            message = L("تم التعرف على السنّين: $right من ${TOUCHES * 2} لمسة اتفرقت صح.", "Two tips recognized: $right of ${TOUCHES * 2} touches were told apart correctly.")
        } else {
            tips.on = false
            message = L("شاشة الجهاز ده بتدّي نفس الأرقام للسنّين، فمفيش طريقة يتفرقوا بيها لوحدهم. ") +
                L("استخدم «زر التبديل السريع» تحت: ضغطة واحدة تنقلك من قلم السنّ للتاني.\n$numbers", "Use the «quick switch button» below: one press moves you from one tip's pen to the other.\n$numbers")
        }
    }
    fun touched(values: FloatArray) {
        if (thinTouches.size < TOUCHES) thinTouches.add(values) else thickTouches.add(values)
        if (thickTouches.size == TOUCHES) finished()
    }

    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text(L("تم")) } },
        title = { Text(L("القلم ذو السنّين")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState(), enabled = !learning), Arrangement.spacedBy(10.dp)) {
                if (learning) {
                    val thinStep = thinTouches.size < TOUCHES
                    val done = if (thinStep) thinTouches.size else thickTouches.size
                    Text(L("اكتب شرطة صغيرة في المربع بالسنّ ${if (thinStep) "الرفيع" else "الغليظ"} كما تكتب عادة ($done من $TOUCHES)", "Write a small dash in the box with the ${if (thinStep) "thin" else "thick"} tip as you normally write ($done of $TOUCHES)"))
                    Box(
                        Modifier.fillMaxWidth().height(220.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                            .pointerInteropFilter { e ->
                                if (e.actionMasked == MotionEvent.ACTION_DOWN) { widest.fill(0f); moves[0] = 0 }
                                if (e.actionMasked == MotionEvent.ACTION_DOWN) for (m in 0 until MEASURES) widest[m] = contactOf(e, 0, density, m)
                                else if (e.actionMasked == MotionEvent.ACTION_MOVE && moves[0]++ < TIP_LOOKS)
                                    for (m in 0 until MEASURES) widest[m] = maxOf(widest[m], widestOf(e, 0, density, m))
                                if (e.actionMasked == MotionEvent.ACTION_UP) touched(widest.copyOf())
                                true
                            },
                    )
                } else {
                    Button(onClick = { thinTouches.clear(); thickTouches.clear(); message = null; learning = true }) {
                        Text(if (tips.thin > 0f) L("أعد تعريف السنّين") else L("ابدأ تعريف السنّين"))
                    }
                    message?.let { Text(it) }
                    if (tips.thin > 0f) SwitchRow(L("تشغيل (كل لمسة بإصبع واحد تكتب، وإصبعان للتحريك)"), tips.on) { tips.on = it }
                    SwitchRow(L("زر التبديل السريع على الصفحة"), tips.switchButton) { tips.switchButton = it }
                    if (tips.thin > 0f || tips.switchButton) {
                        listOf(L("السنّ الرفيع"), L("السنّ الغليظ")).forEachIndexed { i, name -> TipChoice(name, tips.use(i)) { tips.set(i, it) } }
                    }
                }
            }
        },
    )
}

@Composable
private fun TipChoice(name: String, use: TipUse, choose: (TipUse) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(name, style = MaterialTheme.typography.titleSmall)
    listOf(Tool.TEACHER to L("قلم سائل"), Tool.BALLPOINT to L("جاف"), Tool.HIGHLIGHTER to L("هايلايتر"), null to L("ممحاة"))
        .chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (tool, label) ->
                    FilterChip(use.tool == tool, { choose(use.copy(tool = tool)) }, { Text(label) })
                }
            }
        }
    if (use.tool != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(VIVID_RED, 0xFF0A5BD3.toInt(), 0xFF1A1A1A.toInt(), 0xFF1E8E3E.toInt(), 0xFFF5B400.toInt()).forEach { c ->
            Box(Modifier.size(32.dp).background(Color(c), CircleShape)
                .border(if (use.color == c) 3.dp else 1.dp, if (use.color == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                .clickable { choose(use.copy(color = c)) })
        }
    }
}

/** A round button that can be left anywhere; each press changes to the other end's tool. */
@Composable
fun TipSwitch(color: Color, label: String, press: () -> Unit) = Box(Modifier.fillMaxSize()) {
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    val pressed by rememberUpdatedState(press)
    Box(
        Modifier.align(Alignment.CenterStart).padding(10.dp)
            .absoluteOffset { androidx.compose.ui.unit.IntOffset(x.toInt(), y.toInt()) }
            .size(54.dp).background(color, CircleShape).border(3.dp, Color.White, CircleShape)
            .pointerInput(Unit) { detectTapGestures { pressed() } }
            .pointerInput(Unit) { detectDragGestures { c, d -> c.consume(); x += d.x; y += d.y } },
        Alignment.Center,
    ) { Text(label, color = if (color.red + color.green > 1.4f) Color.Black else Color.White, style = MaterialTheme.typography.labelSmall) }
}
