package com.vibesync.shared.data

enum class NoteSortOrder {
    COLOR,
    MODIFIED_DATE,
    CREATED_DATE,
    ALPHABETICAL,
    NEXT_REMINDER
}

enum class FeedViewMode(val label: String) {
    COMPACT_LIST("Compact List"),
    DETAILED_LIST("Detailed List"),
    STICKY_GRID("Sticky Grid");

    fun next(): FeedViewMode = entries[(ordinal + 1) % entries.size]
}

data class FeedQuery(
    val status: NoteStatus = NoteStatus.ACTIVE,
    val searchText: String = "",
    val colorId: String? = null,
    val tagId: String? = null,
    val sortOrder: NoteSortOrder = NoteSortOrder.MODIFIED_DATE
)

data class FeedNote(
    val note: Note,
    val snippet: String?,
    val tagNames: List<String>,
    val checklistChecked: Int,
    val checklistTotal: Int,
    val nextReminderAt: Long?,
    val trashDaysRemaining: Int?
)

data class FeedSnapshot(
    val pinned: List<FeedNote> = emptyList(),
    val standard: List<FeedNote> = emptyList()
) {
    val all: List<FeedNote> get() = pinned + standard
}

data class FeedColorCount(val colorId: String, val count: Int)
data class FeedTagCount(val tag: NoteTag, val count: Int)
