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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.qalam.app.core.Tool
import kotlin.math.abs
import kotlin.math.ln

/**
 * How wide a touch is. Screens report it in two ways, the length of the contact or a "size" figure,
 * and on each device one of them tells the two ends apart better than the other.
 */
fun contactOf(e: MotionEvent, i: Int, density: Float, bySize: Boolean): Float =
    if (bySize) e.getSize(i) * 1000f else e.getTouchMajor(i) / density

/** The widest the contact has been within this event: a touch is narrow as it lands and settles a moment later. */
fun widestOf(e: MotionEvent, i: Int, density: Float, bySize: Boolean): Float {
    var most = contactOf(e, i, density, bySize)
    for (h in 0 until e.historySize) {
        most = maxOf(most, if (bySize) e.getHistoricalSize(i, h) * 1000f else e.getHistoricalTouchMajor(i, h) / density)
    }
    return most
}

/** Which end touched: 0 thin, 1 thick, -1 neither (far wider than the thick end, so a hand). */
fun tipFor(contact: Float, thin: Float, thick: Float): Int = when {
    contact <= 0f || contact > thick * 2.2f -> -1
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
    var bySize by mutableStateOf(prefs.getBoolean("tipBySize", false))
        private set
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

    fun learn(thinSize: Float, thickSize: Float, size: Boolean) {
        bySize = size
        prefs.edit().putBoolean("tipBySize", size).apply()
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
    // every touch is measured both ways
    val thinTouches = remember { mutableStateListOf<Pair<Float, Float>>() }
    val thickTouches = remember { mutableStateListOf<Pair<Float, Float>>() }
    var learning by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val widest = remember { floatArrayOf(0f, 0f) }

    fun median(values: List<Float>) = values.sorted()[values.size / 2]
    fun finished() {
        val results = listOf(false, true).map { size ->
            val thin = thinTouches.map { if (size) it.second else it.first }
            val thick = thickTouches.map { if (size) it.second else it.first }
            val a = median(thin)
            val b = median(thick)
            // how many of the learning touches this measure would have told apart correctly
            val edge = kotlin.math.sqrt(a * b)
            val right = thin.count { it < edge } + thick.count { it >= edge }
            Triple(size, a to b, if (a > 0f && b > a) right else 0)
        }
        val (size, ends, right) = results.maxWith(compareBy<Triple<Boolean, Pair<Float, Float>, Int>> { it.third }
            .thenBy { if (it.second.first > 0f) it.second.second / it.second.first else 0f })
        val numbers = results.joinToString(" | ") { "${"%.1f".format(it.second.first)} و ${"%.1f".format(it.second.second)} (${it.third}/${TOUCHES * 2})" }
        learning = false
        if (right >= TOUCHES * 2 * 3 / 4) {
            tips.learn(ends.first, ends.second, size)
            message = "تم التعرف على السنّين: $right من ${TOUCHES * 2} لمسة اتفرقت صح.\n$numbers"
        } else message = "الشاشة بترى السنّين بحجم متقارب جداً. صوّر الأرقام دي وابعتها:\n$numbers"
    }
    fun touched(major: Float, size: Float) {
        if (thinTouches.size < TOUCHES) thinTouches.add(major to size) else thickTouches.add(major to size)
        if (thickTouches.size == TOUCHES) finished()
    }

    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("تم") } },
        title = { Text("القلم ذو السنّين") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState(), enabled = !learning), Arrangement.spacedBy(10.dp)) {
                if (learning) {
                    val thinStep = thinTouches.size < TOUCHES
                    val done = if (thinStep) thinTouches.size else thickTouches.size
                    Text("اكتب شرطة صغيرة في المربع بالسنّ ${if (thinStep) "الرفيع" else "الغليظ"} كما تكتب عادة ($done من $TOUCHES)")
                    Box(
                        Modifier.fillMaxWidth().height(220.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                            .pointerInteropFilter { e ->
                                if (e.actionMasked == MotionEvent.ACTION_DOWN) widest.fill(0f)
                                widest[0] = maxOf(widest[0], widestOf(e, 0, density, false))
                                widest[1] = maxOf(widest[1], widestOf(e, 0, density, true))
                                if (e.actionMasked == MotionEvent.ACTION_UP) touched(widest[0], widest[1])
                                true
                            },
                    )
                } else {
                    Button(onClick = { thinTouches.clear(); thickTouches.clear(); message = null; learning = true }) {
                        Text(if (tips.thin > 0f) "أعد تعريف السنّين" else "ابدأ تعريف السنّين")
                    }
                    message?.let { Text(it) }
                    if (tips.thin > 0f) {
                        SwitchRow("تشغيل (كل لمسة بإصبع واحد تكتب، وإصبعان للتحريك)", tips.on) { tips.on = it }
                        listOf("السنّ الرفيع", "السنّ الغليظ").forEachIndexed { i, name -> TipChoice(name, tips.use(i)) { tips.set(i, it) } }
                    }
                }
            }
        },
    )
}

@Composable
private fun TipChoice(name: String, use: TipUse, choose: (TipUse) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(name, style = MaterialTheme.typography.titleSmall)
    listOf(Tool.TEACHER to "قلم سائل", Tool.BALLPOINT to "جاف", Tool.HIGHLIGHTER to "هايلايتر", null to "ممحاة")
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
