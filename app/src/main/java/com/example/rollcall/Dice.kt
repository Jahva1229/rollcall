package com.example.rollcall

import kotlin.random.Random

// ============================================================
// What a roll is made of
// ============================================================

enum class RollMode { NORMAL, ADVANTAGE, DISADVANTAGE }

// The outcome of one roll. This is also the shape written to Firestore, so
// every field here is something the table feed needs.
data class RollResult(
    val notation: String,     // "2d20kh1+5"
    val dice: List<Int>,      // every die that was thrown
    val kept: List<Int>,      // the ones that counted toward the total
    val modifier: Int,
    val total: Int,
    val mode: RollMode,
    val label: String,        // "Stealth check"
    val isCrit: Boolean,
    val isFumble: Boolean
)

// ============================================================
// Building and throwing a roll
// ============================================================

object Dice {

    // The die types offered on screen.
    val SIDES = listOf(4, 6, 8, 10, 12, 20, 100)

    fun notation(sides: Int, count: Int, modifier: Int, mode: RollMode): String {
        val keep = when (mode) {
            RollMode.NORMAL -> ""
            RollMode.ADVANTAGE -> "kh1"      // keep highest 1
            RollMode.DISADVANTAGE -> "kl1"   // keep lowest 1
        }
        val mod = when {
            modifier > 0 -> "+$modifier"
            modifier < 0 -> "$modifier"
            else -> ""
        }
        return "${count}d$sides$keep$mod"
    }

    // Throws the dice and works out everything the feed will display.
    // critOn comes from the user's settings: 20 for "Nat 20 only", 19 for "19-20".
    fun roll(
        sides: Int,
        count: Int,
        modifier: Int,
        mode: RollMode,
        label: String,
        critOn: Int
    ): RollResult {

        val dice = List(count) { Random.nextInt(1, sides + 1) }

        val kept = when (mode) {
            RollMode.NORMAL -> dice
            RollMode.ADVANTAGE -> listOf(dice.max())
            RollMode.DISADVANTAGE -> listOf(dice.min())
        }

        // Crit and fumble only mean anything when a single d20 decides the
        // outcome. Summing three d20s has no "natural 20" to speak of.
        val singleD20 = sides == 20 && kept.size == 1
        val face = kept.first()

        return RollResult(
            notation = notation(sides, count, modifier, mode),
            dice = dice,
            kept = kept,
            modifier = modifier,
            total = kept.sum() + modifier,
            mode = mode,
            label = label,
            isCrit = singleD20 && face >= critOn,
            isFumble = singleD20 && face == 1
        )
    }
}