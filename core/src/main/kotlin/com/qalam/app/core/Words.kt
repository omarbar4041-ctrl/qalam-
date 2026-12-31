package com.qalam.app.core

/** Counting, searching, comparing and checking typed text. No guessing: every result is a plain count. */
object Words {
    // a word is letters and digits with their marks (tashkeel), and the tatweel inside it
    private val word = Regex("[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N}ـ'’]*")

    fun all(text: String): Sequence<String> = word.findAll(text).map { it.value }

    fun count(text: String): Int = all(text).count()

    /** The same word written with or without marks, hamza, taa marbuta or alef maqsura gives one key. */
    fun key(s: String): String = buildString {
        for (c in s) when {
            c == 'ـ' || Character.getType(c) == Character.NON_SPACING_MARK.toInt() -> {}
            c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ' -> append('ا')
            c == 'ة' -> append('ه')
            c == 'ى' -> append('ي')
            c == 'ؤ' -> append('و')
            c == 'ئ' -> append('ي')
            else -> append(c.lowercaseChar())
        }
    }

    private fun bare(s: String) = s.filter { it != 'ـ' && Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase()

    fun matches(text: String, query: String): Boolean = query.isBlank() || key(query.trim()) in key(text)

    /** One word found written in more than one way, with how often each way appears and where. */
    data class Spelling(val forms: Map<String, Int>, val places: Map<String, Set<String>>)

    /** [texts] is a list of (place name, text). Marks alone never count as a different spelling. */
    fun radar(texts: List<Pair<String, String>>): List<Spelling> {
        val found = HashMap<String, HashMap<String, Int>>()
        val where = HashMap<String, HashSet<String>>()
        for ((place, text) in texts) for (w in all(text)) {
            if (w.length < 3) continue
            val form = bare(w)
            found.getOrPut(key(w)) { HashMap() }.merge(form, 1, Int::plus)
            where.getOrPut(form) { HashSet() }.add(place)
        }
        return found.values.filter { it.size > 1 }
            .map { forms -> Spelling(forms.entries.sortedByDescending { it.value }.associate { it.toPair() }, forms.keys.associateWith { where[it].orEmpty() }) }
            .sortedByDescending { it.forms.values.sum() }
    }

    private val link = Regex("\\[\\[([^\\[\\]\n]{1,200})]]")

    /** The titles written as [[title]] in the text. */
    fun links(text: String): List<String> = link.findAll(text).map { it.groupValues[1].trim() }.distinct().toList()

    fun withoutLinkMarks(text: String): String = link.replace(text) { it.groupValues[1] }

    private val sentenceEnd = Regex("[.!?؟…\\n]+")
    private val spoken = Regex("^\\s*([-–—]|[\"«“]|[^:：\\n]{1,30}:\\s*[\"«“])")

    /** Words in each sentence, in order, and the share of lines that are speech. */
    data class Rhythm(val sentences: List<Int>, val dialogue: Int) {
        val average get() = if (sentences.isEmpty()) 0 else sentences.sum() / sentences.size
    }

    fun rhythm(text: String): Rhythm {
        val lines = text.lines().filter { it.isNotBlank() && !it.startsWith("#") }
        val sentences = lines.flatMap { it.split(sentenceEnd) }.map(::count).filter { it > 0 }
        return Rhythm(sentences, if (lines.isEmpty()) 0 else lines.count { spoken.containsMatchIn(it) } * 100 / lines.size)
    }

    enum class Edit { SAME, ADDED, REMOVED }

    /** Line by line comparison of two texts. */
    fun diff(old: String, new: String): List<Pair<Edit, String>> {
        val a = old.lines()
        val b = new.lines()
        var head = 0
        while (head < a.size && head < b.size && a[head] == b[head]) head++
        var tail = 0
        while (tail < a.size - head && tail < b.size - head && a[a.size - 1 - tail] == b[b.size - 1 - tail]) tail++
        val x = a.subList(head, a.size - tail)
        val y = b.subList(head, b.size - tail)
        val out = ArrayList<Pair<Edit, String>>()
        a.subList(0, head).forEach { out += Edit.SAME to it }
        if (x.size.toLong() * y.size > 4_000_000L) {
            x.forEach { out += Edit.REMOVED to it }
            y.forEach { out += Edit.ADDED to it }
        } else {
            val t = Array(x.size + 1) { IntArray(y.size + 1) }
            for (i in x.indices.reversed()) for (j in y.indices.reversed())
                t[i][j] = if (x[i] == y[j]) t[i + 1][j + 1] + 1 else maxOf(t[i + 1][j], t[i][j + 1])
            var i = 0
            var j = 0
            while (i < x.size || j < y.size) when {
                i < x.size && j < y.size && x[i] == y[j] -> { out += Edit.SAME to x[i]; i++; j++ }
                i < x.size && (j == y.size || t[i + 1][j] >= t[i][j + 1]) -> out += Edit.REMOVED to x[i++]
                else -> out += Edit.ADDED to y[j++]
            }
        }
        a.subList(a.size - tail, a.size).forEach { out += Edit.SAME to it }
        return out
    }
}
