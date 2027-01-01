package com.qalam.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The coloured pictures of the toolbar, drawn in our own shapes on a 24x24 grid. */
object BarArt {
    private val Sun = Color(0xFFFFC53D)
    private val Orange = Color(0xFFF57C00)
    private val Red = Color(0xFFE64A19)
    private val Indigo = Color(0xFF4A4AF0)
    private val Pale = Color(0xFFC9CCFF)
    private val Green = Color(0xFF9CD67A)
    private val cache = HashMap<String, ImageVector>()

    /** [plain]: draw everything as thin lines of this one colour. */
    private class Art(private val b: ImageVector.Builder, private val plain: Color? = null) {
        fun fill(color: Color, path: String) {
            if (plain != null) line(color, path, 1.5f)
            else b.addPath(addPathNodes(path), fill = SolidColor(color))
        }
        fun line(wanted: Color, path: String, width: Float = 1.8f) {
            val color = plain ?: wanted
            b.addPath(addPathNodes(path), stroke = SolidColor(color), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
    }

    private fun Art.pen(rim: Color) {
        line(rim, "M5.5 22 L7.6 13.5 L9 8.5 L15 8.5 L16.4 13.5 L18.5 22 Z", 1.2f)
        fill(Sun, "M5.5 22 L7.6 13.5 L16.4 13.5 L18.5 22 Z")
        fill(Orange, "M7.6 13.5 L9 8.5 L15 8.5 L16.4 13.5 Z")
    }

    private fun art(key: String, plain: Color? = null, draw: Art.() -> Unit) = cache.getOrPut("$key|${plain?.toArgb()}") {
        ImageVector.Builder(key, 24.dp, 24.dp, 24f, 24f).also { Art(it, plain).draw() }.build()
    }

    /** The pictures inside the little strips that open beside a tool, all in the same hand. */
    fun small(id: String, line: Color, on: Boolean): ImageVector {
        val ink = if (on) Color.White else line
        val blue = if (on) Color.White else Color(0xFF3B7CF6)
        return art("s|$id|${line.toArgb()}|$on", if (!Ui.mono) null else if (on) Color.White else Color(0xFF111111)) {
            when (id) {
                "eraser" -> { fill(Color(0xFFE3E5EC), "M7 3 L17 3 L17 9 L7 9 Z"); fill(Sun, "M6 9 L18 9 L18 21 L6 21 Z"); fill(Orange, "M9.5 9 L14.5 9 L14.5 21 L9.5 21 Z") }
                "eraseArea" -> { line(blue, "M12 3 L12.1 3 M17 4.5 L17.1 4.5 M20.5 9 L20.6 9 M7 4.5 L7.1 4.5 M3.5 9 L3.6 9 M3.5 14.5 L3.6 14.5 M7 19 L7.1 19 M12 21 L12.1 21", 2.2f); fill(Sun, "M13 11 L21 11 L21 20 L13 20 Z") }
                "scribble" -> { line(blue, "M3 8 C6 2 8 12 11 7 C14 2 16 12 20 6", 2f); fill(Sun, "M10 16 L15 11 L20 16 L15 21 Z") }
                "trash" -> { fill(Sun, "M6 8 L18 8 L17 21 L7 21 Z"); line(Orange, "M4 6 L20 6 M9 6 L10 3 L14 3 L15 6 M10 11 L10 18 M14 11 L14 18", 1.8f) }
                "dots" -> line(ink, "M5 12 L5.1 12 M12 12 L12.1 12 M19 12 L19.1 12", 3f)
                "axes1" -> line(ink, "M5 4 L5 19 L20 19 M3 6 L5 4 L7 6 M18 17 L20 19 L18 21", 1.5f)
                "quads" -> line(ink, "M12 3 L12 21 M3 12 L21 12 M10 5 L12 3 L14 5 M19 10 L21 12 L19 14", 1.5f)
                "numbers" -> line(ink, "M3 12 L21 12 M7 9 L7 15 M12 9 L12 15 M17 9 L17 15", 1.5f)
                "box3d" -> line(ink, "M4 5 L16 5 L16 16 L4 16 Z M16 5 L20 9 L20 20 L8 20 L4 16 M16 16 L20 20 M4 5 L8 9 M8 9 L20 9 M8 9 L8 20", 1.2f)
                "cone" -> line(ink, "M4 18 L12 4 L20 18 M4 18 C4 22 20 22 20 18 C20 15 4 15 4 18", 1.2f)
                "tetra" -> line(ink, "M3 19 L12 4 L21 19 Z M3 19 L12 15 L21 19 M12 4 L12 15", 1.2f)
                "shapes2d" -> { fill(Red, "M11 11 L21 11 L21 21 L11 21 Z"); fill(Sun, "M8 3 C11 3 13 5 13 8 C13 11 11 13 8 13 C5 13 3 11 3 8 C3 5 5 3 8 3 Z"); line(if (on) Color.White else Color(0xFF3D4460), "M4 21 L20 4 M15 3.5 L20.5 3.5 L20.5 9") }
                "rect" -> line(ink, "M5 5 L19 5 L19 19 L5 19 Z")
                "circle" -> line(ink, "M12 4 C16.4 4 20 7.6 20 12 C20 16.4 16.4 20 12 20 C7.6 20 4 16.4 4 12 C4 7.6 7.6 4 12 4 Z")
                "triangle" -> line(ink, "M12 4 L21 20 L3 20 Z")
                "auto" -> { line(blue, "M3 8 L3 3 L8 3 M16 3 L21 3 L21 8 M21 16 L21 21 L16 21 M8 21 L3 21 L3 16"); line(blue, "M7 7 L14 7 L14 14 L7 14 Z M14 10 C19 10 19 18 14 18 C10 18 9 15 10 14", 1.4f) }
                "arrow" -> line(blue, "M5 19 L19 5 M10 5 L19 5 L19 14", 2f)
                "axes" -> line(blue, "M5 3 L5 19 L21 19 M9 15 L17 7 M12 7 L17 7 L17 12")
                "cube" -> { fill(Color(0xFF8EA2F5), "M12 2 L21 7 L12 12 L3 7 Z"); fill(Indigo, "M3 7 L12 12 L12 22 L3 17 Z"); fill(Color(0xFF26307A), "M21 7 L12 12 L12 22 L21 17 Z") }
                "table" -> line(blue, "M3 4 L21 4 L21 20 L3 20 Z M3 9 L21 9 M3 14.5 L21 14.5 M10 4 L10 20")
                "bracket" -> line(blue, "M4 9 L4 16 L20 16 L20 9", 2f)
                "link" -> line(blue, "M4 17 C6 4 18 4 20 17 M16 13 L20 17 L22 12", 2f)
                "cover" -> fill(if (on) Color.White else Indigo, "M3 7 L21 7 L21 17 L3 17 Z")
                "textbox" -> line(blue, "M5 5 L19 5 L19 19 L5 19 Z M8.5 9 L15.5 9 M12 9 L12 16 M3.5 3.5 L6.5 3.5 L6.5 6.5 L3.5 6.5 Z M17.5 17.5 L20.5 17.5 L20.5 20.5 L17.5 20.5 Z", 1.5f)
                "toText" -> line(blue, "M3 7 L3 3 L7 3 M17 3 L21 3 L21 7 M21 17 L21 21 L17 21 M7 21 L3 21 L3 17 M6.5 16 L9.5 8 L12.5 16 M7.7 13.5 L11.3 13.5 M18 11 L18 16 M18 12.5 C14 9 13 18 18 14.5", 1.5f)
                "mic" -> { fill(blue, "M9 4 C9 2 15 2 15 4 L15 12 C15 14.500 9 14.500 9 12 Z"); line(blue, "M5.5 11 C5.5 20 18.5 20 18.5 11 M12 18 L12 22 M8.5 22 L15.5 22", 1.8f) }
                "more" -> line(ink, "M6 9 L12 15 L18 9", 2f)
                else -> line(ink, "M6 15 L12 9 L18 15", 2f)
            }
        }
    }

    /** The picture for [icon], or null to keep the plain one. [ink] is the pen's colour, [line] the grey of this theme. */
    fun of(icon: ImageVector, ink: Color?, line: Color, on: Boolean): ImageVector? {
        // the plain black style keeps the line icons
        if (Ui.mono) return null
        val body = ink?.copy(alpha = 1f) ?: Sun
        val tip = ink?.copy(alpha = 1f) ?: Color(0xFF3D4460)
        // a white rim, seen around the chosen tool's blue square
        val edge = Color.White
        val key = "${icon.name}|${body.toArgb()}|${line.toArgb()}|$on"
        return when (icon.name) {
            // the writing pens share one body and collar; only the tip tells them apart, and it wears the pen's colour
            "ink" -> art(key) { pen(edge); fill(tip, "M9.6 8.5 C9.6 6 11 4.5 12 1.5 C13 4.5 14.4 6 14.4 8.5 Z") }
            "ballpoint" -> art(key) { pen(edge); fill(tip, "M9.6 8.5 L10.7 3.8 C11.1 2 12.9 2 13.3 3.8 L14.4 8.5 Z") }
            "calligraphy" -> art(key) { pen(edge); fill(tip, "M9.6 8.5 L9.6 3 L14.4 3 L14.4 8.5 Z"); line(Color.White, "M12 3 L12 6", 0.8f) }
            "ruqaa" -> art(key) { pen(edge); fill(tip, "M9.6 8.5 L9.6 5.5 L14.4 1.8 L14.4 8.5 Z") }
            "thuluth" -> art(key) { pen(edge); fill(tip, "M8.8 8.5 L8.8 4.5 L15.2 1.5 L15.2 8.5 Z"); line(Color.White, "M12 3.5 L12 7", 0.8f) }
            "highlighter" -> art(key) {
                line(edge, "M5.5 22 L5.5 14 L8 11 L8.5 7.5 L9 4.8 L15 2 L15.5 7.5 L16 11 L18.5 14 L18.5 22 Z", 1.2f)
                fill(body, "M5.5 22 L5.5 14 L8 11 L16 11 L18.5 14 L18.5 22 Z"); fill(Orange, "M8 11 L8.5 7.5 L15.5 7.5 L16 11 Z")
                fill(Color(0xFFF9A825), "M9 7.5 L9 4.8 L15 2 L15 7.5 Z")
            }
            "eraser" -> art(key) {
                fill(Color(0xFFE3E5EC), "M7 4 C7 2.5 8 2 9 2 L15 2 C16 2 17 2.5 17 4 L17 9 L7 9 Z")
                fill(Sun, "M6 9 L18 9 L18 22 L6 22 Z"); fill(Orange, "M9.5 9 L14.5 9 L14.5 22 L9.5 22 Z")
            }
            "recognise" -> art(key) {
                line(if (on) Color.White else Color(0xFF3B7CF6), "M3 8 L3 3 L8 3 M16 3 L21 3 L21 8 M21 16 L21 21 L16 21 M8 21 L3 21 L3 16", 2f)
                line(if (on) Color.White else Color(0xFF3B7CF6), "M7 7 L14 7 L14 14 L7 14 Z M14 10 C19 10 19 18 14 18 C10 18 9 15 10 14", 1.4f)
            }
            "shapes" -> art(key) {
                fill(Red, "M11 11 L21 11 L21 21 L11 21 Z"); fill(Sun, "M8 3 C11 3 13 5 13 8 C13 11 11 13 8 13 C5 13 3 11 3 8 C3 5 5 3 8 3 Z")
                line(Color(0xFF3D4460), "M4 21 L20 4 M15 3.5 L20.5 3.5 L20.5 9")
            }
            "style" -> art(key) {
                line(if (on) Color.White else Color(0xFF3D4460), "M5.5 15.5 L12 2.5 L18.5 15.5 M8 11 L16 11", 2.6f)
                fill(body, "M4 19 L20 19 L20 22.5 L4 22.5 Z"); line(edge, "M4 19 L20 19 L20 22.5 L4 22.5 Z", 1f)
            }
            "type" -> art(key) { line(if (on) Color.White else Color(0xFF6B7396), "M5 5 L19 5 M12 5 L12 20", 2.6f) }
            "sheet" -> art(key) {
                fill(Indigo, "M5 4 C5 2.5 6 2 7 2 L19 2 L19 21 L7 21 C6 21 5 20 5 19 Z"); fill(Sun, "M12 2 L16 2 L16 10 L14 8 L12 10 Z")
                fill(Pale, "M7 17 L19 17 L19 20 L7 20 C5.5 20 5.5 17 7 17 Z")
            }
            "box" -> art(key) {
                fill(Green, "M9 6 C12 6 13 9 12 12 L6 12 C5 9 6 6 9 6 Z"); fill(Red, "M15.5 7 C18 7 19 9 18 12 L13 12 C12 9 13 7 15.5 7 Z")
                fill(Color(0xFF7FB2F0), "M3 4 L6.5 2.5 L11 12 L7.5 13 Z"); fill(Sun, "M3 12 L21 12 L20 21 L4 21 Z"); fill(Orange, "M9 12 L15 12 L14 15 L10 15 Z")
                fill(Orange, "M20 1.5 L21 4 L23 5 L21 6 L20 8.5 L19 6 L17 5 L19 4 Z")
            }
            "folder" -> art(key) {
                fill(Orange, "M2.5 5 L9 5 L11 7 L21.5 7 L21.5 20 L2.5 20 Z"); fill(Color(0xFF7FB2F0), "M4 9 L20 9 L20 13 L4 13 Z")
                fill(Sun, "M2.5 11 L21.5 11 L21.5 20 L2.5 20 Z")
            }
            "backdrop" -> art(key) {
                fill(Pale, "M3 4 L21 4 L21 20 L3 20 Z"); fill(Indigo, "M3 18 L9 10 L14 16 L17 13 L21 18 L21 20 L3 20 Z")
                fill(Sun, "M16 6 C18.5 6 18.5 10 16 10 C13.5 10 13.5 6 16 6 Z")
            }
            "snip" -> art(key) { line(Indigo, "M3 8 L3 3 L8 3 M16 3 L21 3 L21 8 M21 16 L21 21 L16 21 M8 21 L3 21 L3 16", 2.2f); fill(Sun, "M7 7 L17 7 L17 17 L7 17 Z") }
            "laser" -> art(key) { line(Color(0xFF3D4460), "M4 20 L12 12", 3f); fill(Red, "M16 5 C20 5 20 11 16 11 C12 11 12 5 16 5 Z"); line(Orange, "M16 1.5 L16 3 M21 3 L20 4 M22.5 8 L21 8") }
            "ai" -> art(key) { fill(Indigo, "M11 3 L13.5 9.5 L20 12 L13.5 14.5 L11 21 L8.5 14.5 L2 12 L8.5 9.5 Z"); fill(Sun, "M19 2 L20 5 L23 6 L20 7 L19 10 L18 7 L15 6 L18 5 Z") }
            "rotate" -> art(key) { line(Indigo, "M19.5 12 C19.5 16 16 19.5 12 19.5 C8 19.5 4.5 16 4.5 12 C4.5 8 8 4.5 12 4.5 C15 4.5 17 6 18.5 8 M19 3.5 L18.7 8.5 L14 8", 2.2f) }
            "lockOpen" -> art(key) { line(line, "M8 11 L8 7 C8 2 16 2 16 6", 2.2f); fill(line.copy(alpha = 0.55f), "M5 11 L19 11 L19 21 L5 21 Z") }
            "lockPan" -> art(key) { line(Orange, "M8 11 L8 7 C8 2 16 2 16 7", 2.2f); fill(Sun, "M5 11 L19 11 L19 21 L5 21 Z") }
            "lockFull" -> art(key) { line(Color(0xFF3D4460), "M8 11 L8 7 C8 2 16 2 16 7 L16 11", 2.2f); fill(Indigo, "M5 11 L19 11 L19 21 L5 21 Z") }
            // the plain line pictures, in grey: select, hand, undo, redo
            "finger" -> art(key) {
                line(if (on) Color.White else line,
                    "M7.5 13 L7.5 6.5 C7.5 4.8 10 4.8 10 6.5 L10 11 M10 6 L10 4 C10 2.3 12.7 2.3 12.7 4 L12.7 11 M12.7 5 C12.7 3.4 15.4 3.4 15.4 5 L15.4 11.5 M15.4 7.5 C15.4 5.8 18.2 5.8 18.2 7.5 L18.2 14.5 C18.2 19 15.8 21.5 12.3 21.5 C9.3 21.5 7.8 20 6 17 L3.8 13.2 C3 11.6 5 10.6 6.2 12 L7.5 13.8", 1.7f)
            }
            "tidy" -> art(key) {
                fill(Pale, "M5 3 L14 3 L19 8 L19 21 L5 21 Z"); fill(Sun, "M7 6 L12 6 L12 9 L7 9 Z")
                line(Indigo, "M8 14 L11 17 L16 11", 2.4f)
            }
            "settings" -> art(key) { line(if (on) Color.White else Indigo, "M4 7 L20 7 M4 17 L20 17", 2.4f); fill(Sun, "M9 4 C13 4 13 10 9 10 C5 10 5 4 9 4 Z"); fill(Orange, "M15 14 C19 14 19 20 15 20 C11 20 11 14 15 14 Z") }
            "lasso" -> art(key) { line(if (on) Color.White else line, "M6 4 L20 11 L13.5 13 L11 20 Z", 2f) }
            else -> null
        }
    }
}
