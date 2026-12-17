package com.vibesync.shared.editor

/** A complete [[Title]] occurrence in note text. Offsets are Kotlin String indices. */
data class WikiLinkReference(val title: String, val start: Int, val endExclusive: Int)

/** An unfinished [[ query at the current editor cursor. */
data class WikiLinkQuery(val start: Int, val cursor: Int, val query: String)

data class WikiLinkInsertion(val text: String, val cursor: Int)
data class NoteLinkTarget(val id: String, val title: String)

data class ResolvedWikiLink(
    val reference: WikiLinkReference,
    /** Null means missing, renamed, deleted, locked, trashed, or ambiguous. */
    val targetId: String?
)

/**
 * Pure, shared parsing and insertion rules for local wiki links.
 * This parser never performs I/O; all resolution is delegated to NotesRepository.
 */
object WikiLinkParser {
    private val completeLink = Regex("""\[\[([^\]\r\n]+)\]\]""")

    fun parse(text: String): List<WikiLinkReference> =
        completeLink.findAll(text).mapNotNull { match ->
            val title = match.groupValues[1].trim()
            if (title.isEmpty()) null else WikiLinkReference(
                title = title,
                start = match.range.first,
                endExclusive = match.range.last + 1
            )
        }.toList()

    /** Returns an autocomplete query only while the caret is inside an unfinished [[... fragment. */
    fun activeQuery(text: String, cursor: Int): WikiLinkQuery? {
        val caret = cursor.coerceIn(0, text.length)
        if (caret < 2) return null
        val opening = text.lastIndexOf("[[", caret - 2)
        if (opening < 0) return null
        val closing = text.indexOf("]]", opening + 2)
        if (closing in (opening + 2) until caret) return null
        val query = text.substring(opening + 2, caret)
        if (query.any { it == ']' || it == '\n' || it == '\r' }) return null
        return WikiLinkQuery(start = opening, cursor = caret, query = query)
    }

    /** Replaces the active fragment with the exact, selected note title and leaves a caret after it. */
    fun insert(text: String, query: WikiLinkQuery, exactTitle: String): WikiLinkInsertion {
        require(exactTitle.isNotBlank()) { "A linked note must have a title" }
        require("]]" !in exactTitle && '\n' !in exactTitle && '\r' !in exactTitle) {
            "A note title cannot contain a wiki-link closing delimiter or newline"
        }
        val start = query.start.coerceIn(0, text.length)
        val cursor = query.cursor.coerceIn(start, text.length)
        val prefix = text.substring(0, start)
        val hasExistingClose = text.startsWith("]]", cursor)
        val suffix = text.substring(cursor + if (hasExistingClose) 2 else 0)
        val inserted = "[[$exactTitle]]"
        val result = prefix + inserted + suffix
        return WikiLinkInsertion(result, prefix.length + inserted.length)
    }
}
