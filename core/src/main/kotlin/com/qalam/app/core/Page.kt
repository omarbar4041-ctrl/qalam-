package com.qalam.app.core

class Page {
    private val strokes = HashMap<Long, Stroke>()
    private val undoStack = ArrayDeque<Change>()
    private val redoStack = ArrayDeque<Change>()
    private var sorted: List<Stroke>? = null
    var nextId = 1L
        private set

    /** How many old steps have been dropped from undo. */
    var forgotten = 0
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
        // an endless history fills the memory and slows the app the longer it is used
        while (undoStack.size > UNDO_LIMIT) {
            undoStack.removeFirst()
            forgotten++
        }
    }

    /**
     * The same page written short: the writing as it was before the steps undo can still take back,
     * then those steps. Null unless a long history can be dropped without changing anything.
     */
    fun compacted(): List<Change>? {
        // with fewer steps than the limit, the first record itself could be undone
        if (forgotten < UNDO_LIMIT || undoStack.size != UNDO_LIMIT || redoStack.isNotEmpty()) return null
        val base = HashMap(strokes)
        for (i in undoStack.indices.reversed()) {
            val c = undoStack[i]
            c.added.forEach { base.remove(it.id) }
            c.removed.forEach { base[it.id] = it }
        }
        // an empty first record would not count as a step, and is not needed
        val first = Change(emptyList(), base.values.sortedWith(compareBy<Stroke>({ it.order }, { it.id })))
        return (if (first.isEmpty) emptyList() else listOf(first)) + undoStack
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

    companion object { const val UNDO_LIMIT = 200 }
}
