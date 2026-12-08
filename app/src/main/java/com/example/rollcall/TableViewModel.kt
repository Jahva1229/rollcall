package com.example.rollcall

import androidx.lifecycle.ViewModel
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// ============================================================
// What the table looks like right now
// ============================================================

data class TableUiState(
    val joinCode: String = "",
    val memberCount: Int = 0,
    val feed: List<FeedItem> = emptyList(),
    // targetId -> everyone's reactions on it
    val reactions: Map<String, List<ReactionDoc>> = emptyMap(),
    val draft: String = "",
    val error: String? = null
)

// ============================================================
// The live view of one table
// ============================================================
// Four listeners: the table document, its rolls, its messages and its
// reactions. Rolls and messages arrive separately and are merged here, so
// the screen just draws a list. Every listener is removed in onCleared,
// because one that outlives its screen keeps billing and fires into nothing.

class TableViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(TableUiState())
    val uiState = _uiState.asStateFlow()

    private var tableId: String? = null
    private var characterName: String = ""

    private var tableListener: ListenerRegistration? = null
    private var rollsListener: ListenerRegistration? = null
    private var messagesListener: ListenerRegistration? = null
    private var reactionsListener: ListenerRegistration? = null

    // Kept apart so either listener can fire without losing the other's data.
    private var rolls: List<RollItem> = emptyList()
    private var messages: List<MessageItem> = emptyList()

    fun setTable(tableId: String, characterName: String) {
        this.characterName = characterName
        if (this.tableId == tableId) return      // already listening to this one
        this.tableId = tableId

        removeListeners()

        tableListener = TableRepository.observeTable(tableId) { joinCode, memberCount ->
            _uiState.update { it.copy(joinCode = joinCode, memberCount = memberCount) }
        }
        rollsListener = RollRepository.observeRolls(tableId) { latest ->
            rolls = latest
            publishFeed()
        }
        messagesListener = MessageRepository.observeMessages(tableId) { latest ->
            messages = latest
            publishFeed()
        }
        reactionsListener = ReactionRepository.observeReactions(tableId) { all ->
            _uiState.update { it.copy(reactions = all.groupBy { r -> r.targetId }) }
        }
    }

    private fun publishFeed() = _uiState.update {
        it.copy(feed = (rolls + messages).sortedByDescending { item -> item.createdAtMs })
    }

    // ---- writing ----

    fun setDraft(text: String) = _uiState.update { it.copy(draft = text) }

    fun sendMessage() {
        val table = tableId ?: return
        val uid = AuthRepository.uid ?: return
        val text = _uiState.value.draft.trim()
        if (text.isEmpty()) return

        // Clear the box straight away; Firestore queues the write offline.
        _uiState.update { it.copy(draft = "", error = null) }

        MessageRepository.postMessage(
            tableId = table,
            authorUid = uid,
            authorName = characterName,
            text = text,
            onError = { message -> _uiState.update { it.copy(error = message) } }
        )
    }

    // Tapping the reaction you already gave takes it back.
    fun toggleReaction(targetId: String, reaction: Reaction) {
        val table = tableId ?: return
        val uid = AuthRepository.uid ?: return

        val mine = _uiState.value.reactions[targetId]?.firstOrNull { it.uid == uid }
        val next = if (mine?.key == reaction.key) null else reaction

        ReactionRepository.setReaction(
            tableId = table,
            targetId = targetId,
            uid = uid,
            reaction = next,
            onError = { message -> _uiState.update { it.copy(error = message) } }
        )
    }

    // ---- lifecycle ----

    private fun removeListeners() {
        tableListener?.remove()
        rollsListener?.remove()
        messagesListener?.remove()
        reactionsListener?.remove()
    }

    override fun onCleared() {
        super.onCleared()
        removeListeners()
    }
}
