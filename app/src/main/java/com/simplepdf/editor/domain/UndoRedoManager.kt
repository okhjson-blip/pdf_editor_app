package com.simplepdf.editor.domain

import com.simplepdf.editor.domain.model.TextEditPatch

/**
 * Immutable snapshot-based Undo/Redo manager for text edit patches.
 */
class UndoRedoManager(
    private val maxHistory: Int = 50
) {
    private val undoStack = ArrayDeque<Map<String, TextEditPatch>>()
    private val redoStack = ArrayDeque<Map<String, TextEditPatch>>()

    var current: Map<String, TextEditPatch> = emptyMap()
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun commit(nextState: Map<String, TextEditPatch>) {
        if (nextState == current) return
        undoStack.addLast(current)
        while (undoStack.size > maxHistory) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        current = nextState.toMap()
    }

    fun undo(): Map<String, TextEditPatch> {
        if (undoStack.isEmpty()) return current
        redoStack.addLast(current)
        current = undoStack.removeLast()
        return current
    }

    fun redo(): Map<String, TextEditPatch> {
        if (redoStack.isEmpty()) return current
        undoStack.addLast(current)
        current = redoStack.removeLast()
        return current
    }

    fun reset(initialState: Map<String, TextEditPatch> = emptyMap()) {
        undoStack.clear()
        redoStack.clear()
        current = initialState.toMap()
    }
}
