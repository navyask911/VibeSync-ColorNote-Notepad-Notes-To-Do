package com.vibesync.shared.editor

import com.vibesync.shared.data.ChecklistItem

enum class DetectedEntityKind { URL, EMAIL, PHONE }

data class DetectedEntity(
    val kind: DetectedEntityKind,
    val start: Int,
    val endExclusive: Int,
    val value: String
)

/** Pure editor rules shared by the Android editor and deterministic tests. */
object EditorTextRules {
    private val email = Regex("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}")
    private val url = Regex("(?i)(?:(?:https?://)|(?:www\\.))?[A-Z0-9](?:[A-Z0-9.-]*[A-Z0-9])?\\.[A-Z]{2,}(?::[0-9]{2,5})?(?:/[^\\s<>()]*)?")
    private val phone = Regex("\\+?[0-9][0-9\\s().-]{5,}[0-9]")

    fun wordCount(value: String): Int =
        value.trim().takeIf { it.isNotEmpty() }?.split(Regex("\\s+"))?.size ?: 0

    /** Counts Unicode code points, so a supplementary-plane symbol counts as one character. */
    fun characterCount(value: String): Int {
        var index = 0
        var count = 0
        while (index < value.length) {
            val first = value[index]
            if (first.isHighSurrogate() && index + 1 < value.length && value[index + 1].isLowSurrogate()) {
                index += 2
            } else {
                index += 1
            }
            count += 1
        }
        return count
    }

    fun matchingRanges(value: String, query: String): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        val ranges = mutableListOf<IntRange>()
        var index = 0
        while (index <= value.length - query.length) {
            val found = value.indexOf(query, index, ignoreCase = true)
            if (found < 0) break
            ranges += found until (found + query.length)
            index = found + query.length
        }
        return ranges
    }

    fun detectEntities(value: String): List<DetectedEntity> {
        val candidates = mutableListOf<DetectedEntity>()
        email.findAll(value).forEach {
            candidates += DetectedEntity(DetectedEntityKind.EMAIL, it.range.first, it.range.last + 1, it.value)
        }
        url.findAll(value).forEach { match ->
            val cleaned = match.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']')
            if (cleaned.isNotEmpty()) {
                val end = match.range.first + cleaned.length
                candidates += DetectedEntity(DetectedEntityKind.URL, match.range.first, end, cleaned)
            }
        }
        phone.findAll(value).forEach {
            val digits = it.value.count(Char::isDigit)
            if (digits in 7..15) {
                candidates += DetectedEntity(DetectedEntityKind.PHONE, it.range.first, it.range.last + 1, it.value)
            }
        }
        val selected = mutableListOf<DetectedEntity>()
        candidates.sortedWith(compareBy<DetectedEntity> { it.start }.thenBy {
            when (it.kind) {
                DetectedEntityKind.EMAIL -> 0
                DetectedEntityKind.URL -> 1
                DetectedEntityKind.PHONE -> 2
            }
        }.thenByDescending { it.endExclusive - it.start }).forEach { candidate ->
            if (selected.none { candidate.start < it.endExclusive && candidate.endExclusive > it.start }) {
                selected += candidate
            }
        }
        return selected.sortedBy { it.start }
    }
}

object ChecklistEditorOperations {
    fun toggle(items: List<ChecklistItem>, itemId: String): List<ChecklistItem> =
        items.map { if (it.id == itemId) it.copy(isChecked = !it.isChecked) else it }

    fun reorder(items: List<ChecklistItem>, fromIndex: Int, toIndex: Int): List<ChecklistItem> {
        if (fromIndex !in items.indices || toIndex !in items.indices || fromIndex == toIndex) return items
        val mutable = items.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        return mutable.mapIndexed { index, item -> item.copy(sortOrder = index.toLong()) }
    }

    fun moveCheckedToBottom(items: List<ChecklistItem>): List<ChecklistItem> =
        (items.filterNot { it.isChecked } + items.filter { it.isChecked })
            .mapIndexed { index, item -> item.copy(sortOrder = index.toLong()) }

    fun uncheckAll(items: List<ChecklistItem>): List<ChecklistItem> =
        items.map { it.copy(isChecked = false) }

    fun isComplete(items: List<ChecklistItem>): Boolean =
        items.isNotEmpty() && items.all { it.isChecked }
}
