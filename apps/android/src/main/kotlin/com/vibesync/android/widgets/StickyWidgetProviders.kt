package com.vibesync.android.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.vibesync.android.MainActivity
import com.vibesync.android.R
import com.vibesync.shared.StickyNotePalette
import com.vibesync.shared.data.NoteType
import com.vibesync.android.navigation.AndroidWidgetRefresh
import com.vibesync.android.navigation.currentAndroidUiText

internal object WidgetPreferences {
    private const val PREFS = "vibesync_home_widget_settings"

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun quickType(context: Context, widgetId: Int): NoteType =
        runCatching {
            NoteType.valueOf(preferences(context).getString("quick.type." + widgetId, NoteType.TEXT.name)!!)
        }.getOrDefault(NoteType.TEXT)

    fun quickColor(context: Context, widgetId: Int): String =
        preferences(context).getString("quick.color." + widgetId, "yellow") ?: "yellow"

    fun setQuick(context: Context, widgetId: Int, type: NoteType, colorId: String) {
        preferences(context).edit()
            .putString("quick.type." + widgetId, type.name)
            .putString("quick.color." + widgetId, colorId)
            .apply()
    }

    fun noteId(context: Context, widgetId: Int): String? =
        preferences(context).getString("note.id." + widgetId, null)

    fun setNoteId(context: Context, widgetId: Int, noteId: String) {
        preferences(context).edit().putString("note.id." + widgetId, noteId).apply()
    }

    fun clear(context: Context, widgetIds: IntArray) {
        val editor = preferences(context).edit()
        widgetIds.forEach { id ->
            editor.remove("quick.type." + id)
                .remove("quick.color." + id)
                .remove("note.id." + id)
        }
        editor.apply()
    }
}

abstract class AsyncAppWidgetProvider : AppWidgetProvider() {
    protected abstract fun render(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray
    )

    private fun renderAsync(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val pending = goAsync()
        Thread {
            try {
                render(context.applicationContext, manager, ids)
            } catch (_: Exception) {
                // A locked/unavailable SQLCipher database must not crash the launcher process.
            } finally {
                pending.finish()
            }
        }.start()
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        renderAsync(context, manager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        renderAsync(context, manager, intArrayOf(appWidgetId))
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == AndroidWidgetRefresh.ACTION_REFRESH_WIDGETS) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, javaClass))
            renderAsync(context, manager, ids)
            return
        }
        super.onReceive(context, intent)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetPreferences.clear(context, appWidgetIds)
        super.onDeleted(context, appWidgetIds)
    }
}

class QuickStickyWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id -> render(context, manager, id) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) = render(context, manager, appWidgetId)

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetPreferences.clear(context, appWidgetIds)
        super.onDeleted(context, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == AndroidWidgetRefresh.ACTION_REFRESH_WIDGETS) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, javaClass)).forEach {
                render(context, manager, it)
            }
            return
        }
        super.onReceive(context, intent)
    }

    private fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val type = WidgetPreferences.quickType(context, widgetId)
        val colorId = WidgetPreferences.quickColor(context, widgetId)
        val token = stickyToken(colorId)
        val views = RemoteViews(context.packageName, R.layout.widget_quick_sticky).apply {
            setTextViewText(
                R.id.widget_quick_label,
                if (type == NoteType.CHECKLIST) context.getString(R.string.widget_new_color_checklist, currentAndroidUiText("color.${colorId.lowercase()}").lowercase()) else context.getString(R.string.widget_new_color_note, currentAndroidUiText("color.${colorId.lowercase()}").lowercase())
            )
            setInt(R.id.widget_quick_root, "setBackgroundColor", token.background.toArgb())
            setTextColor(R.id.widget_quick_label, token.foreground.toArgb())
            val createIntent = Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ACTION_QUICK_CREATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            val pending = PendingIntent.getBroadcast(
                context,
                widgetId + 1200,
                createIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setOnClickPendingIntent(R.id.widget_quick_root, pending)
        }
        manager.updateAppWidget(widgetId, views)
    }
}

class SingleNoteWidgetProvider : AsyncAppWidgetProvider() {
    override fun render(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { id ->
            val noteId = WidgetPreferences.noteId(context, id)
            val state = runCatching {
                WidgetRepositoryAccess.withRepository(context) {
                    AndroidWidgetData.singleNote(it, noteId)
                }
            }.getOrElse { SingleNoteWidgetContent.Missing }
            val colorId = when (state) {
                is SingleNoteWidgetContent.Locked -> state.colorId
                is SingleNoteWidgetContent.Visible -> state.colorId
                SingleNoteWidgetContent.Missing -> "gray"
            }
            val token = stickyToken(colorId)
            val views = RemoteViews(context.packageName, R.layout.widget_single_note).apply {
                setInt(R.id.widget_single_root, "setBackgroundColor", token.background.toArgb())
                setTextColor(R.id.widget_single_title, token.foreground.toArgb())
                setTextColor(R.id.widget_single_body, token.foreground.toArgb())
                when (state) {
                    SingleNoteWidgetContent.Missing -> {
                        setTextViewText(R.id.widget_single_title, context.getString(R.string.widget_pin_note_prompt))
                        setTextViewText(R.id.widget_single_body, context.getString(R.string.widget_choose_pinned_in_settings))
                    }
                    is SingleNoteWidgetContent.Locked -> {
                        setTextViewText(R.id.widget_single_title, context.getString(R.string.widget_locked_note_hint))
                        setTextViewText(R.id.widget_single_body, "")
                    }
                    is SingleNoteWidgetContent.Visible -> {
                        setTextViewText(R.id.widget_single_title, state.title)
                        setTextViewText(
                            R.id.widget_single_body,
                            state.body.trim().take(180)
                        )
                    }
                }
                setOnClickPendingIntent(
                    R.id.widget_single_root,
                    openNotePendingIntent(context, id, noteId)
                )
            }
            manager.updateAppWidget(id, views)
        }
    }
}

class ChecklistWidgetProvider : AsyncAppWidgetProvider() {
    override fun render(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { id ->
            val noteId = WidgetPreferences.noteId(context, id)
            val state = runCatching {
                WidgetRepositoryAccess.withRepository(context) {
                    AndroidWidgetData.checklist(it, noteId)
                }
            }.getOrElse { ChecklistWidgetContent.Missing }
            val colorId = when (state) {
                is ChecklistWidgetContent.Locked -> state.colorId
                is ChecklistWidgetContent.Visible -> state.colorId
                ChecklistWidgetContent.Missing -> "gray"
            }
            val token = stickyToken(colorId)
            val views = RemoteViews(context.packageName, R.layout.widget_checklist).apply {
                setInt(R.id.widget_checklist_root, "setBackgroundColor", token.background.toArgb())
                setTextColor(R.id.widget_checklist_header, token.foreground.toArgb())
                setTextColor(R.id.widget_checklist_locked, token.foreground.toArgb())
                setTextColor(R.id.widget_checklist_empty, token.foreground.toArgb())
                when (state) {
                    ChecklistWidgetContent.Missing -> {
                        setTextViewText(R.id.widget_checklist_header, context.getString(R.string.widget_choose_checklist))
                        setViewVisibility(R.id.widget_checklist_locked, android.view.View.GONE)
                        setViewVisibility(R.id.widget_checklist_list, android.view.View.GONE)
                        setViewVisibility(R.id.widget_checklist_empty, android.view.View.VISIBLE)
                        setTextViewText(R.id.widget_checklist_empty, context.getString(R.string.widget_add_checklist_prompt))
                    }
                    is ChecklistWidgetContent.Locked -> {
                        setTextViewText(R.id.widget_checklist_header, "")
                        setTextViewText(R.id.widget_checklist_locked, context.getString(R.string.widget_locked_note_hint))
                        setViewVisibility(R.id.widget_checklist_locked, android.view.View.VISIBLE)
                        setViewVisibility(R.id.widget_checklist_list, android.view.View.GONE)
                        setViewVisibility(R.id.widget_checklist_empty, android.view.View.GONE)
                    }
                    is ChecklistWidgetContent.Visible -> {
                        setTextViewText(R.id.widget_checklist_header, state.title)
                        setViewVisibility(R.id.widget_checklist_locked, android.view.View.GONE)
                        setViewVisibility(R.id.widget_checklist_list, android.view.View.VISIBLE)
                        setViewVisibility(R.id.widget_checklist_empty, android.view.View.VISIBLE)
                        setTextViewText(
                            R.id.widget_checklist_empty,
                            if (state.items.isEmpty()) context.getString(R.string.widget_no_checklist_items) else " "
                        )
                        val serviceIntent = Intent(context, ChecklistWidgetService::class.java).apply {
                            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                            putExtra(WidgetActionReceiver.EXTRA_NOTE_ID, noteId)
                            data = Uri.parse("vibesync-widget://checklist/" + id + "/" + noteId)
                        }
                        setRemoteAdapter(R.id.widget_checklist_list, serviceIntent)
                        setEmptyView(R.id.widget_checklist_list, R.id.widget_checklist_empty)
                        val templateIntent = Intent(context, WidgetActionReceiver::class.java).apply {
                            action = WidgetActionReceiver.ACTION_CHECKLIST_TOGGLE
                            putExtra(WidgetActionReceiver.EXTRA_NOTE_ID, noteId)
                        }
                        val mutability = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                        val template = PendingIntent.getBroadcast(
                            context,
                            id + 8400,
                            templateIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or mutability
                        )
                        setPendingIntentTemplate(R.id.widget_checklist_list, template)
                    }
                }
                setOnClickPendingIntent(
                    R.id.widget_checklist_header,
                    openNotePendingIntent(context, id + 4000, noteId)
                )
            }
            manager.updateAppWidget(id, views)
            if (Build.VERSION.SDK_INT >= 11) {
                @Suppress("DEPRECATION")
                manager.notifyAppWidgetViewDataChanged(id, R.id.widget_checklist_list)
            }
        }
    }
}

private fun stickyToken(colorId: String) =
    StickyNotePalette.colors.firstOrNull { it.name.equals(colorId, ignoreCase = true) }
        ?: StickyNotePalette.colors.first()

internal fun openNoteIntent(context: Context, noteId: String?): Intent =
    Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        data = Uri.parse(if (noteId.isNullOrBlank()) "vibesync://notes" else "vibesync://notes/" + Uri.encode(noteId))
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

private fun openNotePendingIntent(context: Context, requestCode: Int, noteId: String?): PendingIntent =
    PendingIntent.getActivity(
        context,
        requestCode + 7000,
        openNoteIntent(context, noteId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
