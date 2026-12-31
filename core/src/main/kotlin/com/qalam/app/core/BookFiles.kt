package com.qalam.app.core

import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A heading with its level, and the text under it. */
data class Section(val title: String, val level: Int, val text: String)

/** Books as open files: Markdown, plain text, JSON, Word and EPUB. */
object BookFiles {
    fun sections(books: Books, work: Work, from: String = work.root.id): List<Section> =
        work.tree(from).map { (n, depth) -> Section(n.title, depth + 1, books.text(work.id, n.id)) }

    fun markdown(sections: List<Section>): String = buildString {
        for (s in sections) {
            append("#".repeat(s.level.coerceAtMost(6))).append(' ').append(s.title).append("\n\n")
            if (s.text.isNotBlank()) append(s.text.trimEnd()).append("\n\n")
        }
    }

    fun plain(sections: List<Section>): String = sections.joinToString("\n\n") { (it.title + "\n\n" + it.text).trimEnd() } + "\n"

    fun json(books: Books, work: Work): String {
        fun q(s: String) = buildString {
            append('"')
            for (c in s) when (c) {
                '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
            append('"')
        }
        val events = books.events(work.id).joinToString(",") { "{\"time\":${q(it.time)},\"what\":${q(it.what)},\"node\":${q(it.node)}}" }
        val cover = books.cover(work.id)?.let { java.util.Base64.getEncoder().encodeToString(it.readBytes()) }.orEmpty()
        return work.tree().joinToString(",\n", "{\"format\":\"qalam-book\",\"version\":1,\"timeline\":[$events],\"cover\":\"$cover\",\"nodes\":[\n", "\n]}\n") { (n, _) ->
            "{\"id\":${q(n.id)},\"parent\":${q(n.parent)},\"kind\":${q(n.kind.name)},\"title\":${q(n.title)},\"status\":${q(n.status.name)}," +
                "\"tags\":${q(n.tags)},\"summary\":${q(n.summary)},\"goal\":${n.goal},\"text\":${q(books.text(work.id, n.id))}," +
                "\"comments\":[" + books.comments(work.id, n.id).joinToString(",") { "{\"at\":${it.at},\"quote\":${q(it.quote)},\"note\":${q(it.note)}}" } + "]}"
        }
    }

    private fun escape(s: String) = buildString {
        for (c in s) when {
            c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;")
            c < ' ' && c != '\t' && c != '\n' && c != '\r' -> {}
            else -> append(c)
        }
    }

    private val arabic = Regex("[\\u0600-\\u06FF]")
    private fun rtl(s: String) = arabic.containsMatchIn(s)

    private fun ZipOutputStream.put(name: String, content: String) {
        putNextEntry(ZipEntry(name)); write(content.toByteArray()); closeEntry()
    }

    fun docx(sections: List<Section>, out: OutputStream) {
        fun p(text: String, heading: Int = 0, indent: Boolean = false, centre: Boolean = false): String {
            val pr = (if (heading > 0) "<w:pStyle w:val=\"Heading$heading\"/>" else "") + (if (rtl(text)) "<w:bidi/>" else "") +
                (if (indent) "<w:ind w:start=\"720\"/>" else "") + (if (centre) "<w:jc w:val=\"center\"/>" else "")
            return "<w:p><w:pPr>$pr</w:pPr><w:r>" + (if (rtl(text)) "<w:rPr><w:rtl/></w:rPr>" else "") +
                "<w:t xml:space=\"preserve\">${escape(text)}</w:t></w:r></w:p>"
        }
        fun table(rows: List<List<String>>): String {
            val border = listOf("top", "left", "bottom", "right", "insideH", "insideV").joinToString("") { "<w:$it w:val=\"single\" w:sz=\"4\"/>" }
            val columns = rows.maxOf { it.size }
            val grid = "<w:gridCol w:w=\"${9000 / columns}\"/>".repeat(columns)
            val right = if (rows.any { r -> r.any(::rtl) }) "<w:bidiVisual/>" else ""
            val body = rows.joinToString("") { row ->
                "<w:tr>" + (0 until columns).joinToString("") { "<w:tc>" + p(row.getOrElse(it) { "" }) + "</w:tc>" } + "</w:tr>"
            }
            return "<w:tbl><w:tblPr>$right<w:tblW w:w=\"0\" w:type=\"auto\"/><w:tblBorders>$border</w:tblBorders></w:tblPr><w:tblGrid>$grid</w:tblGrid>$body</w:tbl><w:p/>"
        }
        fun block(b: Block) = when (b) {
            is Block.Para -> p(b.text)
            is Block.Heading -> p(b.text, b.level.coerceAtMost(3))
            is Block.Quote -> p(b.text, indent = true)
            is Block.Bullet -> p("• " + b.text, indent = true)
            is Block.Code -> b.text.lines().joinToString("") { p(it, indent = true) }
            is Block.Table -> table(b.rows)
            is Block.Footnote -> p("[${b.mark}] ${b.text}")
            Block.Break -> p("* * *", centre = true)
        }
        val body = buildString {
            for (s in sections) {
                append(p(s.title, s.level.coerceAtMost(3)))
                Blocks.parse(s.text).forEach { append(block(it)) }
            }
        }
        val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
        ZipOutputStream(out).use { zip ->
            zip.put("[Content_Types].xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/><Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/></Types>")
            zip.put("_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>")
            zip.put("word/_rels/document.xml.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>")
            val styles = (1..3).joinToString("") {
                "<w:style w:type=\"paragraph\" w:styleId=\"Heading$it\"><w:name w:val=\"heading $it\"/><w:pPr><w:outlineLvl w:val=\"${it - 1}\"/></w:pPr><w:rPr><w:b/><w:bCs/><w:sz w:val=\"${44 - it * 6}\"/><w:szCs w:val=\"${44 - it * 6}\"/></w:rPr></w:style>"
            }
            zip.put("word/styles.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><w:styles $w>$styles</w:styles>")
            zip.put("word/document.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><w:document $w><w:body>$body</w:body></w:document>")
        }
    }

    private fun html(blocks: List<Block>): String = buildString {
        var list = false
        for (b in blocks) {
            if (b is Block.Bullet != list) { append(if (list) "</ul>" else "<ul>"); list = !list }
            when (b) {
                is Block.Para -> append("<p dir=\"auto\">${escape(b.text)}</p>")
                is Block.Heading -> append("<h${b.level} dir=\"auto\">${escape(b.text)}</h${b.level}>")
                is Block.Quote -> append("<blockquote><p dir=\"auto\">${escape(b.text)}</p></blockquote>")
                is Block.Bullet -> append("<li dir=\"auto\">${escape(b.text)}</li>")
                is Block.Code -> append("<pre>${escape(b.text)}</pre>")
                is Block.Table -> append("<table border=\"1\">" + b.rows.joinToString("") { r -> "<tr>" + r.joinToString("") { "<td dir=\"auto\">${escape(it)}</td>" } + "</tr>" } + "</table>")
                is Block.Footnote -> append("<p dir=\"auto\"><small>[${escape(b.mark)}] ${escape(b.text)}</small></p>")
                Block.Break -> append("<p>* * *</p>")
            }
        }
        if (list) append("</ul>")
    }

    /** A title page, a table of contents, and one file for each section. */
    fun epub(title: String, sections: List<Section>, id: String, out: OutputStream, cover: ByteArray? = null) {
        val dir = if (rtl(title + sections.joinToString { it.title })) "rtl" else "ltr"
        val lang = if (dir == "rtl") "ar" else "en"
        fun page(head: String, body: String) = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" xml:lang=\"$lang\" dir=\"$dir\"><head><title>${escape(head)}</title></head><body>$body</body></html>"
        ZipOutputStream(out).use { zip ->
            // the type must come first and uncompressed
            val type = "application/epub+zip".toByteArray()
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED; size = type.size.toLong(); compressedSize = size
                crc = CRC32().apply { update(type) }.value
            })
            zip.write(type); zip.closeEntry()
            zip.put("META-INF/container.xml", "<?xml version=\"1.0\"?><container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles><rootfile full-path=\"book.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>")
            if (cover != null) { zip.putNextEntry(ZipEntry("cover.jpg")); zip.write(cover); zip.closeEntry() }
            val picture = if (cover == null) "" else "<div><img src=\"cover.jpg\" alt=\"\" style=\"max-width:100%\"/></div>"
            zip.put("title.xhtml", page(title, "$picture<h1>${escape(title)}</h1>"))
            sections.forEachIndexed { i, s ->
                val text = html(Blocks.parse(s.text))
                val h = s.level.coerceIn(1, 6)
                zip.put("s$i.xhtml", page(s.title, "<h$h>${escape(s.title)}</h$h>$text"))
            }
            val links = sections.indices.joinToString("") { "<li><a href=\"s$it.xhtml\">${escape(sections[it].title)}</a></li>" }
            zip.put("nav.xhtml", page(title, "<nav epub:type=\"toc\"><ol>$links</ol></nav>"))
            val image = if (cover == null) "" else "<item id=\"cover\" href=\"cover.jpg\" media-type=\"image/jpeg\" properties=\"cover-image\"/>"
            val items = image + sections.indices.joinToString("") { "<item id=\"s$it\" href=\"s$it.xhtml\" media-type=\"application/xhtml+xml\"/>" }
            val spine = sections.indices.joinToString("") { "<itemref idref=\"s$it\"/>" }
            zip.put("book.opf", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"id\"><metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:identifier id=\"id\">urn:qalam:$id</dc:identifier><dc:title>${escape(title)}</dc:title><dc:language>$lang</dc:language><meta property=\"dcterms:modified\">2026-01-01T00:00:00Z</meta></metadata><manifest><item id=\"title\" href=\"title.xhtml\" media-type=\"application/xhtml+xml\"/><item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>$items</manifest><spine page-progression-direction=\"$dir\"><itemref idref=\"title\"/><itemref idref=\"nav\"/>$spine</spine></package>")
        }
    }

    /** The paragraphs of a Word file as Markdown; headings keep their level. */
    fun readDocx(input: InputStream): String {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name != "word/document.xml") continue
                val xml = String(zip.readBytes(), Charsets.UTF_8)
                val parts = Regex("<w:t(?:\\s[^>]*)?>([^<]*)</w:t>|<w:tab/>|<w:br/>")
                return Regex("<w:p[ >].*?</w:p>|<w:p/>", RegexOption.DOT_MATCHES_ALL).findAll(xml).joinToString("\n") { p ->
                    val level = Regex("<w:pStyle w:val=\"[Hh]eading ?([1-6])\"").find(p.value)?.groupValues?.get(1)?.toInt() ?: 0
                    val text = parts.findAll(p.value).joinToString("") {
                        when (it.value) { "<w:tab/>" -> "\t"; "<w:br/>" -> "\n"; else -> unescape(it.groupValues[1]) }
                    }
                    if (level > 0) "#".repeat(level) + " " + text else text
                }
            }
        }
        error("Not a Word file")
    }

    private fun unescape(s: String) = Regex("&(#x?[0-9a-fA-F]+|amp|lt|gt|quot|apos);").replace(s) {
        when (val e = it.groupValues[1]) {
            "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"
            else -> String(Character.toChars(if (e.startsWith("#x")) e.drop(2).toInt(16) else e.drop(1).toInt()))
        }
    }

    /**
     * Turns Markdown into a new book: each "#" or "##" heading starts a chapter.
     * Nothing is dropped: text before the first heading becomes its own chapter.
     */
    fun import(books: Books, title: String, markdown: String): Work {
        var work = books.create(NodeKind.BOOK, title)
        val heading = Regex("^#{1,2}\\s+(.+)$")
        var name = ""
        val body = StringBuilder()
        fun flush() {
            if (name.isEmpty() && body.isBlank()) return
            val (next, node) = books.add(work, work.id, NodeKind.CHAPTER, name.ifEmpty { title })
            work = next
            books.write(work.id, node.id, body.toString().trim('\n'))
            body.setLength(0)
        }
        for (line in markdown.removePrefix("\uFEFF").replace("\r\n", "\n").lines()) {
            val h = heading.find(line)
            if (h != null) { flush(); name = h.groupValues[1].trim() } else body.append(line).append('\n')
        }
        flush()
        return work
    }

    /** Reads a JSON export back as a new work; nothing already there is touched. */
    fun importJson(books: Books, json: String): Work {
        val top = Json(json.removePrefix("\uFEFF")).value() as? Map<*, *>
        require(top != null && top["format"] == "qalam-book") { "Not a Qalam book" }
        val nodes = (top["nodes"] as List<*>).map { it as Map<*, *> }
        val ids = nodes.associate { it["id"] as String to books.newId() }
        val work = Work(books.newId(), nodes.map { n ->
            Node(
                ids.getValue(n["id"] as String), ids[n["parent"]].orEmpty(), NodeKind.valueOf(n["kind"] as String), n["title"] as String,
                Status.valueOf(n["status"] as String), n["tags"] as String, n["summary"] as String, (n["goal"] as Number).toInt(),
            )
        })
        require(work.nodes.count { it.parent.isEmpty() } == 1) { "Not a Qalam book" }
        nodes.forEachIndexed { i, n ->
            val id = work.nodes[i].id
            books.write(work.id, id, n["text"] as String)
            val comments = (n["comments"] as? List<*>).orEmpty().map { it as Map<*, *> }
                .map { Comment((it["at"] as Number).toInt(), it["quote"] as String, it["note"] as String) }
            if (comments.isNotEmpty()) books.setComments(work.id, id, comments)
        }
        val events = (top["timeline"] as? List<*>).orEmpty().map { it as Map<*, *> }
            .map { Event(it["time"] as String, it["what"] as String, ids[it["node"]].orEmpty()) }
        if (events.isNotEmpty()) books.setEvents(work.id, events)
        (top["cover"] as? String)?.takeIf { it.isNotEmpty() }?.let { books.setCover(work.id, java.util.Base64.getDecoder().decode(it)) }
        // the index is written last, so a half-read file never shows as a book
        books.save(work)
        return work
    }

    /** The reading order of an EPUB as Markdown. */
    fun readEpub(input: InputStream): String {
        val files = HashMap<String, String>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (Regex("(?i).*\\.(opf|xml|xhtml|html|htm)$").matches(entry.name)) files[entry.name] = String(zip.readBytes(), Charsets.UTF_8)
            }
        }
        val path = files["META-INF/container.xml"]?.let { Regex("full-path=\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
        val opf = files[path] ?: error("Not an EPUB file")
        val base = path!!.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        fun attribute(tag: String, name: String) = Regex("\\s$name=\"([^\"]*)\"").find(tag)?.groupValues?.get(1)
        val items = Regex("<item\\s[^>]*>").findAll(opf).map { it.value }.associateBy { attribute(it, "id") }
        val out = StringBuilder()
        for (ref in Regex("<itemref\\s[^>]*>").findAll(opf)) {
            val item = items[attribute(ref.value, "idref")] ?: continue
            if (attribute(item, "properties")?.contains("nav") == true) continue
            val href = attribute(item, "href") ?: continue
            val html = files[base + java.net.URLDecoder.decode(href.replace("+", "%2B"), "UTF-8")] ?: continue
            if (href == "title.xhtml" && "<p" !in html) continue
            var body = html.substringAfter("<body").substringAfter('>').substringBeforeLast("</body>")
            body = body.replace(Regex("\\s+"), " ")
            body = body.replace(Regex("(?i)<h([1-6])[^>]*>")) { "\n" + "#".repeat(it.groupValues[1].toInt()) + " " }
            body = body.replace(Regex("(?i)</(p|div|h[1-6]|li|tr|blockquote|pre|table)>|<br\\s*/?>"), "\n").replace(Regex("<[^>]+>"), "")
            body.replace("&nbsp;", " ").lines().map { unescape(it.trim()) }.filter { it.isNotEmpty() }.forEach { out.append(it).append('\n') }
        }
        require(out.isNotBlank()) { "No text in this EPUB" }
        return out.toString()
    }
}

/** A small reader for the JSON this app writes. */
private class Json(private val s: String) {
    private var i = 0
    private fun space() { while (i < s.length && s[i].isWhitespace()) i++ }
    private fun next(): Char { space(); require(i < s.length) { "Broken file" }; return s[i] }
    private fun eat(c: Char): Boolean = (next() == c).also { if (it) i++ }

    fun value(depth: Int = 0): Any? {
        require(depth < 20) { "Broken file" }
        return when (next()) {
            '{' -> { i++; LinkedHashMap<String, Any?>().also { map -> while (!eat('}')) { val k = string(); require(eat(':')); map[k] = value(depth + 1); eat(',') } } }
            '[' -> { i++; ArrayList<Any?>().also { list -> while (!eat(']')) { list.add(value(depth + 1)); eat(',') } } }
            '"' -> string()
            else -> {
                val start = i
                while (i < s.length && s[i] !in ",}] \n\r\t") i++
                when (val word = s.substring(start, i)) { "true" -> true; "false" -> false; "null" -> null; else -> word.toDouble() }
            }
        }
    }

    private fun string(): String {
        require(eat('"')) { "Broken file" }
        val out = StringBuilder()
        while (true) {
            val c = s[i++]
            if (c == '"') return out.toString()
            if (c != '\\') { out.append(c); continue }
            when (val e = s[i++]) {
                'n' -> out.append('\n'); 'r' -> out.append('\r'); 't' -> out.append('\t'); 'b' -> out.append('\b'); 'f' -> out.append('\u000C')
                'u' -> { out.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                else -> out.append(e)
            }
        }
    }
}
