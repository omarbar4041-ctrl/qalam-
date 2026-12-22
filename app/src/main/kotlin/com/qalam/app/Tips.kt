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

/** How wide a touch is, in the device's own units; some screens report the area and not the length. */
fun contactOf(e: MotionEvent, i: Int, density: Float): Float =
    if (e.getTouchMajor(i) > 0f) e.getTouchMajor(i) / density else e.getSize(i) * 1000f

/** Which end touched: 0 thin, 1 thick, -1 neither (far wider than the thick end, so a hand). */
fun tipFor(contact: Float, thin: Float, thick: Float): Int = when {
    contact <= 0f || contact > thick * 1.7f -> -1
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

    fun learn(thinSize: Float, thickSize: Float) {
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
    val thinTouches = remember { mutableStateListOf<Float>() }
    val thickTouches = remember { mutableStateListOf<Float>() }
    var learning by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun median(values: List<Float>) = values.sorted()[values.size / 2]
    fun touched(size: Float) {
        if (size <= 0f) {
            message = "الشاشة لا ترسل حجم اللمسة، فلا يمكن التفريق بين السنّين على هذا الجهاز."
            learning = false
            return
        }
        if (thinTouches.size < TOUCHES) thinTouches.add(size) else thickTouches.add(size)
        if (thickTouches.size == TOUCHES) {
            val thin = median(thinTouches)
            val thick = median(thickTouches)
            learning = false
            if (thick >= thin * 1.2f) {
                tips.learn(thin, thick)
                message = "تم التعرف على السنّين."
            } else message = "الشاشة ترى السنّين بنفس الحجم تقريباً (${"%.1f".format(thin)} و ${"%.1f".format(thick)}). " +
                "جرّب مرة أخرى، وإن تكرر فالشاشة لا تستطيع التفريق بينهما."
        }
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
                    Text("المس المربع بالسنّ ${if (thinStep) "الرفيع" else "الغليظ"} كما تكتب عادة ($done من $TOUCHES)")
                    Box(
                        Modifier.fillMaxWidth().height(220.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                            .pointerInteropFilter { e ->
                                if (e.actionMasked == MotionEvent.ACTION_DOWN) touched(contactOf(e, 0, density))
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
