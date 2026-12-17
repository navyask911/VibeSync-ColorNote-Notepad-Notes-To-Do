package com.vibesync.shared.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WikiLinkParserTest {
    @Test
    fun parsesCompleteReferencesAndLeavesOrdinaryTextAlone() {
        val text = "Read [[Project Alpha]] and [[Meeting Notes]] later."
        val links = WikiLinkParser.parse(text)
        assertEquals(listOf("Project Alpha", "Meeting Notes"), links.map { it.title })
        assertEquals("[[Project Alpha]]", text.substring(links[0].start, links[0].endExclusive))
        assertEquals(emptyList(), WikiLinkParser.parse("A single [ bracket is not a link."))
    }

    @Test
    fun detectsOnlyAnUnfinishedLinkAtTheCurrentCursor() {
        assertEquals(
            WikiLinkQuery(start = 5, cursor = 9, query = "Al"),
            WikiLinkParser.activeQuery("Read [[Al", 9)
        )
        assertNull(WikiLinkParser.activeQuery("Read [[Alpha]]", 14))
        assertNull(WikiLinkParser.activeQuery("Read [[Al\nNext", 10))
        assertNull(WikiLinkParser.activeQuery("No link", 7))
    }

    @Test
    fun insertionReplacesPartialQueryAndReusesExistingClosingDelimiter() {
        val text = "Before [[Al]] after"
        val query = WikiLinkParser.activeQuery(text, 11)!!
        val inserted = WikiLinkParser.insert(text, query, "Alpha Project")
        assertEquals("Before [[Alpha Project]] after", inserted.text)
        assertEquals("Before [[Alpha Project]]".length, inserted.cursor)
        assertNull(WikiLinkParser.activeQuery(inserted.text, inserted.cursor))
    }
}
