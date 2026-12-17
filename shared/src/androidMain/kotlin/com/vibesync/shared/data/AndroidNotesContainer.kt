package com.vibesync.shared.data

import android.content.Context

/**
 * Owns the single SQLCipher connection and repository for the Android application process.
 *
 * The activity, AppWidgetProvider receivers, action receiver, and RemoteViewsService all run
 * in the app's default process and resolve this same handle. The handle intentionally lives
 * for the process lifetime; composable disposal must not close a connection still used by widgets.
 */
object AndroidNotesContainer {
    const val DATABASE_NAME = "vibesync.db"

    data class Store internal constructor(
        val database: SqlDatabase,
        val repository: NotesRepository,
        val databasePath: String
    )

    private val lock = Any()

    @Volatile
    private var currentStore: Store? = null

    fun get(context: Context, onChange: (() -> Unit)? = null): Store {
        val appContext = context.applicationContext
        val store = currentStore ?: synchronized(lock) {
            currentStore ?: run {
                val database = AndroidEncryptedDatabase.open(appContext, DATABASE_NAME)
                val repository = NotesRepository(database) { System.currentTimeMillis() }
                Store(
                    database = database,
                    repository = repository,
                    databasePath = appContext.getDatabasePath(DATABASE_NAME).absolutePath
                ).also { currentStore = it }
            }
        }
        onChange?.let(store.repository::setOnChangeListener)
        return store
    }
}
