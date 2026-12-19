package com.vibesync.android

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vibesync.android.widgets.AndroidWidgetData
import com.vibesync.android.widgets.ChecklistWidgetContent
import com.vibesync.android.widgets.SingleNoteWidgetContent
import com.vibesync.android.widgets.WidgetRepositoryAccess
import com.vibesync.android.widgets.openNoteIntent
import com.vibesync.shared.data.AndroidEncryptedDatabase
import com.vibesync.shared.data.AndroidNotesContainer
import com.vibesync.shared.data.ChecklistItem
import com.vibesync.shared.data.NoteType
import com.vibesync.shared.data.NotesRepository
import com.vibesync.shared.navigation.ShellRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AndroidWidgetsWorkflowTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun singleNoteWidgetBindsPinnedNoteAndExactStickyColor() = withRepository { repository ->
        val note = repository.createNote(
            type = NoteType.TEXT,
            title = "Widget reference",
            body = "The note body stays in the encrypted repository.",
            colorId = "teal"
        )
        repository.updateNote(note.id) { it.copy(isPinned = true) }

        val widget = AndroidWidgetData.singleNote(repository, note.id)
        assertTrue(widget is SingleNoteWidgetContent.Visible)
        widget as SingleNoteWidgetContent.Visible
        assertEquals("Widget reference", widget.title)
        assertEquals("The note body stays in the encrypted repository.", widget.body)
        assertEquals("teal", widget.colorId)
    }

    @Test
    fun lockedNoteAndChecklistWidgetsReturnOnlyMaskedStates() = withRepository { repository ->
        val note = repository.createNote(
            type = NoteType.TEXT,
            title = "Private title",
            body = "Private note body",
            colorId = "purple"
        )
        repository.updateNote(note.id) { it.copy(isPinned = true, isLocked = true) }
        val noteWidget = AndroidWidgetData.singleNote(repository, note.id)
        assertTrue(noteWidget is SingleNoteWidgetContent.Locked)
        assertEquals("purple", (noteWidget as SingleNoteWidgetContent.Locked).colorId)

        val checklist = repository.createNote(
            type = NoteType.CHECKLIST,
            title = "Secret checklist",
            body = "Checklist body must stay masked",
            colorId = "red"
        )
        repository.upsertChecklistItem(
            ChecklistItem("locked-item", checklist.id, "Secret task text", false, 0, System.currentTimeMillis())
        )
        repository.updateNote(checklist.id) { it.copy(isLocked = true) }
        val checklistWidget = AndroidWidgetData.checklist(repository, checklist.id)
        assertTrue(checklistWidget is ChecklistWidgetContent.Locked)
        assertEquals("red", (checklistWidget as ChecklistWidgetContent.Locked).colorId)
    }

    @Test
    fun checklistWidgetTogglePersistsThroughNotesRepositoryAndDatabaseReopen() {
        val databaseName = "widget-checklist-" + UUID.randomUUID() + ".db"
        val file = context.getDatabasePath(databaseName)
        var database = AndroidEncryptedDatabase.open(context, databaseName)
        val repository = NotesRepository(database) { System.currentTimeMillis() }
        try {
            val note = repository.createNote(NoteType.CHECKLIST, "Today", colorId = "blue")
            repository.upsertChecklistItem(
                ChecklistItem("widget-task-1", note.id, "Buy milk", false, 0, System.currentTimeMillis())
            )
            repository.upsertChecklistItem(
                ChecklistItem("widget-task-2", note.id, "Read notes", true, 1, System.currentTimeMillis())
            )

            val before = AndroidWidgetData.checklist(repository, note.id) as ChecklistWidgetContent.Visible
            assertEquals(listOf(false, true), before.items.map { it.isChecked })
            assertTrue(AndroidWidgetData.toggleChecklistItem(repository, note.id, "widget-task-1"))
            val after = AndroidWidgetData.checklist(repository, note.id) as ChecklistWidgetContent.Visible
            assertEquals(listOf(true, true), after.items.map { it.isChecked })

            database.close()
            database = AndroidEncryptedDatabase.open(context, databaseName)
            val reopened = NotesRepository(database) { System.currentTimeMillis() }
            assertEquals(true, reopened.listChecklistItems(note.id).first { it.id == "widget-task-1" }.isChecked)
        } finally {
            runCatching { database.close() }
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun widgetToggleUsesTheSameApplicationScopedDatabaseAndRepositoryAsTheApp() {
        val appStore = AndroidNotesContainer.get(context)
        val widgetStore = WidgetRepositoryAccess.store(context)

        assertSame(appStore, widgetStore)
        assertSame(appStore.database, widgetStore.database)
        assertSame(appStore.repository, widgetStore.repository)
        assertEquals(
            context.getDatabasePath(AndroidNotesContainer.DATABASE_NAME).absolutePath,
            appStore.databasePath
        )

        val note = appStore.repository.createNote(NoteType.CHECKLIST, "Shared widget handle")
        try {
            appStore.repository.upsertChecklistItem(
                ChecklistItem("shared-widget-task", note.id, "Visible in app", false, 0, System.currentTimeMillis())
            )

            val widgetToggle = WidgetRepositoryAccess.withRepository(context) { widgetRepository ->
                assertSame(appStore.repository, widgetRepository)
                AndroidWidgetData.toggleChecklistItem(widgetRepository, note.id, "shared-widget-task")
            }

            assertTrue(widgetToggle)
            assertTrue(
                "The app-side repository must observe the widget toggle without reopening SQLCipher",
                appStore.repository.listChecklistItems(note.id)
                    .first { it.id == "shared-widget-task" }.isChecked
            )
        } finally {
            appStore.repository.deleteNote(note.id)
        }
    }

    @Test
    fun quickShortcutCreatesSelectedColoredNoteOrChecklistAndTargetsItsEditor() =
        withRepository { repository ->
            val note = AndroidWidgetData.createQuickNote(repository, NoteType.TEXT, "pink")
            val checklist = AndroidWidgetData.createQuickNote(repository, NoteType.CHECKLIST, "green")

            assertEquals(NoteType.TEXT, repository.getNote(note.id)?.type)
            assertEquals("pink", repository.getNote(note.id)?.colorId)
            assertEquals(NoteType.CHECKLIST, repository.getNote(checklist.id)?.type)
            assertEquals("green", repository.getNote(checklist.id)?.colorId)

            val launch = openNoteIntent(context, note.id)
            assertEquals("vibesync://notes/" + note.id, launch.dataString)
            assertEquals(MainActivity::class.java.name, launch.component?.className)
            val route = ShellRoute.parseDeepLink(launch.dataString)
            assertEquals(note.id, route?.noteId)
        }

    @Test
    fun noteAndChecklistMutationsRequestWidgetRefresh() = withRepository { repository ->
        var refreshRequests = 0
        repository.setOnChangeListener { refreshRequests += 1 }

        val note = repository.createNote(NoteType.CHECKLIST, "Refresh me")
        repository.upsertChecklistItem(
            ChecklistItem("refresh-task", note.id, "Change me", false, 0, System.currentTimeMillis())
        )
        assertTrue(AndroidWidgetData.toggleChecklistItem(repository, note.id, "refresh-task"))
        assertEquals(3, refreshRequests)
    }

    @Test
    @Suppress("DEPRECATION")
    fun widgetManifestRegistersProvidersAndPrivateCollectionServiceWithOnlyMonetizationNetworkPermissions() {
        val manager = context.packageManager
        val providers = listOf(
            "com.vibesync.android.widgets.QuickStickyWidgetProvider",
            "com.vibesync.android.widgets.SingleNoteWidgetProvider",
            "com.vibesync.android.widgets.ChecklistWidgetProvider"
        )
        providers.forEach { className ->
            val receiver = manager.getReceiverInfo(
                ComponentName(context, className),
                PackageManager.GET_META_DATA
            )
            assertNotNull(receiver.metaData)
            assertEquals(context.packageName, receiver.processName ?: context.packageName)
            assertTrue(
                receiver.metaData?.getInt("android.appwidget.provider", 0) != 0
            )
            // The app itself must be allowed to send its explicit local refresh broadcast.
            assertEquals(null, receiver.permission)
        }

        val service = manager.getServiceInfo(
            ComponentName(context, "com.vibesync.android.widgets.ChecklistWidgetService"),
            PackageManager.GET_META_DATA
        )
        assertEquals("android.permission.BIND_REMOTEVIEWS", service.permission)
        assertEquals(context.packageName, service.processName ?: context.packageName)
        assertEquals(context.packageName, context.applicationInfo.processName)

        val permissions = manager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        ).requestedPermissions.orEmpty().toSet()
        val monetizationNetworkPermissions = setOf(
            "android.permission.INTERNET",
            "com.google.android.gms.permission.AD_ID",
            "com.android.vending.BILLING"
        )
        assertEquals(
            "Only INTERNET and AD_ID are needed for the AdMob-only 1.1.0 monetization model.",
            setOf("android.permission.INTERNET", "com.google.android.gms.permission.AD_ID"),
            permissions.intersect(monetizationNetworkPermissions)
        )
        assertFalse(
            "Play Billing is intentionally absent from the 1.1.0 manifest.",
            permissions.contains("com.android.vending.BILLING")
        )
        setOf(
            "android.permission.RECORD_AUDIO",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.SCHEDULE_EXACT_ALARM",
            "android.permission.RECEIVE_BOOT_COMPLETED",
            "android.permission.VIBRATE"
        ).forEach { permission ->
            assertTrue("Expected app permission $permission to remain present.", permissions.contains(permission))
        }
        assertFalse("Advertising and widgets do not require coarse location",
            permissions.contains("android.permission.ACCESS_COARSE_LOCATION"))
        assertFalse("Advertising and widgets do not require fine location",
            permissions.contains("android.permission.ACCESS_FINE_LOCATION"))
        assertFalse("Advertising and widgets do not require background location",
            permissions.contains("android.permission.ACCESS_BACKGROUND_LOCATION"))
    }

    private fun <T> withRepository(block: (NotesRepository) -> T): T {
        val databaseName = "widget-test-" + UUID.randomUUID() + ".db"
        val file = context.getDatabasePath(databaseName)
        val database = AndroidEncryptedDatabase.open(context, databaseName)
        try {
            return block(NotesRepository(database) { System.currentTimeMillis() })
        } finally {
            database.close()
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }
}
