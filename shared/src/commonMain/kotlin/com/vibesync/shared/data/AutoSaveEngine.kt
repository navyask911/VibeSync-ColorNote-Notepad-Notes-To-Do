package com.vibesync.shared.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SaveState {
    data object Saved : SaveState
    data object Pending : SaveState
    data class Failed(val message: String) : SaveState
}

/**
 * One instance belongs to one active editor session. Writes are transactional in the
 * repository; serialized flushes ensure screen-exit/background saves cannot race debounce.
 */
class AutoSaveEngine(
    private val repository: NotesRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val debounceMillis: Long = 300L
) {
    private val mutex = Mutex()
    private var pending: EditorSnapshot? = null
    private var debounceJob: Job? = null
    private val mutableState = MutableStateFlow<SaveState>(SaveState.Saved)
    val state: StateFlow<SaveState> = mutableState.asStateFlow()

    init {
        require(debounceMillis >= 0L)
        AutoSaveLifecycle.register(this)
    }

    suspend fun schedule(snapshot: EditorSnapshot) {
        mutex.withLock {
            pending = snapshot
            mutableState.value = SaveState.Pending
            debounceJob?.cancel()
            debounceJob = scope.launch {
                delay(debounceMillis)
                flushPending(cancelDebounce = false)
            }
        }
    }

    suspend fun flushNow(): Boolean = flushPending(cancelDebounce = true)

    suspend fun onScreenExit(): Boolean = flushNow()

    suspend fun onAppBackground(): Boolean = flushNow()

    private suspend fun flushPending(cancelDebounce: Boolean): Boolean = mutex.withLock {
        if (cancelDebounce) debounceJob?.cancel()
        val snapshot = pending ?: return@withLock true
        pending = null
        try {
            repository.saveEditorSnapshot(snapshot)
            mutableState.value = SaveState.Saved
            true
        } catch (failure: Throwable) {
            pending = snapshot
            mutableState.value = SaveState.Failed(failure.message ?: "Unable to save locally")
            false
        }
    }

    suspend fun close() {
        check(flushNow()) { "Cannot close an editor session while its pending draft is unsaved" }
        AutoSaveLifecycle.unregister(this)
        scope.cancel()
    }
}
