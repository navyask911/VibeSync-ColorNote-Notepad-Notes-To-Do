package com.vibesync.shared.navigation

/** Stable route names shared by Android entry points and future deep-link producers. */
enum class ShellDestination(
    val routeSegment: String,
    val titleKey: String,
    val glyph: String
) {
    NOTES_FEED("notes", "navigation.notes", "N"),
    CALENDAR("calendar", "navigation.calendar", "C"),
    ARCHIVE("archive", "navigation.archive", "A"),
    TRASH_BIN("trash", "navigation.trash", "T"),
    BACKUP_VAULT("backup-vault", "navigation.backupVault", "V"),
    SETTINGS("settings", "navigation.settings", "S"),
    ABOUT_US("about", "about_us_title", "I");

    companion object {
        fun fromRouteSegment(value: String): ShellDestination? =
            entries.firstOrNull { it.routeSegment == value }
    }
}

/** A top-level route or a note-specific route nested under Notes Feed. */
data class ShellRoute(
    val destination: ShellDestination,
    val noteId: String? = null
) {
    init {
        require(noteId == null || destination == ShellDestination.NOTES_FEED) {
            "Only Notes Feed routes can identify a note"
        }
        require(noteId == null || (noteId.isNotBlank() && '/' !in noteId)) {
            "A note route must contain one non-empty path segment"
        }
    }

    val path: String
        get() = if (noteId == null) destination.routeSegment
        else destination.routeSegment + "/" + noteId

    val deepLink: String
        get() = "vibesync://" + path

    companion object {
        /** Supports vibesync://{destination} and vibesync://notes/{noteId}. */
        fun parseDeepLink(uri: String?): ShellRoute? {
            val value = uri?.trim()?.takeIf {
                it.startsWith("vibesync://", ignoreCase = true) ||
                    it.startsWith("vibesync:/", ignoreCase = true)
            } ?: return null

            val path = value.substringAfter(':')
                .removePrefix("//")
                .substringBefore('?')
                .substringBefore('#')
                .trim('/')
            return fromPath(path)
        }

        fun fromPath(path: String): ShellRoute? {
            val segments = path.trim('/').split('/').filter { it.isNotEmpty() }
            if (segments.isEmpty()) return null
            val destination = ShellDestination.fromRouteSegment(segments[0]) ?: return null
            return when {
                destination == ShellDestination.NOTES_FEED && segments.size == 1 ->
                    ShellRoute(destination)
                destination == ShellDestination.NOTES_FEED && segments.size == 2 ->
                    runCatching { ShellRoute(destination, segments[1]) }.getOrNull()
                segments.size == 1 ->
                    ShellRoute(destination)
                else -> null
            }
        }
    }
}

/**
 * A deterministic route history. Re-selecting the current tab is a no-op, and navigating
 * to a route already in history moves it to the top rather than leaving duplicate entries.
 */
data class ShellNavigationState(
    val current: ShellRoute = ShellRoute(ShellDestination.NOTES_FEED),
    val backStack: List<ShellRoute> = emptyList()
) {
    val canGoBack: Boolean
        get() = backStack.isNotEmpty()

    fun selectTab(destination: ShellDestination): ShellNavigationState =
        navigate(ShellRoute(destination))

    fun openNote(noteId: String): ShellNavigationState =
        navigate(ShellRoute(ShellDestination.NOTES_FEED, noteId))

    fun navigate(route: ShellRoute): ShellNavigationState {
        if (route == current) return this
        val nextHistory = (backStack + current).filterNot { it == route }
        return copy(current = route, backStack = nextHistory)
    }

    /** When no route remains, callers leave system Back unhandled so Android exits normally. */
    fun back(): ShellNavigationState =
        if (!canGoBack) this
        else copy(current = backStack.last(), backStack = backStack.dropLast(1))

    fun toSavedEntries(): List<String> =
        listOf(current.path) + backStack.map { it.path }

    companion object {
        fun fromDeepLink(uri: String?): ShellNavigationState {
            val route = ShellRoute.parseDeepLink(uri) ?: ShellRoute(ShellDestination.NOTES_FEED)
            val parent = if (route.noteId != null) {
                listOf(ShellRoute(ShellDestination.NOTES_FEED))
            } else emptyList()
            return ShellNavigationState(current = route, backStack = parent)
        }

        fun fromSavedEntries(entries: List<String>): ShellNavigationState {
            val current = entries.firstOrNull()?.let(ShellRoute::fromPath)
                ?: ShellRoute(ShellDestination.NOTES_FEED)
            return ShellNavigationState(
                current = current,
                backStack = entries.drop(1).mapNotNull(ShellRoute::fromPath)
            )
        }
    }
}
