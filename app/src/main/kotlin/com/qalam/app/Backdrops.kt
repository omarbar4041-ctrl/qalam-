package com.qalam.app

import android.graphics.*
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * The ready-made backgrounds. All of them are drawn by the app itself, so they stay sharp at any zoom
 * and add nothing to its size.
 *
 * A paper ([figure] false) is ruling that runs across whatever area it is given. A figure ([figure] true)
 * is a drawing 1000 units wide and [aspect] times as high: fitted whole on a sheet, repeated on an endless page.
 */
class Backdrop(
    val id: String, val name: String, val group: String,
    /** The colour of the sheet it comes on; 0 leaves the page's own. */
    val base: Int = 0,
    val figure: Boolean = false,
    val aspect: Float = 0.625f,
    val paint: Pen.(RectF) -> Unit,
)

/** A few short ways of drawing, so each background stays a few lines. */
class Pen(val canvas: Canvas, val dark: Boolean) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The colour of ordinary ruling, light on a dark sheet. */
    val rule get() = if (dark) Color.argb(120, 255, 255, 255) else Color.rgb(176, 194, 218)
    val ink get() = if (dark) Color.argb(220, 255, 255, 255) else Color.rgb(70, 78, 92)

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int = rule, width: Float = 1.2f, dash: Float = 0f) {
        p.style = Paint.Style.STROKE
        p.color = color
        p.strokeWidth = width
        p.pathEffect = if (dash > 0f) DashPathEffect(floatArrayOf(dash, dash), 0f) else null
        canvas.drawLine(x1, y1, x2, y2, p)
        p.pathEffect = null
    }

    fun box(x: Float, y: Float, w: Float, h: Float, fill: Int = 0, edge: Int = 0, round: Float = 0f, width: Float = 2f) {
        if (fill != 0) {
            p.style = Paint.Style.FILL
            p.color = fill
            canvas.drawRoundRect(x, y, x + w, y + h, round, round, p)
        }
        if (edge != 0) {
            p.style = Paint.Style.STROKE
            p.color = edge
            p.strokeWidth = width
            canvas.drawRoundRect(x, y, x + w, y + h, round, round, p)
        }
    }

    fun dot(x: Float, y: Float, r: Float, fill: Int = 0, edge: Int = 0, width: Float = 2f) {
        if (fill != 0) {
            p.style = Paint.Style.FILL
            p.color = fill
            canvas.drawCircle(x, y, r, p)
        }
        if (edge != 0) {
            p.style = Paint.Style.STROKE
            p.color = edge
            p.strokeWidth = width
            canvas.drawCircle(x, y, r, p)
        }
    }

    fun shape(path: Path, fill: Int = 0, edge: Int = 0, width: Float = 2f) {
        if (fill != 0) {
            p.style = Paint.Style.FILL
            p.color = fill
            canvas.drawPath(path, p)
        }
        if (edge != 0) {
            p.style = Paint.Style.STROKE
            p.color = edge
            p.strokeWidth = width
            p.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(path, p)
        }
    }

    fun polygon(vararg xy: Float) = Path().apply {
        moveTo(xy[0], xy[1])
        var i = 2
        while (i < xy.size) { lineTo(xy[i], xy[i + 1]); i += 2 }
        close()
    }

    /** Words centred on [x]. */
    fun words(text: String, x: Float, y: Float, size: Float, color: Int = ink, bold: Boolean = false) {
        p.style = Paint.Style.FILL
        p.color = color
        p.textSize = size
        p.textAlign = Paint.Align.CENTER
        p.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        canvas.drawText(text, x, y, p)
    }

    /** Lines across [r] every [gap], counted from the top of the page so neighbouring areas meet. */
    fun rows(r: RectF, gap: Float, color: Int = rule, width: Float = 1.2f, offset: Float = 0f, dash: Float = 0f) {
        val step = Backdrops.thinned(r.height(), gap)
        var y = ceil((r.top - offset) / step) * step + offset
        while (y <= r.bottom) { line(r.left, y, r.right, y, color, width, dash); y += step }
    }

    fun columns(r: RectF, gap: Float, color: Int = rule, width: Float = 1.2f) {
        val step = Backdrops.thinned(r.width(), gap)
        var x = ceil(r.left / step) * step
        while (x <= r.right) { line(x, r.top, x, r.bottom, color, width); x += step }
    }

    /** Five-line staves, each [step] apart. */
    fun staves(r: RectF, step: Float = 150f, color: Int = ink) {
        var top = floor(r.top / step) * step + 45f
        while (top < r.bottom) {
            for (i in 0..4) line(r.left + 30f, top + i * 15f, r.right - 30f, top + i * 15f, color, 1.3f)
            top += step
        }
    }
}

private fun rgb(v: Long) = (0xFF000000 or v).toInt()

private val RED = rgb(0xE5483F)
private val BLUE = rgb(0x2F7FD6)
private val GREEN = rgb(0x3BA55C)
private val ORANGE = rgb(0xF59A23)
private val PURPLE = rgb(0x8E5BC4)
private val YELLOW = rgb(0xF6C833)
private val SOFT = rgb(0xEEF2F8)
private val BOARD = rgb(0x0B6B12)
private val tints = listOf(RED, ORANGE, YELLOW, GREEN, BLUE, PURPLE)

/** A stack of ruled cards on a wooden desk. */
private fun Pen.card(dark: Boolean = false) {
    var x = 0f
    while (x < 1000f) { line(x, 0f, x + 20f, 625f, rgb(0xE3CDAA), 26f); x += 90f }
    for (k in 2 downTo 0) box(70f + k * 7, 45f + k * 12, 850f, 510f, rgb(0xFDFCF8), rgb(0xD8D3C8), 8f, 1.5f)
    line(72f, 130f, 918f, 130f, rgb(0xE79A9A), 2f)
    var y = 170f
    while (y < 540f) { line(72f, y, 918f, y, rgb(0xC9D8EA), 1.5f); y += 36f }
}

/** The dots and rays behind a comic bubble. */
private fun Pen.rays(ray: Int) {
    for (k in 0 until 18) {
        val a = k * 2 * PI.toFloat() / 18
        val b = a + 0.14f
        shape(polygon(500f, 312f, 500f + 900 * cos(a), 312f + 900 * sin(a), 500f + 900 * cos(b), 312f + 900 * sin(b)), ray)
    }
}

/** A table of [rows] by [columns], with its top row shaded and named. */
private fun Pen.table(x: Float, y: Float, w: Float, h: Float, rows: Int, columns: Int, heads: List<String>) {
    box(x, y, w, h / rows, SOFT)
    for (i in 0..rows) line(x, y + i * h / rows, x + w, y + i * h / rows, ink, 1.6f)
    for (i in 0..columns) line(x + i * w / columns, y, x + i * w / columns, y + h, ink, 1.6f)
    // Arabic reads from the right, so the first name goes in the right-hand column
    heads.forEachIndexed { i, t -> words(t, x + w - (i + 0.5f) * w / columns, y + h / rows / 2 + 9f, 26f, bold = true) }
}

private val elements = ("H He Li Be B C N O F Ne Na Mg Al Si P S Cl Ar K Ca Sc Ti V Cr Mn Fe Co Ni Cu Zn Ga Ge As Se Br Kr " +
    "Rb Sr Y Zr Nb Mo Tc Ru Rh Pd Ag Cd In Sn Sb Te I Xe Cs Ba La Ce Pr Nd Pm Sm Eu Gd Tb Dy Ho Er Tm Yb Lu Hf Ta W Re Os Ir Pt Au Hg " +
    "Tl Pb Bi Po At Rn Fr Ra Ac Th Pa U Np Pu Am Cm Bk Cf Es Fm Md No Lr Rf Db Sg Bh Hs Mt Ds Rg Cn Nh Fl Mc Lv Ts Og").split(' ')

/** Column and row of element number [n] in the usual table. */
private fun place(n: Int): Pair<Int, Int> = when {
    n == 1 -> 0 to 0
    n == 2 -> 17 to 0
    n <= 18 -> {
        val start = if (n <= 10) 3 else 11
        val i = n - start
        (if (i < 2) i else i + 10) to (if (n <= 10) 1 else 2)
    }
    n <= 36 -> n - 19 to 3
    n <= 54 -> n - 37 to 4
    n in 57..71 -> n - 57 + 2 to 8
    n in 89..103 -> n - 89 + 2 to 9
    n < 57 -> n - 55 to 5
    n <= 86 -> n - 72 + 3 to 5
    n < 89 -> n - 87 to 6
    else -> n - 104 + 3 to 6
}

object Backdrops {
    val all: List<Backdrop> = listOf(
        // papers
        Backdrop("yellow", "ورق أصفر مسطر", "ورق", base = rgb(0xF7E98E)) { r ->
            rows(r, 46f, rgb(0xC9B968)); line(90f, r.top, 90f, r.bottom, rgb(0xE08A6A), 2f)
        },
        Backdrop("lined", "ورق مسطر بهامش", "ورق") { r -> rows(r, 46f); line(905f, r.top, 905f, r.bottom, rgb(0xE79A9A), 2f) },
        Backdrop("squares", "مربعات", "ورق") { r -> rows(r, 40f); columns(r, 40f) },
        Backdrop("graph", "رسم بياني", "ورق") { r ->
            rows(r, 10f, rgb(0xD5E2F5), 0.7f); columns(r, 10f, rgb(0xD5E2F5), 0.7f)
            rows(r, 50f, rgb(0x7F9CCB), 1.3f); columns(r, 50f, rgb(0x7F9CCB), 1.3f)
        },
        Backdrop("dots", "ورق منقّط", "ورق") { r ->
            // very far out every other dot is left out, and the rest are drawn bigger, so they never vanish
            var step = 40f
            while (r.width() * r.height() / (step * step) > 30000f) step *= 2f
            var y = ceil(r.top / step) * step
            while (y <= r.bottom) {
                var x = ceil(r.left / step) * step
                while (x <= r.right) { dot(x, y, 2.2f * step / 40f, rule); x += step }
                y += step
            }
        },
        Backdrop("handwriting", "تعليم الخط (أربعة سطور)", "ورق", base = rgb(0xF9DF6B)) { r ->
            val step = 130f
            var y = floor(r.top / step) * step + 30f
            while (y < r.bottom) {
                line(r.left, y, r.right, y, rgb(0x7B7350), 1.3f)
                line(r.left, y + 30f, r.right, y + 30f, rgb(0x7B7350), 1.3f, 14f)
                line(r.left, y + 60f, r.right, y + 60f, rgb(0x7B7350), 1.8f)
                line(r.left, y + 90f, r.right, y + 90f, rgb(0x7B7350), 1.3f, 14f)
                y += step
            }
        },
        Backdrop("arabic", "سطور الخط العربي", "ورق") { r ->
            rows(r, 110f, rgb(0xD9A8A8), 2f, offset = 80f)
            rows(r, 110f, rule, 1f, offset = 45f, dash = 9f)
            rows(r, 110f, rule, 1f, offset = 110f)
        },
        Backdrop("cornell", "ملاحظات كورنيل", "ورق", figure = true, aspect = 1.414f) {
            var y = 190f
            while (y < 1120f) { line(40f, y, 960f, y); y += 46f }
            line(40f, 140f, 960f, 140f, ink, 2.5f); line(720f, 140f, 720f, 1140f, ink, 2.5f); line(40f, 1140f, 960f, 1140f, ink, 2.5f)
            words("العنوان والتاريخ", 850f, 110f, 30f, bold = true); words("الأسئلة", 840f, 175f, 24f)
            words("الملاحظات", 380f, 175f, 24f); words("الخلاصة", 880f, 1185f, 28f, bold = true)
        },
        // boards
        Backdrop("board", "سبورة خضراء", "سبورة", base = BOARD) { },
        Backdrop("board_lines", "سبورة مسطرة", "سبورة", base = BOARD) { r -> rows(r, 80f); rows(r, 80f, offset = 14f) },
        Backdrop("board_squares", "سبورة مربعات", "سبورة", base = BOARD) { r -> rows(r, 40f); columns(r, 40f) },
        Backdrop("board_music", "سبورة نوتة", "سبورة", base = BOARD) { r -> staves(r) },
        Backdrop("blackboard", "سبورة سوداء", "سبورة", base = rgb(0x1A1A1A)) { },
        // mathematics
        Backdrop("axes", "محاور إحداثية", "رياضيات", figure = true, aspect = 1f) {
            var v = 50f
            while (v <= 950f) { line(v, 50f, v, 950f); line(50f, v, 950f, v); v += 45f }
            line(30f, 500f, 970f, 500f, ink, 3f); line(500f, 30f, 500f, 970f, ink, 3f)
            shape(polygon(985f, 500f, 960f, 488f, 960f, 512f), ink); shape(polygon(500f, 15f, 488f, 40f, 512f, 40f), ink)
            for (i in -10..10) if (i != 0) {
                words("$i", 500f + i * 45f, 522f, 15f); words("$i", 482f, 505f - i * 45f, 15f)
            }
            words("س", 975f, 535f, 28f); words("ص", 530f, 35f, 28f)
        },
        Backdrop("numberline", "خط الأعداد", "رياضيات", figure = true, aspect = 0.3f) {
            line(20f, 150f, 980f, 150f, ink, 4f)
            for (i in -10..10) {
                val x = 500f + i * 45f
                line(x, 132f, x, 168f, ink, 2.5f); words("$i", x, 205f, 22f)
            }
        },
        Backdrop("times", "جدول الضرب", "رياضيات", figure = true) {
            val cw = 90f
            val ch = 58f
            for (row in 0..9) for (col in 0..9) {
                val x = 50f + col * cw
                val y = 22f + row * ch
                val head = if (row == 0) col else row
                box(x, y, cw, ch, if (row == 0 || col == 0) tints[head % 6] else Color.WHITE, rgb(0xC9CFDA), width = 1.5f)
                if (row + col > 0) words("${maxOf(row, 1) * maxOf(col, 1)}", x + cw / 2, y + ch / 2 + 9f, 26f,
                    if (row == 0 || col == 0) Color.WHITE else ink, row == 0 || col == 0)
            }
        },
        Backdrop("division", "القسمة المطوّلة", "رياضيات", figure = true) {
            fun square(x: Float, y: Float) = box(x, y, 46f, 46f, edge = BLUE, width = 3f)
            fun round(x: Float, y: Float) = dot(x + 23f, y + 23f, 24f, edge = ORANGE, width = 3f)
            fun triangle(x: Float, y: Float) = shape(polygon(x + 23f, y, x + 48f, y + 46f, x - 2f, y + 46f), edge = YELLOW, width = 3f)
            square(400f, 30f); round(465f, 30f); triangle(530f, 30f)
            line(380f, 92f, 600f, 92f, ink, 3f); line(380f, 92f, 355f, 165f, ink, 3f)
            square(400f, 105f); round(465f, 105f); triangle(530f, 105f)
            shape(polygon(300f, 105f, 325f, 123f, 315f, 152f, 285f, 152f, 275f, 123f), edge = GREEN, width = 3f)
            square(400f, 170f); line(360f, 195f, 385f, 195f, ink, 3f); line(380f, 235f, 600f, 235f, ink, 3f)
            square(400f, 250f); round(465f, 250f); round(400f, 320f); round(465f, 320f)
            line(360f, 345f, 385f, 345f, ink, 3f); line(380f, 385f, 600f, 385f, ink, 3f)
            round(465f, 400f); triangle(530f, 400f); triangle(465f, 470f); triangle(530f, 470f)
            line(420f, 495f, 445f, 495f, ink, 3f); line(380f, 535f, 600f, 535f, ink, 3f); triangle(530f, 550f)
        },
        Backdrop("fractions", "دوائر الكسور", "رياضيات", figure = true) {
            for (k in 0..7) {
                val x = 125f + (k % 4) * 250f
                val y = 170f + (k / 4) * 290f
                dot(x, y, 100f, Color.WHITE, ink, 3f)
                val parts = k + 2
                for (i in 0 until parts) {
                    val a = -PI.toFloat() / 2 + i * 2 * PI.toFloat() / parts
                    line(x, y, x + 100 * cos(a), y + 100 * sin(a), ink, 2.5f)
                }
                words("١/" + "٠١٢٣٤٥٦٧٨٩"[parts % 10], x, y + 132f, 28f)
            }
        },
        // science
        Backdrop("solar", "المجموعة الشمسية", "علوم", base = rgb(0x06245A), figure = true) {
            for (i in 1..8) dot(940f, 60f, 90f + i * 95f, edge = Color.argb(110, 255, 170, 190), width = 1.5f)
            dot(940f, 60f, 70f, ORANGE); dot(940f, 60f, 52f, YELLOW)
            val colors = listOf(0x9E9E9EL, 0xE8B45AL, 0x3D8BD6L, 0xD9603BL, 0xC89A72L, 0xD8BE86L, 0x9BD8E0L, 0x4E6FD0L)
            val sizes = listOf(14f, 22f, 25f, 18f, 52f, 44f, 32f, 31f)
            val names = listOf("عطارد", "الزهرة", "الأرض", "المريخ", "المشتري", "زحل", "أورانوس", "نبتون")
            for (i in 0..7) {
                val orbit = 185f + i * 95f
                val a = (122f + if (i % 2 == 0) 0f else 27f) * PI.toFloat() / 180
                val x = 940f + orbit * cos(a)
                val y = 60f + orbit * sin(a) * 0.95f
                dot(x, y, sizes[i], rgb(colors[i]))
                if (i == 5) line(x - 70f, y + 22f, x + 70f, y - 22f, rgb(0xEADBB0), 6f)
                words(names[i], x, y + sizes[i] + 24f, 20f, Color.WHITE)
            }
        },
        Backdrop("periodic", "الجدول الدوري", "علوم", figure = true) {
            elements.forEachIndexed { i, symbol ->
                val n = i + 1
                val (col, row) = place(n)
                val x = 14f + col * 54f
                val y = 40f + row * 54f + if (row >= 8) 16f else 0f
                val color = when {
                    n in 57..71 || n in 89..103 -> PURPLE
                    col == 17 -> BLUE
                    col == 0 && n != 1 -> RED
                    col == 1 -> ORANGE
                    col in 2..11 -> rgb(0xC07A8A)
                    else -> GREEN
                }
                box(x, y, 50f, 50f, Color.WHITE, color, 6f, 2f)
                words("$n", x + 13f, y + 14f, 11f)
                words(symbol, x + 25f, y + 38f, 22f, bold = true)
            }
        },
        Backdrop("body_cycle", "دورة من أربع مراحل", "علوم", figure = true) {
            listOf(Triple(500f, 90f, "١"), Triple(820f, 312f, "٢"), Triple(500f, 535f, "٣"), Triple(180f, 312f, "٤")).forEachIndexed { i, (x, y, n) ->
                box(x - 125f, y - 65f, 250f, 130f, Color.WHITE, tints[i], 24f, 4f)
                words(n, x + 98f, y - 30f, 24f, tints[i], true)
            }
            listOf(floatArrayOf(645f, 95f, 800f, 225f), floatArrayOf(800f, 400f, 645f, 530f), floatArrayOf(355f, 530f, 200f, 400f), floatArrayOf(200f, 225f, 355f, 95f)).forEach { (x1, y1, x2, y2) ->
                line(x1, y1, x2, y2, ink, 4f); dot(x2, y2, 9f, ink)
            }
        },
        // music
        Backdrop("music", "نوتة موسيقية", "موسيقى") { r ->
            staves(r)
            var y = floor(r.top / 150f) * 150f + 100f
            while (y < r.bottom) { words("𝄞", 55f, y + 8f, 82f); y += 150f }
        },
        Backdrop("piano", "بيانو ونوتة", "موسيقى", figure = true) {
            for (i in 0..4) line(80f, 90f + i * 26f, 920f, 90f + i * 26f, ink, 2f)
            words("𝄞", 130f, 195f, 150f)
            for (i in 0..13) box(80f + i * 60f, 320f, 60f, 240f, Color.WHITE, rgb(0x555555), 4f)
            for (i in 0..12) if (i % 7 != 2 && i % 7 != 6) box(120f + i * 60f, 320f, 40f, 145f, rgb(0x222222), round = 4f)
        },
        // sport
        Backdrop("football", "ملعب كرة قدم", "رياضة", base = rgb(0x4E7D2F), figure = true) {
            for (i in 0..9 step 2) box(40f + i * 92f, 40f, 92f, 545f, rgb(0x6B9B3D))
            val w = Color.WHITE
            box(40f, 40f, 920f, 545f, edge = w, width = 4f); line(500f, 40f, 500f, 585f, w, 4f)
            dot(500f, 312f, 80f, edge = w, width = 4f); dot(500f, 312f, 6f, w)
            box(40f, 160f, 140f, 305f, edge = w, width = 4f); box(820f, 160f, 140f, 305f, edge = w, width = 4f)
            box(40f, 240f, 55f, 145f, edge = w, width = 4f); box(905f, 240f, 55f, 145f, edge = w, width = 4f)
            dot(135f, 312f, 5f, w); dot(865f, 312f, 5f, w)
        },
        Backdrop("basketball", "ملعب كرة سلة", "رياضة", base = rgb(0xD99A55), figure = true) {
            val w = Color.WHITE
            box(40f, 40f, 920f, 545f, edge = w, width = 5f); line(500f, 40f, 500f, 585f, w, 5f)
            dot(500f, 312f, 75f, edge = w, width = 5f)
            for ((x, d) in listOf(40f to 1f, 960f to -1f)) {
                box(minOf(x, x + d * 190f), 222f, 190f, 180f, rgb(0xB8612F), w, width = 5f)
                dot(x + d * 190f, 312f, 75f, edge = w, width = 5f)
                dot(x + d * 55f, 312f, 16f, edge = w, width = 5f)
                canvas.drawArc(x - 290f, 40f, x + 290f, 585f, if (d > 0) -76f else 104f, 152f, false,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = w; strokeWidth = 5f })
            }
        },
        // organisers
        Backdrop("mindmap", "خريطة ذهنية", "تنظيم", figure = true) {
            val sides = listOf(RED to (250f to 160f), ORANGE to (250f to 460f), GREEN to (750f to 160f), BLUE to (750f to 460f))
            sides.forEach { (c, at) ->
                val (x, y) = at
                val out = if (x < 500f) -1f else 1f
                line(500f, 312f, x, y, c, 4f)
                for (i in -1..1) {
                    line(x, y, x + out * 90f, y + i * 70f, c, 2.5f)
                    box(x + out * 90f - if (out < 0) 140f else 0f, y + i * 70f - 26f, 140f, 52f, Color.WHITE, c, 12f, 3f)
                }
                box(x - 80f, y - 34f, 160f, 68f, Color.WHITE, c, 16f, 4f)
            }
            box(400f, 272f, 200f, 80f, BLUE, round = 20f)
            words("الفكرة", 500f, 325f, 34f, Color.WHITE, true)
        },
        Backdrop("hats", "قبعات التفكير الست", "تنظيم", figure = true) {
            val hats = listOf(Color.WHITE to "المعلومات", RED to "المشاعر", rgb(0x222222) to "السلبيات", YELLOW to "الإيجابيات", GREEN to "الإبداع", BLUE to "التنظيم")
            hats.forEachIndexed { i, (c, name) ->
                val x = 180f + (i % 3) * 320f
                val y = 30f + (i / 3) * 300f
                box(x - 140f, y, 280f, 270f, edge = rgb(0xC9CFDA), round = 24f)
                box(x - 45f, y + 25f, 90f, 60f, c, ink, 30f); box(x - 75f, y + 75f, 150f, 16f, c, ink, 8f)
                words(name, x, y + 130f, 28f, bold = true)
            }
        },
        Backdrop("venn", "شكل فن", "تنظيم", figure = true) {
            dot(360f, 330f, 260f, Color.argb(40, 47, 127, 214), BLUE, 4f); dot(640f, 330f, 260f, Color.argb(40, 229, 72, 63), RED, 4f)
            words("الأول", 250f, 50f, 34f, BLUE, true); words("المشترك", 500f, 130f, 28f); words("الثاني", 750f, 50f, 34f, RED, true)
        },
        Backdrop("compare", "جدول مقارنة", "تنظيم", figure = true) { table(50f, 50f, 900f, 525f, 7, 2, listOf("أوجه الشبه", "أوجه الاختلاف")) },
        Backdrop("kwl", "أعرف - أريد - تعلمت", "تنظيم", figure = true) { table(40f, 50f, 920f, 525f, 6, 3, listOf("ماذا أعرف؟", "ماذا أريد أن أعرف؟", "ماذا تعلمت؟")) },
        Backdrop("week", "خطة الأسبوع", "تنظيم", figure = true) {
            table(30f, 50f, 940f, 525f, 6, 7, listOf("السبت", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة"))
        },
        Backdrop("marks", "كشف الطلاب والدرجات", "تنظيم", figure = true, aspect = 1.414f) {
            table(40f, 80f, 920f, 1260f, 28, 4, listOf("الاسم", "الحضور", "الواجب", "الدرجة"))
        },
        Backdrop("todo", "قائمة المهام", "تنظيم", figure = true, aspect = 1.414f) {
            words("المهام", 500f, 90f, 52f, bold = true)
            for (i in 0..15) {
                val y = 160f + i * 76f
                box(890f, y, 40f, 40f, edge = ink, round = 8f)
                line(60f, y + 40f, 870f, y + 40f)
            }
        },
        Backdrop("timeline", "خط زمني", "تنظيم", figure = true) {
            line(40f, 312f, 960f, 312f, ink, 5f)
            for (i in 0..5) {
                val x = 100f + i * 160f
                val up = if (i % 2 == 0) -1f else 1f
                line(x, 312f, x, 312f + up * 90f, tints[i], 3f)
                box(x - 75f, 312f + up * 90f - if (up < 0) 120f else 0f, 150f, 120f, Color.WHITE, tints[i], 14f, 3f)
                dot(x, 312f, 16f, tints[i])
            }
        },
        // stories and cards
        Backdrop("card", "كارت مسطر", "قصص وكروت", base = rgb(0xEFDDBD), figure = true) { card() },
        Backdrop("card_note", "كارت بورقة لاصقة", "قصص وكروت", base = rgb(0xEFDDBD), figure = true) {
            card()
            shape(polygon(560f, 90f, 870f, 100f, 860f, 500f, 640f, 495f, 555f, 420f), rgb(0xF6E27A))
            shape(polygon(555f, 420f, 635f, 425f, 640f, 495f), rgb(0xD9C04E))
        },
        Backdrop("card_photo", "كارت بصورة", "قصص وكروت", base = rgb(0xEFDDBD), figure = true) {
            card()
            box(560f, 90f, 310f, 400f, Color.WHITE, rgb(0xCFCFCF)); box(582f, 112f, 266f, 290f, rgb(0x3D3F44))
            box(690f, 70f, 50f, 60f, Color.argb(170, 215, 190, 130))
        },
        Backdrop("say", "فقاعة كلام", "قصص وكروت", base = rgb(0x8DC63F), figure = true) {
            rays(Color.argb(40, 255, 255, 255))
            shape(polygon(520f, 430f, 440f, 575f, 640f, 470f), Color.WHITE, Color.BLACK, 9f)
            canvas.drawOval(330f, 55f, 870f, 485f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
            canvas.drawOval(340f, 65f, 860f, 475f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        },
        Backdrop("think", "سحابة تفكير", "قصص وكروت", base = rgb(0xDD553F), figure = true) {
            rays(Color.argb(35, 255, 255, 255))
            val puffs = listOf(300f, 320f, 390f, 220f, 510f, 190f, 630f, 220f, 710f, 320f, 610f, 410f, 490f, 430f, 370f, 405f)
            for (i in puffs.indices step 2) dot(puffs[i], puffs[i + 1], 112f, Color.BLACK)
            for (i in puffs.indices step 2) dot(puffs[i], puffs[i + 1], 103f, Color.WHITE)
            dot(500f, 310f, 170f, Color.WHITE)
        },
        Backdrop("boom", "انفجار", "قصص وكروت", base = rgb(0xF2A21E), figure = true) {
            rays(Color.argb(45, 255, 255, 255))
            val star = Path()
            for (i in 0 until 32) {
                val a = i * PI.toFloat() / 16
                val k = if (i % 2 == 0) 1f else 0.74f
                val x = 500f + 430f * k * cos(a)
                val y = 312f + 290f * k * sin(a)
                if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
            }
            star.close()
            shape(star, Color.WHITE, Color.BLACK, 10f)
        },
        Backdrop("story", "لوحة قصة", "قصص وكروت", figure = true) {
            for (i in 0..5) {
                val x = 30f + (i % 3) * 320f
                val y = 20f + (i / 3) * 305f
                box(x, y, 300f, 210f, Color.WHITE, ink, 10f, 3f)
                line(x + 10f, y + 245f, x + 290f, y + 245f); line(x + 10f, y + 278f, x + 290f, y + 278f)
            }
        },
    )

    private val byName = all.associateBy { it.id }
    fun byId(id: String) = byName[id]

    /** Calls [draw] with the corner of every copy that shows in [r], counted from the start of the page. */
    /** The gap to rule with over [span]: the true one, doubled only while that would be hundreds of lines. */
    fun thinned(span: Float, gap: Float): Float {
        var step = gap
        while (span / step > 600f) step *= 2f
        return step
    }

    fun tiles(r: RectF, w: Float, h: Float, gap: Float, draw: (Float, Float) -> Unit) {
        val stepX = w + gap
        val stepY = h + gap
        val left = floor(r.left / stepX).toInt()
        val top = floor(r.top / stepY).toInt()
        val right = floor(r.right / stepX).toInt()
        val bottom = floor(r.bottom / stepY).toInt()
        // zoomed very far out they would be specks, and drawing hundreds would stall the screen
        if ((right - left + 1L) * (bottom - top + 1L) > 900) return
        for (y in top..bottom) for (x in left..right) draw(x * stepX, y * stepY)
    }

    fun draw(canvas: Canvas, design: Backdrop, r: RectF, infinite: Boolean, dark: Boolean) {
        val pen = Pen(canvas, dark)
        if (!design.figure) {
            canvas.save()
            canvas.clipRect(r)
            design.paint(pen, r)
            canvas.restore()
            return
        }
        val h = 1000f * design.aspect
        fun one(x: Float, y: Float, k: Float) {
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(k, k)
            canvas.clipRect(0f, 0f, 1000f, h)
            design.paint(pen, RectF(0f, 0f, 1000f, h))
            canvas.restore()
        }
        if (infinite) tiles(r, 1000f, h, 30f) { x, y ->
            // each copy is framed, so it reads as its own sheet
            if (design.base != 0) pen.box(x, y, 1000f, h, design.base)
            pen.box(x, y, 1000f, h, edge = pen.rule, width = 1.5f)
            one(x, y, 1f)
        } else {
            val k = min(r.width() / 1000f, r.height() / h)
            one(r.centerX() - 500f * k, r.centerY() - h * k / 2, k)
        }
    }

    /** The squares that can be laid over any background. */
    fun squares(canvas: Canvas, r: RectF, gap: Float, dark: Boolean) {
        val pen = Pen(canvas, dark)
        val color = if (dark) Color.argb(70, 255, 255, 255) else Color.argb(70, 60, 80, 110)
        pen.rows(r, gap, color, 1f)
        pen.columns(r, gap, color, 1f)
    }

    /** Pictures from the device, read once and shared by every renderer. */
    private val pictures = object : android.util.LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun picture(name: String, load: (String) -> Bitmap?): Bitmap? =
        pictures.get(name) ?: load(name)?.also { pictures.put(name, it) }

    /** A small picture of a background for choosing it. */
    fun preview(design: Backdrop, width: Int = 320): Bitmap {
        val height = (width * 0.625f).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val base = if (design.base != 0) design.base else Color.WHITE
        canvas.drawColor(base)
        // papers are shown closer, so their ruling can be told apart
        val k = width / if (design.figure) 1000f else 620f
        canvas.scale(k, k)
        draw(canvas, design, RectF(0f, 0f, width / k, height / k), false, isDark(base))
        return bitmap
    }
}
