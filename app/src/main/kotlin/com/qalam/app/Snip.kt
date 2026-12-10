package com.qalam.app

import android.graphics.Bitmap
import com.qalam.app.core.*
import java.io.File

/** Adds a blank page after [index] holding the copied picture. Run on the IO thread. */
fun pasteOnNewPage(library: Library, notebook: Notebook, index: Int, picture: Bitmap): Notebook {
    val name = "img-${System.currentTimeMillis()}.png"
    File(library.dir(notebook.id), name).outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    var result = library.addPage(notebook, index, Paper.WHITE)
    // beside a sheet of fixed size the new page is the same size, so it scrolls and joins its neighbours like the rest
    val aspect = notebook.pages[index].aspect
    if (aspect > 0f) {
        result = result.copy(pages = result.pages.mapIndexed { i, p -> if (i == index + 1) p.copy(aspect = aspect) else p })
        library.save(result)
    }
    val page = result.pages[index + 1]
    val ratio = picture.height.toFloat() / picture.width
    val room = if (page.aspect > 0f) PAGE_W * page.aspect - 120f else 4000f
    val width = minOf(920f, room / ratio)
    val left = (PAGE_W - width) / 2
    val image = Stroke(1, 1, Tool.IMAGE, 0, 1f,
        listOf(Point(left, 60f), Point(left + width, 60f + width * ratio)), name)
    Journal(library.journalFile(notebook.id, page.id)).append(Op.Commit(Change(emptyList(), listOf(image))))
    return result
}
