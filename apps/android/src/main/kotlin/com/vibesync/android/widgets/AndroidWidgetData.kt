package com.vibesync.android.widgets

import android.content.Context
import com.vibesync.android.navigation.AndroidWidgetRefresh
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.ChecklistItem
import com.vibesync.shared.data.Note
import com.vibesync.shared.data.NoteStatus
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository

sealed interface SingleNoteWidgetContent {
    data object Missing : SingleNoteWidgetContent
    data class Locked(val colorId: String) : SingleNoteWidgetContent
    data class Visible(
        val title: String,
        val body: String,
        val colorId: String
    ) : SingleNoteWidgetContent
}

sealed interface ChecklistWidgetContent {
    data object Missing : ChecklistWidgetContent
    data class Locked(val colorId: String) : ChecklistWidgetContent
    data class Visible(
        val title: String,
        val colorId: String,
        val items: List<ChecklistItem>
    ) : ChecklistWidgetContent
}

/**
 * All widget note reads and writes pass through the same NotesRepository and SQLCipher
 * database used by the Android app. Widget preferences contain only IDs and display options.
 */
object AndroidWidgetData {
    fun singleNote(repository: NotesRepository, noteId: String?): SingleNoteWidgetContent {
        if (noteId.isNullOrBlank()) return SingleNoteWidgetContent.Missing
        val note = repository.getNote(noteId) ?: return SingleNoteWidgetContent.Missing
        if (note.status != NoteStatus.ACTIVE || !note.isPinned) {
            return SingleNoteWidgetContent.Missing
        }
        if (note.isLocked) return SingleNoteWidgetContent.Locked(note.colorId)
        return SingleNoteWidgetContent.Visible(
            title = note.title.ifBlank { "Untitled note" },
            body = note.body,
            colorId = note.colorId
        )
    }

    fun checklist(repository: NotesRepository, noteId: String?): ChecklistWidgetContent {
        if (noteId.isNullOrBlank()) return ChecklistWidgetContent.Missing
        val note = repository.getNote(noteId) ?: return ChecklistWidgetContent.Missing
        if (note.status != NoteStatus.ACTIVE || note.type != NoteType.CHECKLIST) {
            return ChecklistWidgetContent.Missing
        }
        if (note.isLocked) return ChecklistWidgetContent.Locked(note.colorId)
        return ChecklistWidgetContent.Visible(
            title = note.title.ifBlank { "Untitled checklist" },
            colorId = note.colorId,
            items = repository.listChecklistItems(note.id)
        )
    }

    fun pinnedNotes(repository: NotesRepository): List<Note> =
        repository.listNotes(NoteStatus.ACTIVE).filter { it.isPinned }

    fun checklistNotes(repository: NotesRepository): List<Note> =
        repository.listNotes(NoteStatus.ACTIVE).filter { it.type == NoteType.CHECKLIST }

    fun toggleChecklistItem(
        repository: NotesRepository,
        noteId: String,
        itemId: String
    ): Boolean {
        val note = repository.getNote(noteId) ?: return false
        if (note.status != NoteStatus.ACTIVE || note.type != NoteType.CHECKLIST || note.isLocked) {
            return false
        }
        val item = repository.listChecklistItems(noteId).firstOrNull { it.id == itemId }
            ?: return false
        repository.upsertChecklistItem(
            item.copy(isChecked = !item.isChecked, updatedAt = System.currentTimeMillis())
        )
        return true
    }

    fun createQuickNote(
        repository: NotesRepository,
        type: NoteType,
        colorId: String
    ): Note {
        require(colorId in listOf("yellow", "orange", "red", "pink", "purple", "blue", "teal", "green", "gray")) {
            "Unsupported sticky-note color"
        }
        return repository.createNote(type = type, colorId = colorId)
    }
}

object WidgetRepositoryAccess {
    fun <T> withRepository(
        context: Context,
        notifyWidgetsOnChange: Boolean = false,
        block: (NotesRepository) -> T
    ): T {
        val appContext = context.applicationContext
        val database = AndroidEncryptedDatabase.open(appContext)
        try {
            val repository = NotesRepository(database) { System.currentTimeMillis() }
            if (notifyWidgetsOnChange) {
                repository.setOnChangeListener { AndroidWidgetRefresh.request(appContext) }
            }
            return block(repository)
        } finally {
            database.close()
        }
    }
}
