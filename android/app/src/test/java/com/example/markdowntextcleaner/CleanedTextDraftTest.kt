package com.example.markdowntextcleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CleanedTextDraftTest {
    @Test
    fun cleansSourceOnceAndExportsTheExactEdits() {
        val cleaned = CleanedTextDraft().clean("  **Hello**\r\n\tworld  ")
        assertEquals("**Hello** world", cleaned.text)
        val edited = cleaned.edit("**Hello**  world\n\nNew paragraph 🌿")
        assertEquals("**Hello**  world\n\nNew paragraph 🌿", edited.textForExport)
    }

    @Test
    fun deletingAllTextLeavesAnEditableDraft() {
        val empty = CleanedTextDraft().clean("hello").edit("")
        assertEquals("", empty.text)
        assertNull(empty.textForExport)
        assertEquals("rewrite", empty.edit("rewrite").textForExport)
        assertNull(empty.clear().text)
    }

    @Test
    fun filePickerKeepsTheEditedTextThatWasVisibleWhenSaveWasTapped() {
        val saving = CleanedTextDraft().clean("original").edit("final\ntext").beginSave()
        val sharedDuringPicker = saving.clean("different\nshare")
        assertEquals("different share", sharedDuringPicker.textForExport)
        assertEquals("final\ntext", sharedDuringPicker.pendingSave)
        assertNull(sharedDuringPicker.endSave().pendingSave)
    }
}
