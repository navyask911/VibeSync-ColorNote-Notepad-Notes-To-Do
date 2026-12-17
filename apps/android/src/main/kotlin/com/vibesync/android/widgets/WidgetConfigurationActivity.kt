package com.vibesync.android.widgets

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import com.vibesync.shared.StickyNotePalette
import com.vibesync.shared.data.Note
import com.vibesync.shared.data.NoteType

/** Launcher configuration: store only the selected note ID, quick-create type, and color. */
class WidgetConfigurationActivity : Activity() {
    private var widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var providerName: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)

        widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider
        providerName = provider?.className.orEmpty().substringAfterLast('.')

        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        when (providerName) {
            "QuickStickyWidgetProvider" -> showQuickOptions()
            "SingleNoteWidgetProvider" -> loadNoteChoices(pinnedOnly = true)
            "ChecklistWidgetProvider" -> loadNoteChoices(pinnedOnly = false)
            else -> finish()
        }
    }

    private fun showQuickOptions() {
        val options = StickyNotePalette.colors.flatMap { color ->
            listOf(
                QuickOption(NoteType.TEXT, color.name.lowercase(), "New " + color.displayName.lowercase() + " note"),
                QuickOption(NoteType.CHECKLIST, color.name.lowercase(), "New " + color.displayName.lowercase() + " checklist")
            )
        }
        AlertDialog.Builder(this)
            .setTitle("Quick Sticky Shortcut")
            .setSingleChoiceItems(options.map { it.label }.toTypedArray(), 0) { dialog, selected ->
                val option = options[selected]
                WidgetPreferences.setQuick(this, widgetId, option.type, option.colorId)
                dialog.dismiss()
                finishConfigured()
            }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun loadNoteChoices(pinnedOnly: Boolean) {
        Thread {
            val result = runCatching {
                WidgetRepositoryAccess.withRepository(this) { repository ->
                    if (pinnedOnly) AndroidWidgetData.pinnedNotes(repository)
                    else AndroidWidgetData.checklistNotes(repository)
                }
            }
            runOnUiThread {
                val notes = result.getOrElse {
                    AlertDialog.Builder(this)
                        .setTitle("VibeSync is unavailable")
                        .setMessage("The encrypted local notes database could not be opened. No widget data was changed.")
                        .setPositiveButton("OK") { _, _ -> finish() }
                        .show()
                    return@runOnUiThread
                }
                showNoteChoices(notes, pinnedOnly)
            }
        }.start()
    }

    private fun showNoteChoices(notes: List<Note>, pinnedOnly: Boolean) {
        val title = if (pinnedOnly) "Choose a pinned note" else "Choose a checklist"
        if (notes.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(
                    if (pinnedOnly) {
                        "No active pinned notes were found. Pin a note in VibeSync, then edit this widget."
                    } else {
                        "No active checklist notes were found. Create a checklist in VibeSync, then edit this widget."
                    }
                )
                .setPositiveButton("Done") { _, _ ->
                    WidgetPreferences.setNoteId(this, widgetId, "")
                    finishConfigured()
                }
                .setNegativeButton("Cancel") { _, _ -> finish() }
                .show()
            return
        }

        val labels = notes.mapIndexed { index, note ->
            if (note.isLocked) {
                "Locked Note " + (index + 1)
            } else {
                note.title.ifBlank {
                    if (note.type == NoteType.CHECKLIST) "Untitled checklist" else "Untitled note"
                }
            }
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(labels) { _, selected ->
                WidgetPreferences.setNoteId(this, widgetId, notes[selected].id)
                finishConfigured()
            }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun finishConfigured() {
        setResult(
            RESULT_OK,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        )
        finish()
    }

    private data class QuickOption(
        val type: NoteType,
        val colorId: String,
        val label: String
    )
}
