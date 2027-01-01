package com.qalam.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qalam.app.core.LINE_SHAPED
import com.qalam.app.core.Nib
import com.qalam.app.core.Point
import com.qalam.app.core.Tool
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** The settings of the platforms pen and of tidying handwriting into a font. */
object NibPrefs {
    private var prefs: SharedPreferences? = null
    var stability by mutableStateOf(1)
        private set
    var sharpen by mutableStateOf(0.60f)
        private set
    var sensitivity by mutableStateOf(0.59f)
        private set
    var opacity by mutableStateOf(1f)
        private set
    var beautify by mutableStateOf(false)
        private set
    var english by mutableStateOf(false)
        private set
    var arabicFont by mutableStateOf(0)
        private set
    var englishFont by mutableStateOf(0)
        private set

    val font get() = if (english) TextFonts.englishFonts[englishFont].second else TextFonts.arabicFonts[arabicFont].second

    fun load(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("qalam", Context.MODE_PRIVATE)
        prefs = p
        stability = p.getInt("nibStability", 1)
        sharpen = p.getFloat("nibSharpen", 0.60f)
        sensitivity = p.getFloat("nibSense", 0.59f)
        opacity = p.getFloat("nibOpacity", 1f)
        beautify = p.getBoolean("beautify", false)
        english = p.getBoolean("beautifyEnglish", false)
        arabicFont = p.getInt("beautifyArabicFont", 0).coerceIn(TextFonts.arabicFonts.indices)
        englishFont = p.getInt("beautifyEnglishFont", 0).coerceIn(TextFonts.englishFonts.indices)
    }

    private fun keep() {
        prefs?.edit()?.putInt("nibStability", stability)?.putFloat("nibSharpen", sharpen)?.putFloat("nibSense", sensitivity)
            ?.putFloat("nibOpacity", opacity)?.putBoolean("beautify", beautify)?.putBoolean("beautifyEnglish", english)
            ?.putInt("beautifyArabicFont", arabicFont)?.putInt("beautifyEnglishFont", englishFont)?.apply()
    }

    fun nib(stability: Int = this.stability, sharpen: Float = this.sharpen, sensitivity: Float = this.sensitivity, opacity: Float = this.opacity) {
        this.stability = stability
        this.sharpen = sharpen
        this.sensitivity = sensitivity
        this.opacity = opacity
        keep()
    }

    fun tidy(on: Boolean = beautify, inEnglish: Boolean = english) { beautify = on; english = inEnglish; keep() }

    fun pickFont(i: Int) { if (english) englishFont = i else arabicFont = i; keep() }

    fun shape(points: List<Point>, width: Float, live: Boolean = false) =
        Nib.shape(points, width, stability, sharpen, sensitivity, live)
}

/** A sample line and the four settings of the platforms pen. */
@Composable
fun NibSettings(color: Color, width: Float) {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember { NibPrefs.load(context) }
    val renderer = remember { Renderer() }
    Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFF3F3F3))) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val wave = (0..40).map { Point(w * (0.08f + 0.84f * it / 40f), h / 2 - h * 0.26f * sin(it / 40f * 2 * PI).toFloat()) }
            // the sample is drawn large enough to show what the settings do
            val thick = (width * density * 1.6f).coerceIn(4f, h * 0.3f)
            val ink = color.copy(alpha = NibPrefs.opacity).toArgb()
            val shaped = NibPrefs.shape(wave, thick)
            drawIntoCanvas { renderer.stroke(it.nativeCanvas, Tool.TEACHER, ink, thick, shaped, LINE_SHAPED) }
        }
    }
    @Composable
    fun row(name: String, shown: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, set: (Float) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), fontSize = 13.sp)
            Text(shown, fontSize = 13.sp)
        }
        Slider(value, set, Modifier.fillMaxWidth().height(28.dp), valueRange = range, steps = steps)
    }
    fun percent(v: Float) = "${(v * 100).roundToInt()}%"
    row(L("الاستقرار", "Stability"), "${NibPrefs.stability}", NibPrefs.stability.toFloat(), 0f..7f, 6) { NibPrefs.nib(stability = it.roundToInt()) }
    row(L("شحذ الرؤوس", "Sharp tips"), percent(NibPrefs.sharpen), NibPrefs.sharpen, 0f..1f, 0) { NibPrefs.nib(sharpen = it) }
    row(L("الحساسية", "Sensitivity"), percent(NibPrefs.sensitivity), NibPrefs.sensitivity, 0f..1f, 0) { NibPrefs.nib(sensitivity = it) }
    row(L("التركيز", "Opacity"), percent(NibPrefs.opacity), NibPrefs.opacity, 0.1f..1f, 0) { NibPrefs.nib(opacity = it) }
    TextButton({ NibPrefs.nib(1, 0.60f, 0.59f, 1f) }) { Text(L("إعادة ضبط", "Reset"), color = Pick) }
}

/** The switch that turns handwriting into a chosen font while writing, with the fonts to choose from. */
@Composable
fun BeautifySettings() {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember { TextFonts.load(context); NibPrefs.load(context) }
    SwitchRow(L("تحسين الخط وأنا بكتب", "Tidy my handwriting as I write"), NibPrefs.beautify) { NibPrefs.tidy(on = it) }
    if (!NibPrefs.beautify) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!NibPrefs.english, { NibPrefs.tidy(inEnglish = false) }, { Text("عربي") })
        FilterChip(NibPrefs.english, { NibPrefs.tidy(inEnglish = true) }, { Text("English") })
    }
    val fonts = if (NibPrefs.english) TextFonts.englishFonts else TextFonts.arabicFonts
    val chosen = if (NibPrefs.english) NibPrefs.englishFont else NibPrefs.arabicFont
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        fonts.forEachIndexed { i, (name, mark) ->
            FilterChip(i == chosen, { NibPrefs.pickFont(i) }, {
                Text(if (NibPrefs.english) name else "خط جميل", fontSize = 19.sp,
                    style = TextStyle(fontFamily = FontFamily(TextFonts.face(mark))))
            })
        }
    }
    Text(L("اكتب وسيب القلم ثانية ونص. أول مرة محتاجة إنترنت. زرار التراجع يرجّع خط إيدك.",
        "Write, then pause. The first time needs the internet. Undo brings your handwriting back."), fontSize = 11.sp)
}
