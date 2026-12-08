package com.example.rollcall

import androidx.lifecycle.ViewModel
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================
// Who the numbers are about
// ============================================================

enum class StatsScope(val label: String) { ME("Me"), TABLE("Everyone") }

// ============================================================
// The fairness verdict
// ============================================================
// A chi-square goodness-of-fit test against a flat distribution. TOO_FEW is
// the honest answer most of the time: the test means nothing until every
// face is expected about five times, which is 100 throws on a d20.

enum class Fairness { TOO_FEW, NO_TEST, FAIR, SUSPECT }

// Critical values at p = 0.05, keyed by degrees of freedom (faces - 1).
// Only the standard dice are listed, so a typed d7 gets NO_TEST rather than
// a verdict read off the wrong threshold.
private val CHI_CRITICAL_05 = mapOf(
    3 to 7.815,
    5 to 11.070,
    7 to 14.067,
    9 to 16.919,
    11 to 19.675,
    19 to 30.144,
    99 to 123.225
)

// Everything the screen draws about one die size.
data class DieBreakdown(
    val sides: Int,
    val rolls: Int,
    val throws: Int,
    val counts: List<Int>,          // index 0 is face 1
    val observedMean: Double,
    val expectedMean: Double,
    val chiSquare: Double,
    val critical: Double?,
    val fairness: Fairness,
    val crits: Int,
    val fumbles: Int
)

// One row of the leaderboard. Luck is the mean face as a share of the die's
// maximum, so 50% is dead average whatever die is selected.
data class PlayerLine(
    val name: String,
    val throws: Int,
    val luck: Double,
    val crits: Int
)

data class StatsUiState(
    val loaded: Boolean = false,
    val scope: StatsScope = StatsScope.ME,
    val availableSides: List<Int> = emptyList(),
    val selectedSides: Int? = null,
    val die: DieBreakdown? = null,
    val leaderboard: List<PlayerLine> = emptyList()
)

// ============================================================
// Stats, computed on the device from the roll log
// ============================================================
// There is no aggregate counter anywhere: every number here is recounted
// from the rolls themselves. That costs a little arithmetic and buys the
// guarantee that the stats and the history can never disagree, and that
// nobody can inflate a total by writing a bigger number to it.

class StatsViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(StatsUiState())
    val uiState = _uiState.asStateFlow()

    private var tableId: String? = null
    private var listener: ListenerRegistration? = null

    // Every roll the listener has handed over, unfiltered. Scope and die are
    // applied here rather than in the query, so switching either is instant
    // and costs no reads.
    private var all: List<RollStat> = emptyList()

    fun setTable(tableId: String) {
        if (this.tableId == tableId) return
        this.tableId = tableId

        listener?.remove()
        listener = RollRepository.observeRollStats(tableId) { stats ->
            all = stats
            recompute()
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

    // ---- the arithmetic ----

    private fun recompute() {
        val state = _uiState.value
        val uid = AuthRepository.uid

        val scoped =
            if (state.scope == StatsScope.ME) all.filter { it.rollerUid == uid } else all

        // Only offer a chip for a die that has actually been thrown.
        val sides = scoped.map { it.sides }.distinct().sorted()

        // Keep the chosen die while it still has rolls in scope; otherwise
        // fall back to whichever has been thrown most.
        val selected = state.selectedSides?.takeIf { it in sides }
            ?: sides.maxByOrNull { n -> scoped.count { it.sides == n } }

        _uiState.value = state.copy(
            loaded = true,
            availableSides = sides,
            selectedSides = selected,
            die = selected?.let { breakdown(it, scoped.filter { r -> r.sides == it }) },
            leaderboard = selected?.let { leaderboard(it) }.orEmpty()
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
            expectedPerFace < 5.0 -> Fairness.TOO_FEW
            critical == null -> Fairness.NO_TEST
            chiSquare > critical -> Fairness.SUSPECT
            else -> Fairness.FAIR
        }

        return DieBreakdown(
            sides = sides,
            rolls = rolls.size,
            throws = throws,
            counts = counts,
            observedMean = if (throws > 0) sum / throws else 0.0,
            expectedMean = (sides + 1) / 2.0,
            chiSquare = chiSquare,
            critical = critical,
            fairness = fairness,
            crits = rolls.count { it.isCrit },
            fumbles = rolls.count { it.isFumble }
        )
    }

    // Always across the whole table, whatever the scope: a leaderboard of
    // one is not a leaderboard.
    private fun leaderboard(sides: Int): List<PlayerLine> =
        all.filter { it.sides == sides }
            .groupBy { it.rollerName }
            .map { (name, rolls) ->
                val faces = rolls.flatMap { it.faces }.filter { it in 1..sides }
                PlayerLine(
                    name = name,
                    throws = faces.size,
                    luck = if (faces.isEmpty()) 0.0
                    else faces.sum() / (faces.size.toDouble() * sides),
                    crits = rolls.count { it.isCrit }
                )
            }
            .sortedByDescending { it.luck }

    // ---- lifecycle ----

    override fun onCleared() {
        super.onCleared()
        listener?.remove()
    }
}
