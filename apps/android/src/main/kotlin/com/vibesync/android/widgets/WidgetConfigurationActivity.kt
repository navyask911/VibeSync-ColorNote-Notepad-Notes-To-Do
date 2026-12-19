package com.vibesync.android.widgets

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import com.vibesync.android.R
import com.vibesync.android.navigation.currentAndroidUiText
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
                QuickOption(
                    NoteType.TEXT,
                    color.name.lowercase(),
                    getString(R.string.widget_new_color_note, currentAndroidUiText("color.${color.name.lowercase()}").lowercase())
                ),
                QuickOption(
                    NoteType.CHECKLIST,
                    color.name.lowercase(),
                    getString(R.string.widget_new_color_checklist, currentAndroidUiText("color.${color.name.lowercase()}").lowercase())
                )
            )
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.widget_quick_sticky_shortcut))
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
                        .setTitle(getString(R.string.widget_vibe_sync_unavailable))
                        .setMessage(getString(R.string.widget_database_unavailable))
                        .setPositiveButton(android.R.string.ok) { _, _ -> finish() }
                        .show()
                    return@runOnUiThread
                }
                showNoteChoices(notes, pinnedOnly)
            }
        }.start()
    }

    private fun showNoteChoices(notes: List<Note>, pinnedOnly: Boolean) {
        val title = getString(if (pinnedOnly) R.string.widget_choose_pinned_note else R.string.widget_choose_checklist)
        if (notes.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(
                    if (pinnedOnly) {
                        getString(R.string.widget_no_active_pinned_notes)
                    } else {
                        getString(R.string.widget_no_active_checklist_notes)
                    }
                )
                .setPositiveButton(getString(R.string.widget_done)) { _, _ ->
                    WidgetPreferences.setNoteId(this, widgetId, "")
                    finishConfigured()
                }
                .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
                .show()
            return
        }

        val labels = notes.mapIndexed { index, note ->
            if (note.isLocked) {
                getString(R.string.widget_locked_note_number, index + 1)
            } else {
                note.title.ifBlank {
                    if (note.type == NoteType.CHECKLIST) getString(R.string.widget_untitled_checklist) else getString(R.string.widget_untitled_note)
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
