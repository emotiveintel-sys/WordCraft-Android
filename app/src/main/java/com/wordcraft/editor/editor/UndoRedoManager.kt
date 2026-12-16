package com.wordcraft.editor.editor

import android.text.SpannableStringBuilder
import android.text.Spanned

class UndoRedoManager(private val maxHistory: Int = 50) {

    data class Snapshot(
        val content: SpannableStringBuilder,
        val selectionStart: Int,
        val selectionEnd: Int
    )

    private val undoStack = ArrayDeque<Snapshot>()
    private val redoStack = ArrayDeque<Snapshot>()

    fun record(content: Spanned, selStart: Int, selEnd: Int) {
        val copy = SpannableStringBuilder(content)
        val last = undoStack.lastOrNull()
        if (last != null && last.content.toString() == copy.toString() &&
            last.content.getSpans(0, last.content.length, Any::class.java).size ==
            copy.getSpans(0, copy.length, Any::class.java).size
        ) {
            return
        }
        undoStack.addLast(Snapshot(copy, selStart, selEnd))
        if (undoStack.size > maxHistory) {
            undoStack.removeFirst()
        }
        redoStack.clear()
    }

    fun canUndo(): Boolean = undoStack.size > 1
    fun canRedo(): Boolean = redoStack.isNotEmpty()

    fun undo(): Snapshot? {
        if (undoStack.size <= 1) return null
        val current = undoStack.removeLast()
        redoStack.addLast(current)
        val prev = undoStack.last()
        return Snapshot(SpannableStringBuilder(prev.content), prev.selectionStart, prev.selectionEnd)
    }

    fun redo(): Snapshot? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeLast()
        undoStack.addLast(next)
        return Snapshot(SpannableStringBuilder(next.content), next.selectionStart, next.selectionEnd)
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
