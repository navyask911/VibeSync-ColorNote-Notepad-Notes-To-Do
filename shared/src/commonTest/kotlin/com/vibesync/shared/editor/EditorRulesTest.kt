package com.vibesync.shared.editor

import com.vibesync.shared.data.ChecklistItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditorRulesTest {
    @Test
    fun wordAndCharacterCountersHandleEmptyAndUnicodeText() {
        assertEquals(0, EditorTextRules.wordCount("  "))
        assertEquals(3, EditorTextRules.wordCount("one café\nthree"))
        assertEquals(3, EditorTextRules.characterCount("A😀B"))
    }

    @Test
    fun viewModeEntityDetectionFindsUrlsEmailsAndPhoneNumbers() {
        val value = "Visit https://vibesyncro.com/help, mail admin@vibesyncro.com or call +1 (555) 123-4567."
        val entities = EditorTextRules.detectEntities(value)
        assertEquals(
            listOf(DetectedEntityKind.URL, DetectedEntityKind.EMAIL, DetectedEntityKind.PHONE),
            entities.map { it.kind }
        )
        assertEquals("https://vibesyncro.com/help", entities.first().value)
    }

    @Test
    fun checklistSupportsToggleReorderMoveCheckedAndUncheckAll() {
        val items = listOf(
            item("a", false, 0), item("b", true, 1), item("c", false, 2)
        )
        val reordered = ChecklistEditorOperations.reorder(items, 0, 2)
        assertEquals(listOf("b", "c", "a"), reordered.map { it.id })
        val toggled = ChecklistEditorOperations.toggle(reordered, "c")
        assertTrue(toggled.single { it.id == "c" }.isChecked)
        val moved = ChecklistEditorOperations.moveCheckedToBottom(toggled)
        assertEquals(listOf("a", "b", "c"), moved.map { it.id })
        assertTrue(ChecklistEditorOperations.isComplete(ChecklistEditorOperations.uncheckAll(moved).map {
            it.copy(isChecked = true)
        }))
        assertFalse(ChecklistEditorOperations.isComplete(emptyList()))
        assertTrue(ChecklistEditorOperations.uncheckAll(moved).none { it.isChecked })
    }

    private fun item(id: String, checked: Boolean, order: Long) =
        ChecklistItem(id, "note", id, checked, order, 1L)
}
