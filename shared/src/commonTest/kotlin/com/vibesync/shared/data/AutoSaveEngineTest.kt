package com.vibesync.shared.data

import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AutoSaveEngineTest {
    @Test
    fun debounceSavesOnlyAfterThreeHundredMillisecondsOfIdle() = runTest {
        val database = TestSqlDatabase()
        try {
            NotesSchema.migrate(database)
            val repository = NotesRepository(database) { 100L }
            val engine = AutoSaveEngine(repository, backgroundScope, 300L)
            engine.schedule(snapshot("First"))
            runCurrent()
            advanceTimeBy(200L)
            engine.schedule(snapshot("Second"))
            runCurrent()
            advanceTimeBy(299L)
            runCurrent()
            assertNull(repository.getNote("autosave-note"))
            advanceTimeBy(1L)
            runCurrent()
            assertEquals("Second", repository.getNote("autosave-note")?.title)
            assertEquals(SaveState.Saved, engine.state.value)
            engine.close()
        } finally {
            database.close()
        }
    }

    @Test
    fun screenExitAndAppBackgroundFlushImmediately() = runTest {
        val database = TestSqlDatabase()
        try {
            NotesSchema.migrate(database)
            val repository = NotesRepository(database) { 100L }
            val engine = AutoSaveEngine(repository, backgroundScope, 300L)
            engine.schedule(snapshot("Exit flush"))
            runCurrent()
            assertTrue(engine.onScreenExit())
            assertEquals("Exit flush", repository.getNote("autosave-note")?.title)
            engine.schedule(snapshot("Background flush"))
            runCurrent()
            assertTrue(engine.onAppBackground())
            assertEquals("Background flush", repository.getNote("autosave-note")?.title)
            engine.close()
        } finally {
            database.close()
        }
    }

    @Test
    fun registeredSessionsAreFlushedByNativeLifecycleBridge() = runTest {
        val database = TestSqlDatabase()
        try {
            NotesSchema.migrate(database)
            val repository = NotesRepository(database) { 100L }
            val engine = AutoSaveEngine(repository, backgroundScope, 300L)
            engine.schedule(snapshot("Lifecycle flush"))
            runCurrent()
            AutoSaveLifecycle.flushAll()
            assertEquals("Lifecycle flush", repository.getNote("autosave-note")?.title)
            engine.close()
        } finally {
            database.close()
        }
    }

    @Test
    fun undoRedoStackIsBoundedAndNewEditsDiscardRedoBranch() {
        val stack = UndoRedoStack("one", capacity = 3)
        stack.push("two")
        stack.push("three")
        assertEquals("two", stack.undo())
        assertEquals("three", stack.redo())
        assertEquals("two", stack.undo())
        stack.push("replacement")
        assertFalse(stack.canRedo)
        assertEquals("replacement", stack.current)

        stack.push("four")
        stack.push("five")
        assertEquals("five", stack.current)
        assertEquals("four", stack.undo())
        assertEquals("replacement", stack.undo())
        assertNull(stack.undo())
        assertFalse(stack.canUndo)
    }

    @Test
    fun undoRedoEditorDraftsAreDebouncedAndPersistTheRestoredSnapshot() = runTest {
        val database = TestSqlDatabase()
        try {
            NotesSchema.migrate(database)
            val repository = NotesRepository(database) { 100L }
            val engine = AutoSaveEngine(repository, backgroundScope, 300L)
            val initial = snapshot("Before")
            val history = UndoRedoStack(initial.copy(bodyFormat = "b"))
            history.push(snapshot("After", "bi"))
            engine.schedule(history.current)
            advanceTimeBy(300L)
            runCurrent()
            assertEquals("After", repository.getNote("autosave-note")?.title)
            assertEquals("bi", repository.getNote("autosave-note")?.bodyFormat)
            val restored = history.undo()
            assertEquals("Before", restored?.title)
            engine.schedule(restored!!)
            assertTrue(engine.flushNow())
            assertEquals("Before", repository.getNote("autosave-note")?.title)
            assertEquals("b", repository.getNote("autosave-note")?.bodyFormat)
            assertEquals("After", history.redo()?.title)
            engine.close()
        } finally {
            database.close()
        }
    }

    private fun snapshot(title: String, bodyFormat: String = "") = EditorSnapshot(
        noteId = "autosave-note",
        type = NoteType.TEXT,
        title = title,
        body = "Draft body",
        colorId = "yellow",
        isPinned = false,
        isLocked = false,
        bodyFormat = bodyFormat
    )
}
