package com.example.rollcall

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

// ============================================================
// Settings
// ============================================================
// Five values, all stored in DataStore, each one read somewhere real:
// sensitivity by the shake listener, haptics by the roll action, the crit
// rule by Dice.roll, the default die when the Roll screen first opens, and
// the theme by MainActivity.

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        // ---- shake ----
        Text("Shake sensitivity", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShakeSensitivity.entries.forEach { option ->
                FilterChip(
                    selected = settings.shakeSensitivity == option,
                    onClick = { viewModel.setShakeSensitivity(option) },
                    label = { Text(option.label) }
                )
            }
        }
        Text(
            "Low needs a harder shake.",
            style = MaterialTheme.typography.bodySmall
        )

        HorizontalDivider()

        // ---- haptics ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Buzz on roll", style = MaterialTheme.typography.bodyLarge)
            Switch(
                checked = settings.hapticsOn,
                onCheckedChange = { viewModel.setHaptics(it) }
            )
        }

        HorizontalDivider()

        // ---- default die ----
        Text("Default die", style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Dice.SIDES.forEach { sides ->
                FilterChip(
                    selected = settings.defaultDie == sides,
                    onClick = { viewModel.setDefaultDie(sides) },
                    label = { Text("d$sides") }
                )
            }
        }
        Text(
            "Used the next time the Roll screen opens.",
            style = MaterialTheme.typography.bodySmall
        )

        HorizontalDivider()

        // ---- crit rule ----
        Text("A critical hit is", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CritRule.entries.forEach { option ->
                FilterChip(
                    selected = settings.critRule == option,
                    onClick = { viewModel.setCritRule(option) },
                    label = { Text(option.label) }
                )
            }
        }
        Text(
            "Worked out when you roll and stored on the roll, so everyone at " +
                "the table sees the same badge.",
            style = MaterialTheme.typography.bodySmall
        )

        HorizontalDivider()

        // ---- theme ----
        Text("Theme", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeChoice.entries.forEach { option ->
                FilterChip(
                    selected = settings.theme == option,
                    onClick = { viewModel.setTheme(option) },
                    label = {
                        Text(option.name.lowercase().replaceFirstChar { it.uppercase() })
                    }
                )
            }
        }

        HorizontalDivider()

        TextButton(onClick = { AuthRepository.signOut() }) { Text("Sign out") }
    }
}
