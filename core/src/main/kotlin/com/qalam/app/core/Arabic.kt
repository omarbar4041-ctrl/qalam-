package com.qalam.app.core

data class Grammar(val name: String, val color: Int)

object Arabic {
    private const val BLUE = 0xFF1565C0.toInt()
    private const val RED = 0xFFC62828.toInt()
    private const val GREEN = 0xFF2E7D32.toInt()
    private const val PURPLE = 0xFF6A1B9A.toInt()
    private const val ORANGE = 0xFFE65100.toInt()
    private const val TEAL = 0xFF00838F.toInt()
    private const val BROWN = 0xFF6D4C41.toInt()

    /** One fixed colour per grammatical function. */
    val functions = listOf(
        Grammar("فعل", RED), Grammar("فاعل", BLUE), Grammar("نائب فاعل", BLUE),
        Grammar("مفعول به", GREEN), Grammar("مبتدأ", PURPLE), Grammar("خبر", ORANGE),
        Grammar("حال", TEAL), Grammar("تمييز", TEAL), Grammar("نعت", BROWN),
        Grammar("مضاف إليه", BROWN), Grammar("حرف جر", RED), Grammar("اسم مجرور", GREEN),
    )

    val marks = listOf("\u064E", "\u064F", "\u0650", "\u0652", "\u0651", "\u064B", "\u064C", "\u064D")
    val punctuation = listOf("،", "؛", "؟", ".", ":", "!", "«", "»")
}

enum class Template(val title: String) {
    PARSING("جدول إعراب"), MIND_MAP("خريطة ذهنية"), VERSE("بيت شعر"), SIMILE("أركان التشبيه")
}

/** Builds ready layouts inside a page 1000 units wide, starting at height [top]. */
object Templates {
    private const val INK = 0xFF333333.toInt()

    fun build(page: Page, template: Template, top: Float): Change {
        val out = ArrayList<Stroke>()
        fun add(tool: Tool, width: Float, points: List<Point>, text: String = "") {
            val id = page.newId()
            out.add(Stroke(id, id, tool, INK, width, points, text))
        }
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            add(Tool.BALLPOINT, 2f, listOf(Point(x1, top + y1), Point(x2, top + y2)))
        fun box(x: Float, y: Float, w: Float, h: Float) {
            line(x, y, x + w, y); line(x + w, y, x + w, y + h)
            line(x + w, y + h, x, y + h); line(x, y + h, x, y)
        }
        fun label(text: String, cx: Float, cy: Float) {
            val w = text.length * 17f + 20f
            add(Tool.TEXT, 30f, listOf(Point(cx - w / 2, top + cy - 22), Point(cx + w / 2, top + cy + 22)), text)
        }
        when (template) {
            Template.PARSING -> {
                for (r in 0..6) line(80f, r * 70f, 920f, r * 70f)
                for (x in listOf(80f, 640f, 920f)) line(x, 0f, x, 420f)
                label("الكلمة", 780f, 35f)
                label("إعرابها", 360f, 35f)
            }
            Template.MIND_MAP -> {
                box(380f, 200f, 240f, 90f)
                label("الفكرة", 500f, 245f)
                for ((x, y) in listOf(60f to 20f, 740f to 20f, 60f to 390f, 740f to 390f)) {
                    box(x, y, 200f, 80f)
                    line(if (x < 500) 380f else 620f, if (y < 200) 200f else 290f,
                        if (x < 500) x + 200 else x, if (y < 200) y + 80 else y)
                }
            }
            Template.VERSE -> {
                // the first hemistich is on the right
                label("الشطر الأول", 740f, 20f)
                label("الشطر الثاني", 260f, 20f)
                box(520f, 50f, 440f, 100f)
                box(40f, 50f, 440f, 100f)
            }
            Template.SIMILE -> listOf("المشبه", "أداة التشبيه", "المشبه به", "وجه الشبه").forEachIndexed { i, name ->
                val x = 740f - i * 235f
                box(x, 0f, 220f, 160f)
                line(x, 50f, x + 220, 50f)
                label(name, x + 110, 25f)
            }
        }
        return Change(emptyList(), out)
    }
}

/** Video chapter times that skip the paused parts of a recording. Times are in milliseconds. */
class Chapters(private val startedAt: Long) {
    private var pausedAt = -1L
    private var paused = 0L
    private val entries = ArrayList<Pair<Long, String>>()

    fun pause(now: Long) { if (pausedAt < 0) pausedAt = now }

    fun resume(now: Long) {
        if (pausedAt >= 0) paused += now - pausedAt
        pausedAt = -1
    }

    fun mark(now: Long, title: String) {
        val at = (if (pausedAt >= 0) pausedAt else now) - startedAt - paused
        if (entries.lastOrNull()?.second != title) entries.add(at.coerceAtLeast(0) to title)
    }

    fun text() = entries.joinToString("\n") { (ms, title) ->
        val s = ms / 1000
        "%02d:%02d %s".format(java.util.Locale.US, s / 60, s % 60, title)
    }
}

/** Saved groups of drawings that can be inserted again on any page. */
class Snippets(private val dir: java.io.File) {
    fun list(): List<String> = (dir.listFiles() ?: emptyArray())
        .filter { it.name.endsWith(".qlm") }.map { it.name.removeSuffix(".qlm") }.sorted()

    private fun file(name: String) = java.io.File(dir.apply { mkdirs() }, name.replace(Regex("[/\\\\]"), " ") + ".qlm")

    fun save(name: String, strokes: List<Stroke>) {
        val f = file(name)
        f.delete()
        Journal(f).append(Op.Commit(Change(emptyList(), strokes)))
    }

    /** Copies of the snippet with fresh ids, centred on ([x], [y]). */
    fun insert(name: String, page: Page, x: Float, y: Float): Change {
        val strokes = Journal(file(name)).load().strokes()
        val box = Selection.bounds(strokes) ?: return Change(emptyList(), emptyList())
        return Change(emptyList(), strokes.map { s ->
            val id = page.newId()
            s.copy(id = id, order = id, points = s.points.map {
                it.copy(x = it.x + x - box.centerX, y = it.y + y - box.centerY)
            })
        })
    }

    fun delete(name: String) { file(name).delete() }
}
