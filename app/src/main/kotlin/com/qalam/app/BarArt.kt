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

    private class Art(private val b: ImageVector.Builder) {
        fun fill(color: Color, path: String) {
            b.addPath(addPathNodes(path), fill = SolidColor(color))
        }
        fun line(color: Color, path: String, width: Float = 1.8f) {
            b.addPath(addPathNodes(path), stroke = SolidColor(color), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
    }

    private fun art(key: String, draw: Art.() -> Unit) = cache.getOrPut(key) {
        ImageVector.Builder(key, 24.dp, 24.dp, 24f, 24f).also { Art(it).draw() }.build()
    }

    /** The picture for [icon], or null to keep the plain one. [ink] is the pen's colour, [line] the grey of this theme. */
    fun of(icon: ImageVector, ink: Color?, line: Color, on: Boolean): ImageVector? {
        val body = ink?.copy(alpha = 1f) ?: Sun
        val edge = if (on) Color.White else line.copy(alpha = 0.55f)
        val key = "${icon.name}|${body.toArgb()}|${line.toArgb()}|$on"
        return when (icon.name) {
            "ink" -> art(key) {
                fill(body, "M6 12 L9 9 L15 9 L18 12 L18 22 L6 22 Z"); line(edge, "M6 12 L9 9 L15 9 L18 12 L18 22 L6 22 Z", 1.4f)
                fill(Orange, "M9 9 L10 5.5 L14 5.5 L15 9 Z"); fill(Color(0xFF3D4460), "M10 5.5 L11.2 2 L12.8 2 L14 5.5 Z")
            }
            "ballpoint" -> art(key) {
                fill(body, "M8.5 8 L15.5 8 L15.5 22 L8.5 22 Z"); line(edge, "M8.5 8 L15.5 8 L15.5 22 L8.5 22 Z", 1.4f)
                fill(Color(0xFFB9BCC6), "M8.5 8 L11 3.5 L13 3.5 L15.5 8 Z"); fill(Color(0xFF3D4460), "M11 3.5 L12 1.5 L13 3.5 Z")
            }
            "calligraphy" -> art(key) {
                fill(body, "M8 10 L16 10 L16 22 L8 22 Z"); line(edge, "M8 10 L16 10 L16 22 L8 22 Z", 1.4f)
                fill(Color(0xFF3D4460), "M8 10 L8 6 L16 2 L16 10 Z")
            }
            "highlighter" -> art(key) {
                fill(body, "M5 13 L19 13 L19 22 L5 22 Z"); line(edge, "M5 13 L19 13 L19 22 L5 22 Z", 1.4f)
                fill(Color(0xFFE3E5EC), "M7 8 L17 8 L17 13 L7 13 Z"); fill(body, "M8.5 8 L8.5 5 L15.5 2.5 L15.5 8 Z")
            }
            "eraser" -> art(key) {
                fill(Color(0xFFE3E5EC), "M7 4 C7 2.5 8 2 9 2 L15 2 C16 2 17 2.5 17 4 L17 9 L7 9 Z")
                fill(Sun, "M6 9 L18 9 L18 22 L6 22 Z"); fill(Orange, "M9.5 9 L14.5 9 L14.5 22 L9.5 22 Z")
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
            "lasso" -> art(key) { line(if (on) Color.White else line, "M6 4 L20 11 L13.5 13 L11 20 Z", 2f) }
            else -> null
        }
    }
}
