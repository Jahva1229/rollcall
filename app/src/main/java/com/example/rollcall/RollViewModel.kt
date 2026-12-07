package com.example.rollcall

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ============================================================
// Screen state
// ============================================================
// The typed notation is the single source of truth. The chips and steppers
// rewrite that text rather than holding separate numbers, so the two can
// never disagree.

data class RollUiState(
    val notationText: String = "1d20",
    val label: String = "",
    val lastResult: RollResult? = null,
    val error: String? = null,
    val settings: AppSettings = AppSettings()
) {
    val spec: DiceSpec? get() = Dice.parse(notationText)
    val canRoll: Boolean get() = spec != null
}

// ============================================================
// The ViewModel: survives rotation, owns every action
// ============================================================

class RollViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(RollUiState())
    val uiState = _uiState.asStateFlow()

    // The default die seeds the field on first open, but must not yank it
    // back later while someone is editing.
    private var appliedDefaultDie = false

    // ---- keep the screen in step with stored settings ----

    init {
        viewModelScope.launch {
            SettingsRepository.settings().collect { settings ->
                _uiState.update { state ->
                    val seeded =
                        if (appliedDefaultDie) state.notationText
                        else "1d${settings.defaultDie}"
                    appliedDefaultDie = true
                    state.copy(settings = settings, notationText = seeded)
                }
            }
        }
    }

    // ---- where this device posts ----
    // Reading the table back is the Table screen's job; this only needs to
    // know where a roll goes and whose name rides on it.

    private var tableId: String? = null
    private var characterName: String = ""

    fun setTable(tableId: String, characterName: String) {
        this.tableId = tableId
        this.characterName = characterName
    }

    // ---- building the roll ----

    fun setNotation(text: String) = _uiState.update { it.copy(notationText = text) }

    fun setLabel(label: String) = _uiState.update { it.copy(label = label) }

    fun selectDie(sides: Int) = editSpec { it.copy(sides = sides) }

    fun changeCount(delta: Int) = editSpec {
        val count = (it.count + delta).coerceIn(1, Dice.MAX_COUNT)
        it.copy(count = count, keepCount = it.keepCount.coerceAtMost(count))
    }

    fun changeModifier(delta: Int) = editSpec {
        it.copy(modifier = (it.modifier + delta).coerceIn(-Dice.MAX_MODIFIER, Dice.MAX_MODIFIER))
    }

    fun setKeepMode(mode: KeepMode) = editSpec {
        it.copy(
            keepMode = mode,
            keepCount = if (mode == KeepMode.ALL) 1 else it.keepCount.coerceAtMost(it.count)
        )
    }

    // Every control edits the parsed expression and writes the text back. If
    // the field currently holds nonsense, the controls start from a plain d20
    // rather than refusing to work.
    private fun editSpec(change: (DiceSpec) -> DiceSpec) = _uiState.update { state ->
        val base = state.spec ?: DiceSpec()
        state.copy(notationText = change(base).notation)
    }

    // ---- throwing it ----

    fun roll() {
        val state = _uiState.value
        val spec = state.spec ?: return

        val result = Dice.roll(spec, state.label, state.settings.critRule.threshold)

        // Show it straight away; the write runs behind it. Firestore queues
        // writes while offline, so this still works with no signal.
        _uiState.update { it.copy(lastResult = result, error = null) }

        val table = tableId
        val uid = AuthRepository.uid
        if (table != null && uid != null) {
            RollRepository.postRoll(
                tableId = table,
                rollerUid = uid,
                rollerName = characterName,
                result = result,
                onError = { message -> _uiState.update { it.copy(error = message) } }
            )
        }
    }
}
