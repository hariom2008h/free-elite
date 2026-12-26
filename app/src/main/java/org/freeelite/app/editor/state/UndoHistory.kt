// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app.editor.state

/**
 * Undo/redo history with explicit drag-transaction support so continuous pointer drags
 * (moving keyframes, dragging Bezier handles, trimming timeline clips) commit as a
 * single undoable step on pointer release.
 */
class UndoHistory<T>(private val maxEntries: Int = 64) {
    private val undoStack = ArrayDeque<T>()
    private val redoStack = ArrayDeque<T>()
    private var transactionStartSnapshot: T? = null

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val isInTransaction: Boolean get() = transactionStartSnapshot != null

    fun recordDiscreteChange(previousState: T, newState: T) {
        if (previousState == newState) return
        transactionStartSnapshot = null
        pushUndo(previousState)
        redoStack.clear()
    }

    fun beginTransaction(snapshot: T) {
        if (transactionStartSnapshot == null) {
            transactionStartSnapshot = snapshot
        }
    }

    fun commitTransaction(finalState: T) {
        val snapshot = transactionStartSnapshot ?: return
        transactionStartSnapshot = null
        if (snapshot != finalState) {
            pushUndo(snapshot)
            redoStack.clear()
        }
    }

    fun cancelTransaction(): T? {
        val snapshot = transactionStartSnapshot
        transactionStartSnapshot = null
        return snapshot
    }

    fun undo(currentState: T): T? {
        transactionStartSnapshot = null
        if (undoStack.isEmpty()) return null
        val prev = undoStack.removeLast()
        redoStack.addLast(currentState)
        return prev
    }

    fun redo(currentState: T): T? {
        transactionStartSnapshot = null
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeLast()
        pushUndo(currentState)
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
        transactionStartSnapshot = null
    }

    private fun pushUndo(state: T) {
        if (undoStack.size >= maxEntries) {
            undoStack.removeFirst()
        }
        undoStack.addLast(state)
    }
}
