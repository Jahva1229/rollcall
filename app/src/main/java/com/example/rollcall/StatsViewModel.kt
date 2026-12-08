package com.example.rollcall

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ============================================================
// Who the numbers are about
// ============================================================

enum class StatsScope(val label: String) { ME("Me"), TABLE("Everyone") }

// ============================================================
// The fairness verdict
// ============================================================
// Worked out with a chi-square goodness-of-fit test against a flat
// distribution, but the screen only ever shows which of these four it landed
// on. TOO_FEW is the honest answer most of the time: the test means nothing
// until every face is expected about five times, which is 100 throws on a
// d20.

enum class Fairness { TOO_FEW, NO_TEST, FAIR, SKEWED }

// Critical values at p = 0.05, keyed by degrees of freedom (faces - 1). Only
// the standard dice are listed, so a typed d7 reports NO_TEST rather than a
// verdict read off the wrong threshold.
private val CHI_CRITICAL_05 = mapOf(
    3 to 7.815,
    5 to 11.070,
    7 to 14.067,
    9 to 16.919,
    11 to 19.675,
    19 to 30.144,
    99 to 123.225
)

// Faces must be expected this often before the test is worth reporting.
private const val MIN_EXPECTED_PER_FACE = 5

data class DieBreakdown(
    val sides: Int,
    val rolls: Int,
    val throws: Int,
    val counts: List<Int>,          // index 0 is face 1
    val mostRolled: Int,
    val mostRolledCount: Int,
    val leastRolled: Int,
    val leastRolledCount: Int,
    val observedMean: Double,
    val expectedMean: Double,
    val fairness: Fairness,
    val throwsNeeded: Int,          // 0 once there are enough to judge
    val crits: Int,
    val fumbles: Int
)

// One row of the leaderboard. Luck is the mean face as a share of the die's
// maximum, so 50% is dead average whatever die is selected.
data class PlayerLine(
    val name: String,
    val throws: Int,
    val luck: Double
)

data class StatsUiState(
    val loaded: Boolean = false,
    // Lifetime mode covers every table at once, so it can only ever show
    // this account's own rolls: there is no scope to choose and no
    // leaderboard to compare against.
    val lifetime: Boolean = false,
    val scope: StatsScope = StatsScope.ME,
    val availableSides: List<Int> = emptyList(),
    val selectedSides: Int? = null,
    val die: DieBreakdown? = null,
    val leaderboard: List<PlayerLine> = emptyList(),
    val confirmingErase: Boolean = false,
    val error: String? = null
)

// ============================================================
// Stats, recounted on the device from the roll log
// ============================================================
// There is no aggregate counter anywhere: every number is recounted from the
// rolls themselves. That costs a little arithmetic and buys the guarantee
// that the stats and the history can never disagree, and that no total can
// be inflated by writing a bigger number to it.

class StatsViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(StatsUiState())
    val uiState = _uiState.asStateFlow()

    private var source: String? = null
    private var started = false
    private var listener: ListenerRegistration? = null

    // Every roll the listener has handed over, unfiltered. Scope, die and the
    // erase marker are all applied here rather than in the query, so changing
    // any of them is instant and costs no reads.
    private var all: List<RollStat> = emptyList()

    // Rolls from before this moment are left out of every count. Erasing sets
    // it to now, which zeroes the numbers while leaving the log alone.
    private var resetAt: Long = 0L

    init {
        viewModelScope.launch {
            SettingsRepository.settings().collect { settings ->
                if (settings.statsResetAt != resetAt) {
                    resetAt = settings.statsResetAt
                    recompute()
                }
            }
        }
    }

    // tableId null means lifetime: this account's rolls across every table.
    fun setSource(tableId: String?) {
        if (started && source == tableId) return
        started = true
        source = tableId

        listener?.remove()
        _uiState.value = _uiState.value.copy(
            loaded = false,
            error = null,
            lifetime = tableId == null,
            scope = StatsScope.ME
        )

        listener = if (tableId == null) {
            val uid = AuthRepository.uid ?: return
            RollRepository.observeMyRollStats(
                uid = uid,
                onChange = { stats -> all = stats; recompute() },
                onError = { message -> _uiState.update { it.copy(error = message) } }
            )
        } else {
            RollRepository.observeRollStats(
                tableId = tableId,
                onChange = { stats -> all = stats; recompute() },
                onError = { message -> _uiState.update { it.copy(error = message) } }
            )
        }
    }

    // ---- what the screen can change ----

    fun setScope(scope: StatsScope) {
        _uiState.value = _uiState.value.copy(scope = scope)
        recompute()
    }

    fun selectSides(sides: Int) {
        _uiState.value = _uiState.value.copy(selectedSides = sides)
        recompute()
    }

    fun askErase() = _uiState.update { it.copy(confirmingErase = true) }

    fun cancelErase() = _uiState.update { it.copy(confirmingErase = false) }

    // Nothing is deleted. The marker moves to now, and every count starts
    // again from here.
    fun erase() {
        _uiState.update { it.copy(confirmingErase = false) }
        viewModelScope.launch {
            SettingsRepository.setStatsResetAt(System.currentTimeMillis())
        }
    }

    // ---- the arithmetic ----

    private fun recompute() {
        val state = _uiState.value
        val uid = AuthRepository.uid

        // A roll with no timestamp yet was made on this device seconds ago
        // and has not come back from the server stamped, so it counts.
        val live = all.filter { it.createdAtMs == 0L || it.createdAtMs > resetAt }

        val scoped =
            if (state.lifetime || state.scope == StatsScope.ME) {
                live.filter { it.rollerUid == uid }
            } else {
                live
            }

        // Only offer a chip for a die that has actually been thrown.
        val sides = scoped.map { it.sides }.distinct().sorted()

        // Keep the chosen die while it still has rolls, otherwise fall back
        // to whichever has been thrown most.
        val selected = state.selectedSides?.takeIf { it in sides }
            ?: sides.maxByOrNull { n -> scoped.count { it.sides == n } }

        _uiState.value = state.copy(
            loaded = true,
            error = null,
            availableSides = sides,
            selectedSides = selected,
            die = selected?.let { breakdown(it, scoped.filter { r -> r.sides == it }) },
            leaderboard =
                if (state.lifetime || selected == null) emptyList()
                else leaderboard(selected, live)
        )
    }

    private fun breakdown(sides: Int, rolls: List<RollStat>): DieBreakdown {
        // Every face thrown counts, including the ones advantage threw away:
        // fairness is a property of the die, not of what the roll kept.
        val counts = MutableList(sides) { 0 }
        var sum = 0.0
        var throws = 0

        for (roll in rolls) {
            for (face in roll.faces) {
                if (face < 1 || face > sides) continue
                counts[face - 1] = counts[face - 1] + 1
                sum += face
                throws++
            }
        }

        // chi-square: the summed squared gap between what each face did and
        // what a flat die would have done, scaled by the expectation.
        val expectedPerFace = throws / sides.toDouble()
        var chiSquare = 0.0
        if (expectedPerFace > 0.0) {
            for (count in counts) {
                val gap = count - expectedPerFace
                chiSquare += gap * gap / expectedPerFace
            }
        }

        val critical = CHI_CRITICAL_05[sides - 1]
        val fairness = when {
            expectedPerFace < MIN_EXPECTED_PER_FACE -> Fairness.TOO_FEW
            critical == null -> Fairness.NO_TEST
            chiSquare > critical -> Fairness.SKEWED
            else -> Fairness.FAIR
        }

        // Ties go to the lower face, so the answer does not jump around
        // between recounts of the same data.
        val most = counts.indices.maxByOrNull { counts[it] } ?: 0
        val least = counts.indices.minByOrNull { counts[it] } ?: 0

        return DieBreakdown(
            sides = sides,
            rolls = rolls.size,
            throws = throws,
            counts = counts,
            mostRolled = most + 1,
            mostRolledCount = counts[most],
            leastRolled = least + 1,
            leastRolledCount = counts[least],
            observedMean = if (throws > 0) sum / throws else 0.0,
            expectedMean = (sides + 1) / 2.0,
            fairness = fairness,
            throwsNeeded = (sides * MIN_EXPECTED_PER_FACE - throws).coerceAtLeast(0),
            crits = rolls.count { it.isCrit },
            fumbles = rolls.count { it.isFumble }
        )
    }

    // Always across the whole table, whatever the scope: a leaderboard of one
    // is not a leaderboard.
    private fun leaderboard(sides: Int, rolls: List<RollStat>): List<PlayerLine> =
        rolls.filter { it.sides == sides }
            .groupBy { it.rollerName }
            .map { (name, theirs) ->
                val faces = theirs.flatMap { it.faces }.filter { it in 1..sides }
                PlayerLine(
                    name = name,
                    throws = faces.size,
                    luck = if (faces.isEmpty()) 0.0
                    else faces.sum() / (faces.size.toDouble() * sides)
                )
            }
            .sortedByDescending { it.luck }

    // ---- lifecycle ----

    override fun onCleared() {
        super.onCleared()
        listener?.remove()
    }
}
