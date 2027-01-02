package com.qalam.app

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qalam.app.core.Tool

/**
 * Typed text looks like the pen that was chosen. The pen is remembered by one invisible
 * character at the start of the stored text, so older files stay exactly as they were.
 */
object TextFonts {
    private const val MARK = 0xE000
    private val kinds = listOf(Tool.TEACHER, Tool.BALLPOINT, Tool.CALLIGRAPHY, Tool.RUQAA, Tool.THULUTH)
    private var faces: Map<Tool, Typeface> = emptyMap()

    // the handwriting fonts follow the pens' marks, well apart from them
    private const val HAND = 16
    private val handFiles = listOf(
        "ArefRuqaa-Regular", "PlaypenSansArabic", "Marhey", "Mirza-Regular", "Amiri-Regular",
        "MsMadi-Regular", "Damion-Regular", "Courgette-Regular", "PatrickHand-Regular",
        // added later: their places in this list are stored with the writing, so new ones only go at the end
        "Cairo", "Lalezar", "ReemKufi", "Lateef", "Harmattan", "Katibeh", "Rakkas", "ElMessiri", "Tajawal", "Kufam", "Vibes", "Gulzar",
        "Caveat", "IndieFlower", "Kalam", "ShadowsIntoLight", "DancingScript", "GreatVibes", "ArchitectsDaughter", "Pacifico",
    )
    private var hands: List<Typeface> = emptyList()
    private fun hand(i: Int) = (MARK + HAND + i).toChar().toString()

    /** Name and stored mark of every handwriting font. */
    val arabicFonts = listOf(
        "رقعة" to hand(0), "يدوي" to hand(1), "مرح" to hand(2), "ميرزا" to hand(3), "نسخ" to hand(4),
        "القاهرة" to hand(9), "لاله زار" to hand(10), "كوفي" to hand(11), "لطيف" to hand(12), "هرمتان" to hand(13),
        "كتيبة" to hand(14), "رقّاص" to hand(15), "المسيري" to hand(16), "تجوال" to hand(17), "كوفام" to hand(18),
        "أنيق" to hand(19), "نستعليق" to hand(20),
    )
    val englishFonts = listOf(
        "Ms Madi" to hand(5), "Damion" to hand(6), "Courgette" to hand(7), "Patrick Hand" to hand(8),
        "Caveat" to hand(21), "Indie Flower" to hand(22), "Kalam" to hand(23), "Shadows" to hand(24),
        "Dancing Script" to hand(25), "Great Vibes" to hand(26), "Architect" to hand(27), "Pacifico" to hand(28),
    )

    /** The typeface behind a stored mark. */
    fun face(mark: String): Typeface = read(mark).first

    fun load(context: Context) {
        if (faces.isNotEmpty()) return
        hands = handFiles.map { runCatching { Typeface.createFromAsset(context.assets, "fonts/$it.ttf") }.getOrDefault(Typeface.DEFAULT) }
        val amiri = runCatching { Typeface.createFromAsset(context.assets, "fonts/Amiri-Regular.ttf") }.getOrDefault(Typeface.SERIF)
        val ruqaa = runCatching { Typeface.createFromAsset(context.assets, "fonts/ArefRuqaa-Regular.ttf") }.getOrDefault(Typeface.SERIF)
        faces = mapOf(
            Tool.TEACHER to Typeface.create(Typeface.DEFAULT, Typeface.BOLD), Tool.BALLPOINT to Typeface.DEFAULT,
            Tool.CALLIGRAPHY to amiri, Tool.RUQAA to ruqaa, Tool.THULUTH to Typeface.create(amiri, Typeface.BOLD),
        )
    }

    fun mark(tool: Tool, text: String) = (MARK + kinds.indexOf(tool).coerceAtLeast(0)).toChar() + text

    /** The typeface of a stored text and the words themselves. */
    fun read(stored: String): Pair<Typeface, String> {
        val mine = stored.firstOrNull()?.let { hands.getOrNull(it.code - MARK - HAND) }
        if (mine != null) return mine to stored.substring(1)
        val kind = stored.firstOrNull()?.let { kinds.getOrNull(it.code - MARK) } ?: return Typeface.DEFAULT to stored
        return (faces[kind] ?: Typeface.DEFAULT) to stored.substring(1)
    }

    fun face(tool: Tool) = faces[tool] ?: Typeface.DEFAULT

    fun measure(stored: String, size: Float): Float {
        val (face, words) = read(stored)
        val paint = Paint().apply { textSize = size; typeface = face }
        return words.split('\n').maxOf { paint.measureText(it) }
    }

    /** The height of typed letters on the page, from the pen's thickness. */
    fun sizeFor(width: Float) = (24f + width * 8f).coerceIn(20f, 240f)
}

/** The line typed into, above the keyboard; it shows the words in the pen's own font and colour. */
@Composable
fun TypeBar(tool: Tool, color: Color, placed: Int, add: (String) -> Unit, close: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val context = LocalContext.current
    remember { TextFonts.load(context); true }
    // a new place on the page brings the keyboard back
    LaunchedEffect(placed) { runCatching { focus.requestFocus() } }
    // light letters need a dark line to be seen, and dark letters a light one
    val dark = color.luminance() > 0.6f
    Surface(
        color = if (dark) Color(0xFF232532) else Color.White, contentColor = if (dark) Color.White else Color(0xFF1B1D29),
        shadowElevation = 10.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
            Text(if (placed > 0) L("تم تحديد الموضع ✓ اكتب ثم اضغط «إضافة»") else L("اضغط في موضع الكتابة، أو اكتب مباشرة"),
                style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    text, { text = it }, Modifier.weight(1f).focusRequester(focus), maxLines = 4,
                    textStyle = TextStyle(color = color, fontSize = 22.sp, fontFamily = FontFamily(TextFonts.face(tool))),
                )
                TextButton(enabled = text.isNotBlank(), onClick = { add(text.trim()); text = "" }) { Text(L("إضافة")) }
                TextButton(onClick = close) { Text(L("إغلاق")) }
            }
        }
    }
}
