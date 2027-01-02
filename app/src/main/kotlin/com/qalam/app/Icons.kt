package com.qalam.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Qalam's own line icons on a 24x24 grid. */
object Icons {
    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()

    val search = icon("search", "M10.5 4 C14.1 4 17 6.9 17 10.5 C17 14.1 14.1 17 10.5 17 C6.9 17 4 14.1 4 10.5 C4 6.9 6.9 4 10.5 4 Z M15.5 15.5 L20.5 20.5")
    val bringIn = icon("import", "M12 4 L12 15 M7.5 11 L12 15.5 L16.5 11 M4.5 15 L4.5 19.5 L19.5 19.5 L19.5 15")
    val dots = icon("dots", "M12 5 L12 5.1 M12 12 L12 12.1 M12 19 L12 19.1")
    val share = icon("share", "M12 4 L12 15 M7.5 8.5 L12 4 L16.5 8.5 M6 12 L4.5 12 L4.5 20 L19.5 20 L19.5 12 L18 12")
    val tiles = icon("tiles", "M4 4 L10 4 L10 10 L4 10 Z M14 4 L20 4 L20 10 L14 10 Z M4 14 L10 14 L10 20 L4 20 Z M14 14 L20 14 L20 20 L14 20 Z")
    val rows = icon("rows", "M4 6 L20 6 M4 12 L20 12 M4 18 L20 18")
    val bin = icon("bin", "M5 7 L19 7 M9 7 L9 4.5 L15 4.5 L15 7 M7 7 L8 20 L16 20 L17 7")
    val copy = icon("copy", "M8 8 L19 8 L19 20 L8 20 Z M5 16 L5 4 L16 4")
    val note = icon("note", "M5 4 L15 4 M5 4 L5 20 L19 20 L19 11 M9.5 14.5 L19.5 4.5")
    val ink = icon("ink", "M8.5 3 L15.5 3 L15.5 6.5 L8.5 6.5 Z M8.5 6.5 C7.5 9 6 11 6 13 L12 21.5 L18 13 C18 11 16.5 9 15.5 6.5 M12 21.5 L12 14.5 M12 11.6 C13.9 11.6 13.9 14.4 12 14.4 C10.1 14.4 10.1 11.6 12 11.6 Z")
    val ballpoint = icon("ballpoint", "M16 3 L21 8 L10 19 L5 14 Z M5 14 L3 21 L10 19")
    val pencil = icon("pencil", "M8 3 L16 3 L16 16 L8 16 Z M8 16 L12 22 L16 16 M8 7 L16 7")
    val calligraphy = icon("calligraphy", "M15 3 L21 9 L13 17 L7 11 Z M7 11 L4 17 L7 20 L13 17")
    val ruqaa = icon("ruqaa", "M15 3 L21 9 L13 17 L7 11 Z M7 11 L4 17 L7 20 L13 17")
    val thuluth = icon("thuluth", "M15 3 L21 9 L13 17 L7 11 Z M7 11 L4 17 L7 20 L13 17")
    // the familiar slanted marker with its chisel tip, and the familiar tilted block eraser
    val highlighter = icon("highlighter", "M15 2.5 L20.5 8 L12.5 16 L7 10.5 Z M7 10.5 L6 14.5 L8.5 17 L12.5 16 M6 14.5 L4 18 L6.5 18.5 L8.5 17")
    val eraser = icon("eraser", "M14.5 4 L21 10.5 L12 19.5 L7.5 19.5 L3 15 C2.5 14.5 2.5 14 3 13.5 Z M8.5 9 L15.5 16 M12 19.5 L21 19.5")

    val rotate = icon("rotate", "M19.5 12 C19.5 16.1 16.1 19.5 12 19.5 C7.9 19.5 4.5 16.1 4.5 12 C4.5 7.9 7.9 4.5 12 4.5 C14.8 4.5 17.2 6 18.5 8.2 M19.2 3.8 L18.7 8.5 L14 8")

    val camera = icon("camera", "M3 8 L7 8 L9 5 L15 5 L17 8 L21 8 L21 19 L3 19 Z M12 10 C16 10 16 16.5 12 16.5 C8 16.5 8 10 12 10 Z")
    val web = icon("web", "M12 3 C24 3 24 21 12 21 C0 21 0 3 12 3 Z M3 12 L21 12 M12 3 C7 8 7 16 12 21 C17 16 17 8 12 3")
    val float = icon("float", "M11 4 C1 4 1 20 11 20 C16 20 19 17 19 14 M14 3 L21 3 L21 10 M21 3 L12 12")
    val move = icon("move", "M12 3 L12 21 M3 12 L21 12 M9 6 L12 3 L15 6 M9 18 L12 21 L15 18 M6 9 L3 12 L6 15 M18 9 L21 12 L18 15")
    val backdrop = icon("backdrop", "M3 5 L21 5 L21 19 L3 19 Z M3 16 L9 10 L14 15 L17 12 L21 16 M15.5 8 C16.9 8 16.9 10 15.5 10 C14.1 10 14.1 8 15.5 8 Z")
    val sheet = icon("sheet", "M4 3 L20 3 L20 21 L4 21 Z M7 8 L17 8 M7 12 L17 12 M7 16 L17 16")

    private fun filled(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(path), fill = SolidColor(Color.Black),
    ).build()

    /** The part of each pen that wears the colour it writes with, drawn under its outline. */
    private val fills by lazy {
        mapOf(
            ink to filled("inkFill", "M8.5 3 L15.5 3 L15.5 6.5 C16.5 9 18 11 18 13 L12 21.5 L6 13 C6 11 7.5 9 8.5 6.5 Z"),
            ballpoint to filled("ballpointFill", "M16 3 L21 8 L10 19 L5 14 Z"),
            pencil to filled("pencilFill", "M8 3 L16 3 L16 16 L8 16 Z"),
            ruqaa to filled("ruqaaFill", "M15 3 L21 9 L13 17 L7 11 Z"),
            thuluth to filled("thuluthFill", "M15 3 L21 9 L13 17 L7 11 Z"),
            calligraphy to filled("calligraphyFill", "M15 3 L21 9 L13 17 L7 11 Z"),
            highlighter to filled("highlighterFill", "M15 2.5 L20.5 8 L12.5 16 L7 10.5 Z"),
        )
    }

    fun fillOf(icon: ImageVector): ImageVector? = fills[icon]
    val lasso = icon("lasso", "M12 4 C18 4 21 7 21 10 C21 14 16 16 11 16 C6 16 3 13 3 10 C3 7 6 4 12 4 Z M7 15 C5 17 8 19 7 22")
    val recognise = icon("recognise", "M3 8 L3 3 L8 3 M16 3 L21 3 L21 8 M21 16 L21 21 L16 21 M8 21 L3 21 L3 16 M7 7 L14 7 L14 14 L7 14 Z")
    val shapes = icon("shapes", "M3 13 L11 13 L11 21 L3 21 Z M17 13 C19 13 21 15 21 17 C21 19 19 21 17 21 C15 21 13 19 13 17 C13 15 15 13 17 13 Z M12 3 L16 10 L8 10 Z")
    val undo = icon("undo", "M9 5 L4 10 L9 15 M4 10 L15 10 C22 10 22 20 15 20 L11 20")
    val redo = icon("redo", "M15 5 L20 10 L15 15 M20 10 L9 10 C2 10 2 20 9 20 L13 20")
    val laser = icon("laser", "M4 20 L13 11 M16 8 L16.1 8 M16 2 L16 4 M22 8 L20 8 M20.5 3.5 L19 5 M20.5 12.5 L19 11 M11.5 3.5 L13 5")
    val snip = icon("snip", "M4 4 L8 4 M12 4 L16 4 M20 4 L20 8 M20 12 L20 16 M4 8 L4 12 M4 16 L4 20 L8 20 M12 20 L20 20")
    val back = icon("back", "M9 5 L16 12 L9 19")
    val previous = icon("previous", "M15 5 L8 12 L15 19")
    val next = icon("next", "M9 5 L16 12 L9 19")
    val fullscreen = icon("fullscreen", "M4 9 L4 4 L9 4 M15 4 L20 4 L20 9 M20 15 L20 20 L15 20 M9 20 L4 20 L4 15")
    val finger = icon("finger", "M9 11 L9 5 C9 3.5 12 3.5 12 5 L12 10 M12 9 C12 7.5 15 7.5 15 9 L15 11 M15 10 C15 8.5 18 8.5 18 10 L18 15 C18 19 15 21 12 21 C9 21 7 19 6 16 L4 12 C3.5 10.5 5.5 10 6.5 11.5 L9 14")
    val addPage = icon("addPage", "M6 3 L14 3 L19 8 L19 21 L6 21 Z M14 3 L14 8 L19 8 M12.5 11 L12.5 18 M9 14.5 L16 14.5")
    val present = icon("present", "M7 4 L20 12 L7 20 Z")
    val chevUp = icon("chevUp", "M6 15 L12 9 L18 15")
    val chevDown = icon("chevDown", "M6 9 L12 15 L18 9")
    val dots = icon("dots", "M12 5 L12 5.1 M12 12 L12 12.1 M12 19 L12 19.1")
    val share = icon("share", "M12 4 L12 15 M7.5 8.5 L12 4 L16.5 8.5 M6 12 L4.5 12 L4.5 20 L19.5 20 L19.5 12 L18 12")
    val settings = icon("settings", "M4 7 L20 7 M4 17 L20 17 M9 4 L9 10 M15 14 L15 20")
    val tidy = icon("tidy", "M5 3 L14 3 L19 8 L19 21 L5 21 Z M14 3 L14 8 L19 8 M8 14 L11 17 L16 11")
    val style = icon("style", "M5 20 L12 4 L19 20 M8 14 L16 14")
    val type = icon("type", "M5 5 L19 5 M12 5 L12 20")
    val folder = icon("folder", "M3 6 L9 6 L11 8 L21 8 L21 19 L3 19 Z")
    val box = icon("box", "M3 10 L21 10 L20 20 L4 20 Z M8 10 L8 5 L16 5 L16 10")
    val ai = icon("ai", "M12 3 L14 10 L21 12 L14 14 L12 21 L10 14 L3 12 L10 10 Z")
    val lockOpen = icon("lockOpen", "M5 11 L19 11 L19 21 L5 21 Z M8 11 L8 7 C8 2 16 2 16 6")
    val lockPan = icon("lockPan", "M5 11 L19 11 L19 21 L5 21 Z M8 11 L8 7 C8 2 16 2 16 7")
    val lockFull = icon("lockFull", "M5 11 L19 11 L19 21 L5 21 Z M8 11 L8 7 C8 2 16 2 16 7 L16 11")
    val star = icon("star", "M12 3.5 L14.6 9 L20.5 9.7 L16.1 13.8 L17.3 19.7 L12 16.7 L6.7 19.7 L7.9 13.8 L3.5 9.7 L9.4 9 Z")
    val plus = icon("plus", "M12 5 L12 19 M5 12 L19 12")
}

/** An icon whose pen part is filled with [ink]; the outline keeps [tint], so even black ink shows on a dark bar. */
@Composable
fun InkIcon(icon: ImageVector, name: String?, modifier: Modifier, tint: Color, ink: Color?) = Box(modifier) {
    val fill = Icons.fillOf(icon)
    if (ink != null && fill != null) Icon(fill, null, Modifier.fillMaxSize(), tint = ink.copy(alpha = 1f))
    Icon(icon, name, Modifier.fillMaxSize(), tint = tint)
}
