package com.vibesync.android.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService

class ChecklistWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        ChecklistRemoteViewsFactory(applicationContext, intent)
}

private class ChecklistRemoteViewsFactory(
    private val context: Context,
    intent: Intent
) : RemoteViewsService.RemoteViewsFactory {
    private val noteId = intent.getStringExtra(WidgetActionReceiver.EXTRA_NOTE_ID).orEmpty()
    private var rows: List<com.vibesync.shared.data.ChecklistItem> = emptyList()

    override fun onCreate() = Unit

    override fun onDataSetChanged() {
        rows = runCatching {
            WidgetRepositoryAccess.withRepository(context) {
                (AndroidWidgetData.checklist(it, noteId) as? ChecklistWidgetContent.Visible)
                    ?.items
                    .orEmpty()
                    .take(100)
            }
        }.getOrDefault(emptyList())
    }

    override fun onDestroy() {
        rows = emptyList()
    }

    override fun getCount(): Int = rows.size

    override fun getViewAt(position: Int): RemoteViews? {
        val item = rows.getOrNull(position) ?: return null
        return RemoteViews(context.packageName, R.layout.widget_checklist_item).apply {
            setBoolean(R.id.widget_checklist_item_toggle, "setChecked", item.isChecked)
            setTextViewText(R.id.widget_checklist_item_toggle, item.content)
            val fillIn = Intent().apply {
                action = WidgetActionReceiver.ACTION_CHECKLIST_TOGGLE
                putExtra(WidgetActionReceiver.EXTRA_NOTE_ID, item.noteId)
                putExtra(WidgetActionReceiver.EXTRA_ITEM_ID, item.id)
            }
            setOnClickFillInIntent(R.id.widget_checklist_item_toggle, fillIn)
        }
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = rows.getOrNull(position)?.id?.hashCode()?.toLong() ?: position.toLong()
    override fun hasStableIds(): Boolean = true
}
