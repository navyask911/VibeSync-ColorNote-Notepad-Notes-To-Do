package com.vibesync.android.widgets

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vibesync.android.navigation.AndroidWidgetRefresh
import com.vibesync.shared.data.NoteType

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                when (intent.action) {
                    ACTION_QUICK_CREATE -> {
                        val widgetId = intent.getIntExtra(
                            AppWidgetManager.EXTRA_APPWIDGET_ID,
                            AppWidgetManager.INVALID_APPWIDGET_ID
                        )
                        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                            val type = WidgetPreferences.quickType(appContext, widgetId)
                            val color = WidgetPreferences.quickColor(appContext, widgetId)
                            val note = WidgetRepositoryAccess.withRepository(appContext, notifyWidgetsOnChange = true) {
                                AndroidWidgetData.createQuickNote(it, type, color)
                            }
                            appContext.startActivity(openNoteIntent(appContext, note.id))
                        }
                    }
                    ACTION_CHECKLIST_TOGGLE -> {
                        val noteId = intent.getStringExtra(EXTRA_NOTE_ID).orEmpty()
                        val itemId = intent.getStringExtra(EXTRA_ITEM_ID).orEmpty()
                        if (noteId.isNotBlank() && itemId.isNotBlank()) {
                            WidgetRepositoryAccess.withRepository(appContext, notifyWidgetsOnChange = true) {
                                AndroidWidgetData.toggleChecklistItem(it, noteId, itemId)
                            }
                            AndroidWidgetRefresh.request(appContext)
                        }
                    }
                }
            } catch (_: Exception) {
                AndroidWidgetRefresh.request(appContext)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_QUICK_CREATE = "com.vibesync.android.widgets.action.QUICK_CREATE"
        const val ACTION_CHECKLIST_TOGGLE = "com.vibesync.android.widgets.action.CHECKLIST_TOGGLE"
        const val EXTRA_NOTE_ID = "com.vibesync.android.widgets.extra.NOTE_ID"
        const val EXTRA_ITEM_ID = "com.vibesync.android.widgets.extra.ITEM_ID"
    }
}
