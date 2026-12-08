package com.example.rollcall

import androidx.lifecycle.ViewModel
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// ============================================================
// The Tables list
// ============================================================

data class TablesUiState(
    val tables: List<TableSummary> = emptyList(),
    val characterName: String = "",
    val joinCode: String = "",
    val newTableName: String = "",
    // The row currently asking "are you sure?", if any.
    val confirmingId: String? = null,
    val busy: Boolean = false,
    val error: String? = null
)

class TablesViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(TablesUiState())
    val uiState = _uiState.asStateFlow()

    private var listener: ListenerRegistration? = null

    init {
        val uid = AuthRepository.uid
        if (uid != null) {
            listener = TableRepository.observeMyTables(uid) { tables ->
                _uiState.update { it.copy(tables = tables) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        listener?.remove()
    }

    // ---- the form ----

    fun setCharacterName(v: String) = _uiState.update { it.copy(characterName = v, error = null) }
    fun setJoinCode(v: String) = _uiState.update { it.copy(joinCode = v.uppercase(), error = null) }
    fun setNewTableName(v: String) = _uiState.update { it.copy(newTableName = v, error = null) }

    fun join(onEntered: (String, String, String) -> Unit) {
        val uid = AuthRepository.uid ?: return
        val state = _uiState.value
        val character = state.characterName.trim()

        _uiState.update { it.copy(busy = true) }
        TableRepository.joinByCode(
            code = state.joinCode,
            uid = uid,
            characterName = character,
            onReady = { id, name ->
                _uiState.update { it.copy(busy = false) }
                onEntered(id, name, character)
            },
            onError = { message -> _uiState.update { it.copy(busy = false, error = message) } }
        )
    }

    fun create(onEntered: (String, String, String) -> Unit) {
        val uid = AuthRepository.uid ?: return
        val state = _uiState.value
        val character = state.characterName.trim()
        val name = state.newTableName.trim()

        _uiState.update { it.copy(busy = true) }
        TableRepository.createTable(
            name = name,
            uid = uid,
            characterName = character,
            onReady = { id, _ ->
                _uiState.update { it.copy(busy = false, newTableName = "") }
                onEntered(id, name, character)
            },
            onError = { message -> _uiState.update { it.copy(busy = false, error = message) } }
        )
    }

    // ---- leaving and deleting ----
    // Both are destructive, so a row has to be confirmed before it acts. The
    // list redraws itself from the listener once the write lands.

    fun askConfirm(tableId: String) = _uiState.update { it.copy(confirmingId = tableId) }
    fun cancelConfirm() = _uiState.update { it.copy(confirmingId = null) }

    fun leave(tableId: String) {
        val uid = AuthRepository.uid ?: return
        _uiState.update { it.copy(busy = true, confirmingId = null) }
        TableRepository.leaveTable(
            tableId = tableId,
            uid = uid,
            onDone = { _uiState.update { it.copy(busy = false) } },
            onError = { message -> _uiState.update { it.copy(busy = false, error = message) } }
        )
    }

    fun delete(tableId: String) {
        _uiState.update { it.copy(busy = true, confirmingId = null) }
        TableRepository.deleteTable(
            tableId = tableId,
            onDone = { _uiState.update { it.copy(busy = false) } },
            onError = { message -> _uiState.update { it.copy(busy = false, error = message) } }
        )
    }
}
