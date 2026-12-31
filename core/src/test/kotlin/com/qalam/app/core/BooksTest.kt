package com.qalam.app.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BooksTest {
    private fun temp(): File = Files.createTempDirectory("books").toFile()

    @Test fun treeNumbersAndOrderSurviveReload() {
        val books = Books(temp())
        var work = books.create(NodeKind.SERIES, "السلسلة")
        val (w1, book) = books.add(work, work.id, NodeKind.BOOK, "الأول")
        val (w2, part) = books.add(w1, book.id, NodeKind.PART, "جزء")
        val (w3, one) = books.add(w2, part.id, NodeKind.CHAPTER, "أ")
        val (w4, two) = books.add(w3, part.id, NodeKind.CHAPTER, "ب")
        assertEquals(2, w4.number(two))
        work = books.move(w4, two.id, -1)
        val back = books.read(work.id)
        assertEquals(1, back.number(two))
        assertEquals(2, back.number(one))
    }

    @Test fun everyReplacedTextCanBeFound() {
        val books = Books(temp())
        val work = books.create(NodeKind.NOTE, "n")
        books.write(work.id, work.id, "a".repeat(500), now = 1000)
        books.write(work.id, work.id, "", now = 1001)
        assertEquals("a".repeat(500), books.versions(work.id, work.id).first().second.readText())
    }

    @Test fun arabicWordsAndSpellings() {
        assertEquals(3, Words.count("ذَهَبَ أَحْمَدُ (مسرعاً)."))
        val found = Words.radar(listOf("١" to "جاء أحمد", "٢" to "نام احمد"))
        assertEquals(setOf("أحمد", "احمد"), found.single().forms.keys)
        assertTrue(Words.radar(listOf("١" to "كَتَبَ كتب")).isEmpty())
        assertTrue(Words.matches("مدرسةُ الحيّ", "مدرسه"))
    }

    @Test fun diffShowsChangedLines() {
        val d = Words.diff("a\nb\nc", "a\nx\nc")
        assertEquals(listOf(Words.Edit.SAME, Words.Edit.REMOVED, Words.Edit.ADDED, Words.Edit.SAME), d.map { it.first })
    }

    @Test fun markdownAndWordComeBack() {
        val books = Books(temp())
        val work = BookFiles.import(books, "كتاب", "تمهيد\n# الأول\nنص <1> & 2\n## الثاني\nآخر")
        assertEquals(listOf("كتاب", "كتاب", "الأول", "الثاني"), work.tree().map { it.first.title })
        val out = ByteArrayOutputStream()
        BookFiles.docx(BookFiles.sections(books, work), out)
        val text = BookFiles.readDocx(ByteArrayInputStream(out.toByteArray()))
        assertTrue("نص <1> & 2" in text && "## الأول" in text)
        BookFiles.epub("كتاب", BookFiles.sections(books, work), work.id, ByteArrayOutputStream())
    }

    @Test fun booksAreInTheBackup() {
        val from = temp()
        val books = Books(File(from, "books"))
        val work = books.create(NodeKind.NOTE, "n")
        books.write(work.id, work.id, "نص")
        val zip = ByteArrayOutputStream()
        Backup.write(from, zip)
        val to = temp()
        Backup.restore(to, ByteArrayInputStream(zip.toByteArray()), File(temp(), "work"))
        assertEquals("نص", Books(File(to, "books")).text(work.id, work.id))
    }

    @Test fun jsonAndEpubComeBackAndCommentsFollowTheirWords() {
        val books = Books(temp())
        val work = BookFiles.import(books, "كتاب", "# الأول\nنص \"مقتبس\" \\ سطر\nتاني <&>\n# الثاني\nآخر")
        val chapter = work.tree()[1].first
        books.setComments(work.id, chapter.id, listOf(Comment(0, "تاني", "ملاحظة")))
        val copy = BookFiles.importJson(books, BookFiles.json(books, work))
        assertEquals(work.tree().map { it.first.title }, copy.tree().map { it.first.title })
        assertEquals(books.text(work.id, chapter.id), books.text(copy.id, copy.tree()[1].first.id))
        assertEquals("ملاحظة", books.comments(copy.id, copy.tree()[1].first.id).single().note)
        val epub = ByteArrayOutputStream()
        BookFiles.epub("كتاب", BookFiles.sections(books, work), work.id, epub)
        val text = BookFiles.readEpub(ByteArrayInputStream(epub.toByteArray()))
        assertTrue("## الأول" in text && "تاني <&>" in text)
        assertEquals(12, Comment(10, "ab", "").find("ab..........ab"))
        assertEquals(-1, Comment(0, "zz", "").find("ab"))
    }

    @Test fun aChapterCanBeDraggedToAnotherPlace() {
        val books = Books(temp())
        var work = BookFiles.import(books, "b", "# a\n1\n# b\n2\n# c\n3")
        val c = work.children(work.root.id)
        work = books.moveTo(work, c[2].id, c[0].id)
        assertEquals(listOf("c", "a", "b"), books.read(work.id).children(work.root.id).map { it.title })
    }

    @Test fun marksBecomeBlocks() {
        val b = Blocks.parse("## ع\n- أ\n|  x | y |\n|---|---|\n| 1 | 2 |\n[^1]: هامش\n```\n# ك\n```\n* * *\n|")
        assertEquals(Block.Table(listOf(listOf("x", "y"), listOf("1", "2"))), b[2])
        assertEquals(Block.Code("# ك"), b[3])
        assertEquals(Block.Para("|"), b[5])
        assertEquals(Block.Footnote("1", "هامش"), b.last())
        val out = ByteArrayOutputStream()
        BookFiles.epub("t", listOf(Section("s", 1, "- a\n- b\n| c |")), "i", out, byteArrayOf(1))
        assertTrue("<ul>" !in BookFiles.readEpub(ByteArrayInputStream(out.toByteArray())))
    }

    @Test fun linksTimelineAndCoverAreKept() {
        assertEquals(listOf("سارة", "b c"), Words.links("قابل [[سارة]] و[[ b c ]] ثم [[سارة]] [x]"))
        assertEquals(Block.Para("قابل سارة"), Blocks.parse("قابل [[سارة]]").single())
        val books = Books(temp())
        val work = BookFiles.import(books, "b", "# a\n1")
        books.setEvents(work.id, listOf(Event("سنة ١", "حدث", work.tree()[1].first.id)))
        books.setCover(work.id, byteArrayOf(1, 2, 3))
        val copy = BookFiles.importJson(books, BookFiles.json(books, work))
        assertEquals(copy.tree()[1].first.id, books.events(copy.id).single().node)
        assertEquals(3, books.cover(copy.id)!!.length().toInt())
    }
}
