package com.qalam.app.core

/** The simple marks of the writing screen, read into pieces so exports can lay them out. */
sealed interface Block {
    data class Para(val text: String) : Block
    data class Heading(val level: Int, val text: String) : Block
    data class Quote(val text: String) : Block
    data class Bullet(val text: String) : Block
    data class Code(val text: String) : Block
    data class Table(val rows: List<List<String>>) : Block
    data class Footnote(val mark: String, val text: String) : Block
    object Break : Block
}

object Blocks {
    private val heading = Regex("^(#{1,6})\\s+(.*)$")
    private val footnote = Regex("^\\[\\^([^\\]]{1,20})\\]:\\s*(.*)$")
    private val rule = Regex("^:?-{2,}:?$")

    /** Footnotes are gathered at the end. Nothing else is moved or dropped. */
    fun parse(text: String): List<Block> {
        val out = ArrayList<Block>()
        val notes = ArrayList<Block>()
        val lines = text.lines()
        var i = 0
        while (i < lines.size) {
            // the marks of a link are for the writer; a reader sees only the words
            val line = Words.withoutLinkMarks(lines[i])
            val t = line.trim()
            if (t.startsWith("```")) {
                val code = ArrayList<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) code.add(lines[i++])
                out.add(Block.Code(code.joinToString("\n")))
            } else if (t.length > 1 && t.startsWith("|") && t.endsWith("|")) {
                val rows = ArrayList<List<String>>()
                while (i < lines.size && lines[i].trim().let { it.length > 1 && it.startsWith("|") && it.endsWith("|") }) {
                    val cells = Words.withoutLinkMarks(lines[i++]).trim().drop(1).dropLast(1).split('|').map { it.trim() }
                    if (!cells.all { rule.matches(it) }) rows.add(cells)
                }
                if (rows.isNotEmpty()) out.add(Block.Table(rows))
                continue
            } else if (t.isNotEmpty()) {
                val h = heading.find(t)
                val f = footnote.find(t)
                when {
                    h != null -> out.add(Block.Heading(h.groupValues[1].length, h.groupValues[2]))
                    f != null -> notes.add(Block.Footnote(f.groupValues[1], f.groupValues[2]))
                    t == "* * *" || t == "***" || t == "---" -> out.add(Block.Break)
                    t.startsWith("> ") -> out.add(Block.Quote(t.drop(2)))
                    t.startsWith("- ") -> out.add(Block.Bullet(t.drop(2)))
                    else -> out.add(Block.Para(line))
                }
            }
            i++
        }
        return out + notes
    }
}
