package com.qalam.app.core

class Page {
    private val strokes = HashMap<Long, Stroke>()
    private val undoStack = ArrayDeque<Change>()
    private val redoStack = ArrayDeque<Change>()
    private var sorted: List<Stroke>? = null
    var nextId = 1L
        private set

    fun newId() = nextId++

    fun strokes(): List<Stroke> =
        sorted ?: strokes.values.sortedWith(compareBy<Stroke>({ it.order }, { it.id })).also { sorted = it }

    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    fun commit(change: Change) {
        if (change.isEmpty) return
        apply(change)
        undoStack.addLast(change)
        redoStack.clear()
    }

    fun undo(): Boolean {
        val c = undoStack.removeLastOrNull() ?: return false
        apply(c.inverse())
        redoStack.addLast(c)
        return true
    }

    fun redo(): Boolean {
        val c = redoStack.removeLastOrNull() ?: return false
        apply(c)
        undoStack.addLast(c)
        return true
    }

    private fun apply(c: Change) {
        c.removed.forEach { strokes.remove(it.id) }
        c.added.forEach {
            strokes[it.id] = it
            nextId = maxOf(nextId, it.id + 1)
        }
        sorted = null
    }
}
