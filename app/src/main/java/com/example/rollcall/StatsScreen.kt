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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

// ============================================================
// Stats — is the die fair?
// ============================================================
// The verdict is the headline and the only thing most people will read. The
// test behind it is a chi-square goodness-of-fit against a flat die; none of
// that arithmetic is shown, because "looks fair" is the answer to the
// question actually being asked.
//
// tableId null means lifetime: this account's rolls across every table.

@Composable
fun StatsScreen(tableId: String?) {
    val vm: StatsViewModel = viewModel()
    LaunchedEffect(tableId) { vm.setSource(tableId) }
    val state by vm.uiState.collectAsStateWithLifecycle()

    val die = state.die

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---- whose rolls ----
        // Only a table can be read two ways. A lifetime total spans tables
        // nobody else is necessarily in, so it is always just this account.
        if (!state.lifetime) {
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
        }

        // A denied read or a missing index shows here rather than leaving the
        // screen looking merely empty.
        state.error?.let { message ->
            item {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        if (die == null) {
            item {
                Caption(
                    when {
                        !state.loaded -> "Counting rolls…"
                        state.lifetime -> "No rolls counted yet."
                        state.scope == StatsScope.ME -> "You have not rolled at this table yet."
                        else -> "Nobody has rolled at this table yet."
                    }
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

            // ---- the answer ----
            item { Verdict(die) }

            // ---- the two numbers people actually want ----
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile(
                        label = "Most rolled",
                        value = "${die.mostRolled}",
                        note = times(die.mostRolledCount),
                        modifier = Modifier.weight(1f)
                    )
                    Tile(
                        label = "Least rolled",
                        value = "${die.leastRolled}",
                        note = times(die.leastRolledCount),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("Rolls", "${die.rolls}", null, Modifier.weight(1f))
                    Tile(
                        label = "Average",
                        value = fmt(die.observedMean),
                        note = "expected ${fmt(die.expectedMean)}",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // ---- the shape of it ----
            item {
                Card {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FaceHistogram(
                            counts = die.counts,
                            expected = die.throws / die.sides.toFloat(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                        )
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Caption("1", Modifier.weight(1f))
                            Caption("${die.sides}")
                        }
                    }
                }
            }

            // ---- everyone else on the same die ----
            if (state.leaderboard.size > 1) {
                item {
                    Column {
                        Text("Luck", style = MaterialTheme.typography.titleSmall)
                        Caption("average roll as a share of d${die.sides} — 50% is normal")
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
                        Text(pct(line.luck), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // ---- starting over ----
        // Lifetime only, because this is the screen that claims to hold
        // everything. Nothing is deleted: see StatsViewModel.erase.
        if (state.lifetime) {
            item {
                if (state.confirmingErase) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Caption("Counts start again from now. Your rolls stay in each table's log.")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { vm.erase() }) { Text("Erase") }
                            TextButton(onClick = { vm.cancelErase() }) { Text("Cancel") }
                        }
                    }
                } else {
                    TextButton(onClick = { vm.askErase() }) { Text("Erase all stats") }
                }
            }
        }
    }
}

// ============================================================
// The verdict, and nothing more than the verdict
// ============================================================

@Composable
private fun Verdict(die: DieBreakdown) {
    val headline = when (die.fairness) {
        Fairness.TOO_FEW -> "Not enough rolls yet"
        Fairness.NO_TEST -> "No check for a d${die.sides}"
        Fairness.FAIR -> "Looks fair"
        Fairness.SKEWED -> "Looks skewed"
    }

    // One line at most, and only where it tells the reader something they
    // cannot see from the verdict alone.
    val note = when (die.fairness) {
        Fairness.TOO_FEW -> "${die.throwsNeeded} more to go"
        Fairness.NO_TEST -> null
        else -> null
    }

    Card {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = headline,
                style = MaterialTheme.typography.headlineSmall,
                color = if (die.fairness == Fairness.SKEWED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            if (note != null) Caption(note)
            // Crits depend on the roller's own threshold setting, so they
            // only mean anything on a d20.
            if (die.sides == 20 && (die.crits > 0 || die.fumbles > 0)) {
                Caption("${die.crits} crits · ${die.fumbles} fumbles")
            }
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
            Text(value, style = MaterialTheme.typography.headlineSmall)
            if (note != null) Caption(note)
        }
    }
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun times(count: Int) = if (count == 1) "once" else "$count times"

private fun fmt(value: Double) = "%.1f".format(value)

private fun pct(value: Double) = "%.0f%%".format(value * 100)

// ============================================================
// Lifetime stats as its own route
// ============================================================
// Reached from the Tables screen, so it is readable without being at a table
// at all. Same screen, no tableId.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyDiceScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My dice") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("Tables") }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            StatsScreen(tableId = null)
        }
    }
}
