package com.vibesync.shared.data

/**
 * Desktop persistent notes intentionally remain unavailable. This entry point exists so
 * callers cannot substitute BundledSQLiteDriver or ordinary JDBC SQLite as a fallback.
 */
object DesktopPersistenceGate {
    fun open(): Nothing = throw UnsupportedOperationException(
        "Desktop persistent notes are blocked pending explicit approval and validation of ADR 0002."
    )
}
