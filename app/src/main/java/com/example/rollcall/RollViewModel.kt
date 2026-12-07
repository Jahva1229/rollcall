package com.example.rollcall

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ============================================================
// Screen state
// ============================================================
// One immutable object holding everything the Roll screen draws. Notation is
// derived here rather than stored, so it can never fall out of step with the
// dice it describes.

data class RollUiState(
    val dieSides: Int = 20,
    val count: Int = 1,
    val modifier: Int = 0,
    val mode: RollMode = RollMode.NORMAL,
    val label: String = "",
    val lastResult: RollResult? = null,
    val feed: List<FeedRoll> = emptyList(),
    val error: String? = null,
    val settings: AppSettings = AppSettings()
) {
    val notation: String get() = Dice.notation(dieSides, count, modifier, mode)
}

// ============================================================
// The ViewModel: survives rotation, owns every action
// ============================================================

class RollViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(RollUiState())
    val uiState = _uiState.asStateFlow()

    // The default die should seed the picker on first open, but must not yank
    // it back later while the user is choosing dice.
    private var appliedDefaultDie = false

    // ---- keep the screen in step with stored settings ----

    init {
        viewModelScope.launch {
            SettingsRepository.settings().collect { settings ->
                _uiState.update { state ->
                    val seeded = if (!appliedDefaultDie) settings.defaultDie else state.dieSides
                    appliedDefaultDie = true
                    state.copy(settings = settings, dieSides = seeded)
                }
            }
        }
    }

    // ---- where this device posts, and the live feed from there ----

    private var tableId: String? = null
    private var characterName: String = ""
    private var feedListener: ListenerRegistration? = null

    fun setTable(tableId: String, characterName: String) {
        if (this.tableId == tableId) return      // already listening to this one

        this.tableId = tableId
        this.characterName = characterName

        feedListener?.remove()
        feedListener = RollRepository.observeRolls(tableId) { rolls ->
            _uiState.update { it.copy(feed = rolls) }
        }
    }

    // Firestore keeps a listener alive until told not to, and a ViewModel
    // outliving its screen is exactly when that leaks.
    override fun onCleared() {
        super.onCleared()
        feedListener?.remove()
    }

    // ---- building the roll ----

    fun selectDie(sides: Int) = _uiState.update { it.copy(dieSides = sides) }

    fun changeCount(delta: Int) = _uiState.update {
        it.copy(count = (it.count + delta).coerceIn(1, 20))
    }

    fun changeModifier(delta: Int) = _uiState.update {
        it.copy(modifier = (it.modifier + delta).coerceIn(-20, 20))
    }

    fun setMode(mode: RollMode) = _uiState.update { it.copy(mode = mode) }

    fun setLabel(label: String) = _uiState.update { it.copy(label = label) }

    // ---- throwing it ----

    fun roll() {
        val s = _uiState.value
        val result = Dice.roll(
            sides = s.dieSides,
            count = s.count,
            modifier = s.modifier,
            mode = s.mode,
            label = s.label,
            critOn = s.settings.critRule.threshold   // the user's own crit rule
        )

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

    // ---- changing settings ----

    fun setShakeSensitivity(v: ShakeSensitivity) = viewModelScope.launch {
        SettingsRepository.setShakeSensitivity(v)
    }

    fun setHaptics(v: Boolean) = viewModelScope.launch { SettingsRepository.setHaptics(v) }

    fun setDefaultDie(v: Int) = viewModelScope.launch { SettingsRepository.setDefaultDie(v) }

    fun setCritRule(v: CritRule) = viewModelScope.launch { SettingsRepository.setCritRule(v) }

    fun setTheme(v: ThemeChoice) = viewModelScope.launch { SettingsRepository.setTheme(v) }
}