package com.example.rollcall

// ============================================================
// One line in the table's feed
// ============================================================
// Rolls and messages share a screen, so they share a shape: who wrote it,
// when, and an id a reaction can point at.

sealed interface FeedItem {
    val id: String
    val authorName: String
    val createdAtMs: Long
}

data class RollItem(
    override val id: String,
    override val authorName: String,
    override val createdAtMs: Long,
    val label: String,
    val total: Int,
    val isCrit: Boolean,
    val isFumble: Boolean
) : FeedItem

data class MessageItem(
    override val id: String,
    override val authorName: String,
    override val createdAtMs: Long,
    val text: String
) : FeedItem
