package com.example.rollcall

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

// ============================================================
// Stats — is the die fair?
// ============================================================
// Reads the table's roll log and recounts it. Two controls at the top decide
// whose rolls and which die; everything below redraws from the same data,
// with no second query.

@Composable
fun StatsScreen(tableId: String) {
    val vm: StatsViewModel = viewModel()
    LaunchedEffect(tableId) { vm.setTable(tableId) }
    val state by vm.uiState.collectAsStateWithLifecycle()

    val die = state.die

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---- whose rolls ----
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatsScope.entries.forEach { scope ->
                    FilterChip(
                        selected = state.scope == scope,
                        onClick = { vm.setScope(scope) },
                        label = { Text(scope.label) }
                    )
                }
            }
        }

        if (die == null) {
            item {
                Text(
                    text = when {
                        !state.loaded -> "Loading rolls…"
                        state.scope == StatsScope.ME -> "You have not rolled at this table yet."
                        else -> "Nobody has rolled at this table yet."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            // ---- which die ----
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.availableSides) { sides ->
                        FilterChip(
                            selected = state.selectedSides == sides,
                            onClick = { vm.selectSides(sides) },
                            label = { Text("d$sides") }
                        )
                    }
                }
            }

            // ---- the headline numbers ----
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("Rolls", "${die.rolls}", null, Modifier.weight(1f))
                    Tile("Dice thrown", "${die.throws}", null, Modifier.weight(1f))
                    Tile(
                        label = "Average",
                        value = fmt(die.observedMean),
                        note = "expected ${fmt(die.expectedMean)}",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Crits and fumbles are stored per roll against the roller's own
            // threshold setting, so they are only meaningful on a d20.
            if (die.sides == 20) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Tile("Crits", "${die.crits}", null, Modifier.weight(1f))
                        Tile("Fumbles", "${die.fumbles}", null, Modifier.weight(1f))
                    }
                }
            }

            // ---- the shape of the distribution ----
            item {
                Card {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Every face thrown", style = MaterialTheme.typography.titleSmall)
                        FaceHistogram(
                            counts = die.counts,
                            expected = die.throws / die.sides.toFloat(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                        )
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Caption("1")
                            Caption(
                                text = "the line is a perfectly flat die",
                                modifier = Modifier.weight(1f),
                                align = TextAlign.Center
                            )
                            Caption("${die.sides}")
                        }
                    }
                }
            }

            // ---- the verdict ----
            item { Verdict(die) }

            // ---- how everyone is doing on this die ----
            item {
                Column {
                    Text(
                        "Luck on the d${die.sides}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Caption("mean face as a share of the maximum — 50% is average")
                }
            }
            items(state.leaderboard) { line ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = line.name,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Caption("${line.throws} thrown")
                    Text(pct(line.luck), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

// ============================================================
// The fairness test, in words
// ============================================================

@Composable
private fun Verdict(die: DieBreakdown) {
    val cutoff = fmt(die.critical ?: 0.0)
    val chi = fmt(die.chiSquare)

    val headline: String
    val detail: String
    when (die.fairness) {
        Fairness.TOO_FEW -> {
            headline = "Not enough rolls to tell"
            detail = "A chi-square test needs each face expected about five " +
                "times — ${die.sides * 5} throws on a d${die.sides}. " +
                "There are ${die.throws}."
        }
        Fairness.NO_TEST -> {
            headline = "No fairness test for a d${die.sides}"
            detail = "Cutoffs are only stored for the standard dice."
        }
        Fairness.FAIR -> {
            headline = "Looks fair"
            detail = "chi-square $chi, under the $cutoff cutoff for " +
                "${die.sides - 1} degrees of freedom at p = 0.05."
        }
        Fairness.SUSPECT -> {
            headline = "Running skewed"
            detail = "chi-square $chi, over the $cutoff cutoff for " +
                "${die.sides - 1} degrees of freedom at p = 0.05. Either the " +
                "die leans or this is the one time in twenty a fair one looks " +
                "like it does."
        }
    }

    Card {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = headline,
                style = MaterialTheme.typography.titleSmall,
                color = if (die.fairness == Fairness.SUSPECT) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            Caption(detail)
        }
    }
}

// ============================================================
// One bar per face, with a line where a flat die would sit
// ============================================================

@Composable
private fun FaceHistogram(counts: List<Int>, expected: Float, modifier: Modifier) {
    val barColor = MaterialTheme.colorScheme.primary
    val lineColor = MaterialTheme.colorScheme.onSurfaceVariant
    val tallest = (counts.maxOrNull() ?: 0).coerceAtLeast(1)

    Canvas(modifier = modifier) {
        // Bars share the width; a d100 gets hairline gaps so they still fit.
        val gap = if (counts.size > 24) 1f else 4f
        val barWidth =
            ((size.width - gap * (counts.size - 1)) / counts.size).coerceAtLeast(1f)

        counts.forEachIndexed { index, count ->
            val barHeight = size.height * (count / tallest.toFloat())
            drawRect(
                color = barColor,
                topLeft = Offset(index * (barWidth + gap), size.height - barHeight),
                size = Size(barWidth, barHeight)
            )
        }

        val y = size.height * (1f - (expected / tallest).coerceIn(0f, 1f))
        drawLine(
            color = lineColor,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 2f
        )
    }
}

// ============================================================
// Layout pieces with no logic
// ============================================================

@Composable
private fun Tile(label: String, value: String, note: String?, modifier: Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Caption(label)
            Text(value, style = MaterialTheme.typography.titleMedium)
            if (note != null) Caption(note)
        }
    }
}

@Composable
private fun Caption(
    text: String,
    modifier: Modifier = Modifier,
    align: TextAlign? = null
) {
    Text(
        text = text,
        modifier = modifier,
        textAlign = align,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun fmt(value: Double) = "%.2f".format(value)

private fun pct(value: Double) = "%.0f%%".format(value * 100)
