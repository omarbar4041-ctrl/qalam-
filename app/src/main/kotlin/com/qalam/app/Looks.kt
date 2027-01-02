package com.qalam.app

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** One colour set: two accents, the background from top to bottom, and the text on it. */
data class Palette(val name: String, val a: Color, val b: Color, val top: Color, val bottom: Color, val ink: Color) {
    val dark get() = top.luminance() < 0.35f

    /** The same colours for night: the background sinks, the accents stay. */
    fun atNight(): Palette = if (dark) this else copy(
        top = a.copy(alpha = 0.10f).compositeOver(Color(0xFF101117)),
        bottom = b.copy(alpha = 0.10f).compositeOver(Color(0xFF101117)),
        ink = Color(0xFFEDEEF4),
    )
}

/** Text that can be read on [fill]. */
fun on(fill: Color) = if (fill.luminance() > 0.45f) Color(0xFF15161C) else Color.White

enum class Style { AURORA, PAPER, SHELF, NEON, MINIMAL, GLASS, BLUEPRINT, BUBBLES, ROYAL, WAVES }

/** One of the ten designs of the notebooks screen. [corner] is the rounding of covers, in dp. */
class Look(val style: Style, val name: String, val corner: Int, val font: FontFamily, val palettes: List<Palette>)

private fun p(name: String, a: Long, b: Long, top: Long, bottom: Long, ink: Long = 0xFF1B1D29) =
    Palette(name, Color(a), Color(b), Color(top), Color(bottom), Color(ink))

private const val PALE = 0xFFF2F3FA

val looks = listOf(
    Look(Style.AURORA, "شفق", 22, FontFamily.Default, listOf(
        p("مرجاني وبنفسجي", 0xFFFF6B4A, 0xFF7B61FF, 0xFFF8F7FF, 0xFFECEFFB),
        p("محيط", 0xFF0091D5, 0xFF00A99D, 0xFFF3FBFD, 0xFFE3F3F7),
        p("وردي", 0xFFE83E8C, 0xFF9C42D9, 0xFFFFF5FA, 0xFFF8E9F7),
        p("ليل", 0xFFFF6B4A, 0xFF7B61FF, 0xFF0B0C14, 0xFF15111F, PALE),
    )),
    Look(Style.PAPER, "دفتر ورق", 6, FontFamily.Serif, listOf(
        p("كريمي", 0xFFA23B2A, 0xFF27548A, 0xFFFBF5E6, 0xFFF4EBD3, 0xFF33291C),
        p("أبيض", 0xFF1D4ED8, 0xFFD6336C, 0xFFFFFFFF, 0xFFF7F8FA),
        p("أخضر هادئ", 0xFF2F6B4F, 0xFF8A5A2B, 0xFFF1F6EC, 0xFFE4EDDD, 0xFF23301F),
        p("ورق أسود", 0xFFF2B950, 0xFF6FB1D9, 0xFF17181B, 0xFF1F2024, PALE),
    )),
    Look(Style.SHELF, "مكتبة خشب", 4, FontFamily.Serif, listOf(
        p("بلوط", 0xFF8B5A2B, 0xFF3F6B45, 0xFFF3E3C8, 0xFFE5CBA2, 0xFF3A2410),
        p("جوز", 0xFFC68B59, 0xFF7E9F6B, 0xFF2E1D12, 0xFF20130B, 0xFFF6E7D2),
        p("خشب أبيض", 0xFFB08968, 0xFF5B7DB1, 0xFFF7F3EE, 0xFFEDE5DB),
        p("ماهوجني", 0xFFD9774F, 0xFFC9A227, 0xFF3B1414, 0xFF250B0B, 0xFFFBE9DC),
    )),
    Look(Style.NEON, "نيون", 4, FontFamily.Monospace, listOf(
        p("سماوي", 0xFF00F0FF, 0xFFFF2BD6, 0xFF07070D, 0xFF0D0B1E, PALE),
        p("أخضر", 0xFF39FF14, 0xFF00E5FF, 0xFF030A05, 0xFF07150C, PALE),
        p("برتقالي", 0xFFFF9F1C, 0xFFFF3864, 0xFF0E0704, 0xFF1C0C08, PALE),
        p("بنفسجي", 0xFFB967FF, 0xFF01CDFE, 0xFF0C0618, 0xFF170B2E, PALE),
    )),
    Look(Style.MINIMAL, "بسيط", 10, FontFamily.Default, listOf(
        p("أبيض وأسود", 0xFF2E7D74, 0xFF3F8F86, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF111111),
        p("رملي", 0xFF7A5C3E, 0xFFB08D6A, 0xFFF6F1E9, 0xFFF6F1E9),
        p("أزرق", 0xFF2451B7, 0xFF5B7FD6, 0xFFF5F7FC, 0xFFF5F7FC),
        p("أسود", 0xFFFFFFFF, 0xFFBBBBBB, 0xFF000000, 0xFF000000, PALE),
    )),
    Look(Style.GLASS, "زجاج", 28, FontFamily.Default, listOf(
        p("غروب", 0xFFD9377A, 0xFF6D3BD1, 0xFFFF9A6B, 0xFF7B4BE0, 0xFFFFFFFF),
        p("بحر", 0xFF0077B6, 0xFF00806A, 0xFF0096C7, 0xFF023E8A, 0xFFFFFFFF),
        p("غابة", 0xFF2D6A4F, 0xFF1B7A8C, 0xFF40916C, 0xFF081C15, 0xFFFFFFFF),
        p("توت", 0xFFB5179E, 0xFF4361EE, 0xFF7209B7, 0xFF240046, 0xFFFFFFFF),
    )),
    Look(Style.BLUEPRINT, "مخطط هندسي", 2, FontFamily.Monospace, listOf(
        p("أزرق", 0xFFFFD166, 0xFF8ECAE6, 0xFF0B3D7A, 0xFF082C59, PALE),
        p("سبورة", 0xFFFFE08A, 0xFF9BE7C0, 0xFF1F4D3A, 0xFF163A2B, PALE),
        p("رصاصي", 0xFFFF8A65, 0xFF90CAF9, 0xFF2B2F36, 0xFF1F2228, PALE),
        p("ورق رسم", 0xFF0B5FA5, 0xFFD1495B, 0xFFF4F8FC, 0xFFEAF1F8),
    )),
    Look(Style.BUBBLES, "فقاعات", 40, FontFamily.Default, listOf(
        p("حلوى", 0xFFE5487D, 0xFF1C9CD8, 0xFFFFF0F6, 0xFFEAF6FF),
        p("ليمون", 0xFFE08A00, 0xFF4C9A2A, 0xFFFFFBE6, 0xFFF0FADF),
        p("عنب", 0xFF7B3FE4, 0xFFD6409F, 0xFFF4EEFF, 0xFFFBEAF6),
        p("أعماق", 0xFF4CC9F0, 0xFFF72585, 0xFF0A1128, 0xFF001F54, PALE),
    )),
    Look(Style.ROYAL, "ملكي", 8, FontFamily.Serif, listOf(
        p("كحلي وذهبي", 0xFFD4AF37, 0xFFF3D98B, 0xFF0E1530, 0xFF080C1D, 0xFFF7EFD8),
        p("عنابي", 0xFFE0B458, 0xFFF4D99A, 0xFF3A0B1A, 0xFF22050F, 0xFFFBEFDD),
        p("زمردي", 0xFFD9B44A, 0xFFEFD98F, 0xFF06332A, 0xFF031D18, 0xFFF3F0DC),
        p("عاجي", 0xFF9A7617, 0xFF6E5310, 0xFFFBF7EC, 0xFFF2EAD3, 0xFF2D2510),
    )),
    Look(Style.WAVES, "موجات", 18, FontFamily.Default, listOf(
        p("فيروزي", 0xFF008C95, 0xFF3A5FCD, 0xFFF2FCFC, 0xFFE6F6F8),
        p("شروق", 0xFFF05D23, 0xFFD7263D, 0xFFFFF8F2, 0xFFFDEDE3),
        p("خزامى", 0xFF6A4C93, 0xFF1982C4, 0xFFF8F5FD, 0xFFEEE9F8),
        p("محيط ليلي", 0xFF2EC4B6, 0xFF5E60CE, 0xFF06141F, 0xFF0A2233, PALE),
    )),
)

/** Everything Material draws on the screen (chips, fields, menus, dialogs) follows the palette. */
fun schemeOf(p: Palette) = run {
    val panel = p.ink.copy(alpha = 0.07f).compositeOver(if (p.dark) p.top else Color.White)
    val base = if (p.dark) darkColorScheme() else lightColorScheme()
    val text = if (p.dark) Color(0xFFEDEEF4) else Color(0xFF1B1D29)
    base.copy(
        primary = p.a, onPrimary = on(p.a),
        secondaryContainer = p.a.copy(alpha = 0.22f).compositeOver(panel), onSecondaryContainer = text,
        background = p.top, onBackground = p.ink, surface = p.top, onSurface = p.ink,
        surfaceVariant = panel, onSurfaceVariant = p.ink.copy(alpha = 0.75f),
        surfaceContainer = panel, surfaceContainerHigh = panel, surfaceContainerHighest = panel,
        outline = p.ink.copy(alpha = 0.45f), outlineVariant = p.ink.copy(alpha = 0.2f),
    )
}

/** Paints the background that gives each design its character. */
fun DrawScope.backdrop(style: Style, p: Palette) {
    val w = size.width
    val h = size.height
    fun glow(color: Color, x: Float, y: Float, r: Float) =
        drawRect(Brush.radialGradient(listOf(color, Color.Transparent), center = Offset(x, y), radius = r))
    drawRect(Brush.verticalGradient(listOf(p.top, p.bottom)))
    val strength = if (p.dark) 0.30f else 0.20f
    when (style) {
        Style.AURORA -> {
            glow(p.a.copy(alpha = strength), w * 0.92f, 0f, w * 0.75f)
            glow(p.b.copy(alpha = strength), 0f, h * 0.4f, w * 0.85f)
        }
        Style.PAPER -> {
            var y = 34.dp.toPx()
            while (y < h) {
                drawLine(p.b.copy(alpha = 0.16f), Offset(0f, y), Offset(w, y), 1.dp.toPx())
                y += 34.dp.toPx()
            }
            val margin = w - 18.dp.toPx()
            drawLine(p.a.copy(alpha = 0.5f), Offset(margin, 0f), Offset(margin, h), 2.dp.toPx())
        }
        Style.SHELF -> {
            var x = 0f
            var i = 0
            val board = w / 9
            while (x < w) {
                drawRect(p.a.copy(alpha = if (i % 2 == 0) 0.10f else 0.04f), Offset(x, 0f), Size(board, h))
                drawLine(p.ink.copy(alpha = 0.10f), Offset(x, 0f), Offset(x, h), 1.dp.toPx())
                x += board
                i++
            }
        }
        Style.NEON -> {
            val horizon = h * 0.62f
            glow(p.b.copy(alpha = 0.28f), w / 2, horizon, w * 0.7f)
            var gap = 8.dp.toPx()
            var y = horizon
            while (y < h) {
                drawLine(p.a.copy(alpha = 0.22f), Offset(0f, y), Offset(w, y), 1.dp.toPx())
                y += gap
                gap *= 1.25f
            }
            for (i in -8..8) drawLine(p.a.copy(alpha = 0.18f), Offset(w / 2 + i * w / 28, horizon), Offset(w / 2 + i * w / 6, h), 1.dp.toPx())
        }
        Style.MINIMAL -> Unit
        Style.GLASS -> {
            drawCircle(Color.White.copy(alpha = 0.14f), w * 0.34f, Offset(w * 0.9f, h * 0.12f))
            drawCircle(p.a.copy(alpha = 0.45f), w * 0.28f, Offset(w * 0.08f, h * 0.55f))
            drawCircle(Color.White.copy(alpha = 0.10f), w * 0.42f, Offset(w * 0.65f, h * 0.95f))
        }
        Style.BLUEPRINT -> {
            val step = 24.dp.toPx()
            var i = 0
            while (i * step < maxOf(w, h)) {
                val line = p.ink.copy(alpha = if (i % 5 == 0) 0.16f else 0.07f)
                drawLine(line, Offset(i * step, 0f), Offset(i * step, h), 1.dp.toPx())
                drawLine(line, Offset(0f, i * step), Offset(w, i * step), 1.dp.toPx())
                i++
            }
        }
        Style.BUBBLES -> repeat(22) { i ->
            val x = ((i * 0.618f) % 1f) * w
            val y = ((i * 0.377f + 0.11f) % 1f) * h
            val r = (14 + (i * 37) % 60).dp.toPx()
            drawCircle((if (i % 2 == 0) p.a else p.b).copy(alpha = 0.12f), r, Offset(x, y))
        }
        Style.ROYAL -> {
            glow(p.a.copy(alpha = 0.16f), w / 2, 0f, w * 0.8f)
            fun frame(inset: Float, width: Float) = drawRoundRect(
                p.a.copy(alpha = 0.55f), Offset(inset, inset), Size(w - inset * 2, h - inset * 2),
                CornerRadius(10.dp.toPx()), Stroke(width),
            )
            frame(8.dp.toPx(), 2.dp.toPx())
            frame(14.dp.toPx(), 1.dp.toPx())
        }
        Style.WAVES -> {
            fun wave(y: Float, height: Float, color: Color) = drawPath(Path().apply {
                moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, y)
                cubicTo(w * 0.72f, y + height, w * 0.38f, y - height, 0f, y + height * 0.4f)
                close()
            }, color)
            wave(h * 0.24f, h * 0.07f, p.b.copy(alpha = 0.18f))
            wave(h * 0.18f, h * 0.06f, p.a.copy(alpha = 0.22f))
        }
    }
}

/** What is drawn over a notebook cover to make it belong to its design. */
fun DrawScope.coverTrim(style: Style, p: Palette, corner: Float) {
    val w = size.width
    val h = size.height
    fun border(color: Color, width: Float, inset: Float = 0f) = drawRoundRect(
        color, Offset(inset + width / 2, inset + width / 2), Size(w - inset * 2 - width, h - inset * 2 - width),
        CornerRadius((corner - inset).coerceAtLeast(0f)), Stroke(width),
    )
    when (style) {
        Style.AURORA, Style.SHELF -> border(p.ink.copy(alpha = 0.10f), 1.dp.toPx())
        Style.PAPER -> {
            val spine = 12.dp.toPx()
            drawRect(p.a, Offset(w - spine, 0f), Size(spine, h))
            drawLine(Color.White.copy(alpha = 0.6f), Offset(w - spine - 3.dp.toPx(), 0f), Offset(w - spine - 3.dp.toPx(), h), 1.dp.toPx())
        }
        Style.NEON -> {
            border(p.a.copy(alpha = 0.35f), 7.dp.toPx())
            border(p.a, 2.dp.toPx())
        }
        Style.MINIMAL -> border(Color(0xFF888888).copy(alpha = 0.5f), 1.dp.toPx())
        Style.GLASS -> border(Color.White.copy(alpha = 0.55f), 6.dp.toPx())
        Style.BLUEPRINT -> {
            border(p.a, 1.5.dp.toPx())
            val t = 16.dp.toPx()
            listOf(Offset(0f, 0f), Offset(w, 0f), Offset(0f, h), Offset(w, h)).forEach { c ->
                val sx = if (c.x == 0f) 1 else -1
                val sy = if (c.y == 0f) 1 else -1
                drawLine(p.a, c, Offset(c.x + sx * t, c.y), 5.dp.toPx())
                drawLine(p.a, c, Offset(c.x, c.y + sy * t), 5.dp.toPx())
            }
        }
        Style.BUBBLES -> border(p.a.copy(alpha = 0.55f), 4.dp.toPx())
        Style.ROYAL -> {
            border(p.a, 3.dp.toPx())
            border(p.a.copy(alpha = 0.8f), 1.dp.toPx(), 7.dp.toPx())
        }
        Style.WAVES -> drawPath(Path().apply {
            moveTo(0f, h * 0.86f)
            cubicTo(w * 0.3f, h * 0.76f, w * 0.65f, h * 0.96f, w, h * 0.83f)
            lineTo(w, h); lineTo(0f, h); close()
        }, p.a.copy(alpha = 0.75f))
    }
}
