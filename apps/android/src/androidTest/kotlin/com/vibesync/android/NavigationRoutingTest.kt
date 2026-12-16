package com.vibesync.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vibesync.shared.navigation.ShellDestination
import com.vibesync.shared.navigation.ShellNavigationState
import com.vibesync.shared.navigation.ShellRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationRoutingTest {
    @Test
    fun everyTopLevelDestinationHasAReachableStableDeepLink() {
        ShellDestination.entries.forEach { destination ->
            val route = ShellRoute(destination)
            assertEquals(route, ShellRoute.parseDeepLink(route.deepLink))
            assertEquals(destination, ShellNavigationState().selectTab(destination).current.destination)
        }
    }

    @Test
    fun noteDeepLinkTargetsTheNoteAndBackReturnsToNotesFeed() {
        val route = ShellRoute(ShellDestination.NOTES_FEED, "note-123")
        val state = ShellNavigationState.fromDeepLink(route.deepLink)

        assertEquals(route, state.current)
        assertTrue(state.canGoBack)
        assertEquals(ShellDestination.NOTES_FEED, state.back().current.destination)
        assertFalse(state.back().canGoBack)
    }

    @Test
    fun backReturnsToPreviousVisitedTabAndThenExitsCleanly() {
        val state = ShellNavigationState()
            .selectTab(ShellDestination.CALENDAR)
            .selectTab(ShellDestination.ARCHIVE)

        assertEquals(ShellDestination.ARCHIVE, state.current.destination)
        assertEquals(ShellDestination.CALENDAR, state.back().current.destination)
        assertEquals(ShellDestination.NOTES_FEED, state.back().back().current.destination)
        assertFalse(state.back().back().canGoBack)
        assertEquals(state.back().back(), state.back().back().back())
    }

    @Test
    fun selectingCurrentTabDoesNotCreateAnOrphanBackStackEntry() {
        val state = ShellNavigationState().selectTab(ShellDestination.SETTINGS)

        assertEquals(state, state.selectTab(ShellDestination.SETTINGS))
        assertEquals(1, state.backStack.size)
    }

    @Test
    fun savedNavigationStateRestoresTheCurrentRouteAndHistory() {
        val state = ShellNavigationState()
            .selectTab(ShellDestination.CALENDAR)
            .openNote("note-456")

        assertEquals(state, ShellNavigationState.fromSavedEntries(state.toSavedEntries()))
    }

    @Test
    fun malformedOrUnknownDeepLinksAreRejected() {
        assertEquals(null, ShellRoute.parseDeepLink("https://example.com/notes/1"))
        assertEquals(null, ShellRoute.parseDeepLink("vibesync://unknown"))
        assertEquals(null, ShellRoute.parseDeepLink("vibesync://calendar/extra"))
        assertEquals(ShellRoute(ShellDestination.NOTES_FEED), ShellRoute.parseDeepLink("vibesync://notes/"))
    }
}
