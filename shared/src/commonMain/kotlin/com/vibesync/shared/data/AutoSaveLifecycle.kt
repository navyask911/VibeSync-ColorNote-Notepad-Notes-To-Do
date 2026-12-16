package com.vibesync.shared.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Tracks active editor sessions so native lifecycle callbacks can flush pending drafts. */
object AutoSaveLifecycle {
    private val engines = MutableStateFlow<List<AutoSaveEngine>>(emptyList())

    internal fun register(engine: AutoSaveEngine) {
        engines.update { current -> if (engine in current) current else current + engine }
    }

    internal fun unregister(engine: AutoSaveEngine) {
        engines.update { current -> current.filterNot { it === engine } }
    }

    suspend fun flushAll(): Boolean {
        var saved = true
        engines.value.toList().forEach { engine ->
            if (!engine.onAppBackground()) saved = false
        }
        return saved
    }
}

/** SwiftUI scene-phase bridge; Android waits synchronously for flushAll() on an IO dispatcher. */
fun flushAutosavesFromNativeLifecycle() {
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
        AutoSaveLifecycle.flushAll()
    }
}
