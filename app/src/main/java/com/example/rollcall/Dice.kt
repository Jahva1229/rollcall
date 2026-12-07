package com.example.rollcall

import kotlin.random.Random

// ============================================================
// A dice expression
// ============================================================

enum class KeepMode { ALL, HIGHEST, LOWEST }

// 2d20kh1+5 is: two d20s, keep the highest one, add five.
data class DiceSpec(
    val count: Int = 1,
    val sides: Int = 20,
    val keepMode: KeepMode = KeepMode.ALL,
    val keepCount: Int = 1,
    val modifier: Int = 0
) {
    // Canonical text. The chips and steppers rewrite this, so what the field
    // shows is always exactly what will be rolled.
    val notation: String
        get() {
            val keep = when (keepMode) {
                KeepMode.ALL -> ""
                KeepMode.HIGHEST -> "kh$keepCount"
                KeepMode.LOWEST -> "kl$keepCount"
            }
            val mod = when {
                modifier > 0 -> "+$modifier"
                modifier < 0 -> "$modifier"
                else -> ""
            }
            return "${count}d$sides$keep$mod"
        }
}

// The outcome of one roll, and the shape written to Firestore.
data class RollResult(
    val notation: String,
    val dice: List<Int>,      // every die thrown
    val kept: List<Int>,      // the ones that counted
    val modifier: Int,
    val total: Int,
    val label: String,
    val isCrit: Boolean,
    val isFumble: Boolean
)

// ============================================================
// Parsing and rolling
// ============================================================

object Dice {

    // The die types offered as chips. Typing reaches any number of sides.
    val SIDES = listOf(4, 6, 8, 10, 12, 20, 100)

    // Bounds, so a typo like 9999d9999 cannot hang the app.
    const val MAX_COUNT = 100
    const val MAX_SIDES = 1000
    const val MAX_MODIFIER = 999

    // NdS, optionally kh/kl with a count, optionally one modifier.
    // Accepts: d20 · 2d20 · 4d6kh3 · 2d20kl1-2 · 1d100 + 5
    private val PATTERN = Regex(
        """^\s*(\d*)\s*[dD]\s*(\d+)\s*(?:([kK][hHlL])\s*(\d*))?\s*([+-]\s*\d+)?\s*$"""
    )

    // Null means "not something this app can roll", which is how the Roll
    // button knows to stay disabled.
    fun parse(input: String): DiceSpec? {
        val match = PATTERN.matchEntire(input) ?: return null
        val (countText, sidesText, keepText, keepCountText, modifierText) = match.destructured

        val count = countText.ifBlank { "1" }.toIntOrNull() ?: return null
        val sides = sidesText.toIntOrNull() ?: return null
        if (count !in 1..MAX_COUNT) return null
        if (sides !in 2..MAX_SIDES) return null

        val keepMode = when (keepText.lowercase()) {
            "kh" -> KeepMode.HIGHEST
            "kl" -> KeepMode.LOWEST
            else -> KeepMode.ALL
        }
        val keepCount =
            if (keepMode == KeepMode.ALL) 1
            else keepCountText.ifBlank { "1" }.toIntOrNull() ?: return null
        if (keepCount !in 1..count) return null

        // "+ 5" and "+5" are the same thing to a person typing in a hurry.
        val modifier = modifierText.replace(" ", "").ifBlank { "0" }.toIntOrNull() ?: return null
        if (modifier !in -MAX_MODIFIER..MAX_MODIFIER) return null

        return DiceSpec(count, sides, keepMode, keepCount, modifier)
    }

    // critOn comes from the user's settings: 20 for "Nat 20 only", 19 for "19-20".
    fun roll(spec: DiceSpec, label: String, critOn: Int): RollResult {

        val dice = List(spec.count) { Random.nextInt(1, spec.sides + 1) }

        val kept = when (spec.keepMode) {
            KeepMode.ALL -> dice
            KeepMode.HIGHEST -> dice.sortedDescending().take(spec.keepCount)
            KeepMode.LOWEST -> dice.sorted().take(spec.keepCount)
        }

        // Crit and fumble only mean anything when a single d20 decides the
        // outcome. Summing three d20s has no "natural 20" to speak of.
        val singleD20 = spec.sides == 20 && kept.size == 1

        return RollResult(
            notation = spec.notation,
            dice = dice,
            kept = kept,
            modifier = spec.modifier,
            total = kept.sum() + spec.modifier,
            label = label,
            isCrit = singleD20 && kept.first() >= critOn,
            isFumble = singleD20 && kept.first() == 1
        )
    }
}
