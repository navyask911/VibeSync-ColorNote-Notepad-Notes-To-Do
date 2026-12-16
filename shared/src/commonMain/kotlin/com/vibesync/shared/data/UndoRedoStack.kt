package com.vibesync.shared.data

/** A bounded command-history stack. Create one instance for each active editor session. */
class UndoRedoStack<T>(
    initial: T,
    private val capacity: Int = 100
) {
    init { require(capacity >= 2) }

    private val history = mutableListOf(initial)
    private var position = 0

    val canUndo: Boolean get() = position > 0
    val canRedo: Boolean get() = position < history.lastIndex
    val current: T get() = history[position]

    fun push(value: T) {
        if (value == current) return
        while (history.lastIndex > position) history.removeAt(history.lastIndex)
        history += value
        if (history.size > capacity) history.removeAt(0)
        position = history.lastIndex
    }

    fun undo(): T? {
        if (!canUndo) return null
        position--
        return current
    }

    fun redo(): T? {
        if (!canRedo) return null
        position++
        return current
    }
}
