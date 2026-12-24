package com.simplepdf.editor.domain

import com.simplepdf.editor.domain.model.EditableTextLine
import com.simplepdf.editor.domain.model.NormRect
import com.simplepdf.editor.domain.model.PdfRect
import com.simplepdf.editor.domain.model.TextEditPatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoRedoManagerTest {

    private fun sampleLine(id: String, text: String) = EditableTextLine(
        id = id,
        pageIndex = 0,
        text = text,
        pdfBounds = PdfRect(50f, 700f, 250f, 714f),
        normalizedBounds = NormRect(0.1f, 0.1f, 0.5f, 0.12f),
        baselinePdfX = 50f,
        baselinePdfY = 702f,
        textAngleRad = 0f,
        fontSizePt = 12f,
        maxAvailableWidthPt = 400f
    )

    @Test
    fun commitUndoRedoLifecycle() {
        val manager = UndoRedoManager()
        assertFalse(manager.canUndo)
        assertFalse(manager.canRedo)

        val line = sampleLine("p0_l0", "원본 문장")
        val p1 = TextEditPatch("p0_l0", 0, line, "수정 1")
        val p2 = TextEditPatch("p0_l0", 0, line, "수정 2")

        manager.commit(mapOf(p1.lineId to p1))
        assertTrue(manager.canUndo)
        assertFalse(manager.canRedo)
        assertEquals("수정 1", manager.current["p0_l0"]?.newText)

        manager.commit(mapOf(p2.lineId to p2))
        assertEquals("수정 2", manager.current["p0_l0"]?.newText)

        manager.undo()
        assertEquals("수정 1", manager.current["p0_l0"]?.newText)
        assertTrue(manager.canRedo)

        manager.undo()
        assertTrue(manager.current.isEmpty())
        assertFalse(manager.canUndo)

        manager.redo()
        assertEquals("수정 1", manager.current["p0_l0"]?.newText)

        // New commit clears redo stack
        val p3 = TextEditPatch("p0_l0", 0, line, "새 분기")
        manager.commit(mapOf(p3.lineId to p3))
        assertFalse(manager.canRedo)
        assertEquals("새 분기", manager.current["p0_l0"]?.newText)
    }

    @Test
    fun respectsMaxHistoryLimit() {
        val manager = UndoRedoManager(maxHistory = 3)
        val line = sampleLine("p0_l0", "원본")
        repeat(5) { idx ->
            val patch = TextEditPatch("p0_l0", 0, line, "버전 $idx")
            manager.commit(mapOf(patch.lineId to patch))
        }
        var undoSteps = 0
        while (manager.canUndo) {
            manager.undo()
            undoSteps++
        }
        assertEquals(3, undoSteps)
    }
}
