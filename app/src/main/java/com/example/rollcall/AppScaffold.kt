package com.example.rollcall

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

// ============================================================
// The shell every screen sits in
// ============================================================
// One top bar carrying Settings, one tab row underneath. Tabs replace each
// other rather than stacking, so Back leaves the app from any of them.
// Settings is a route rather than a dialog, so it is reachable from every
// tab and there is no overlay that can fail to appear.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold(
    tableId: String,
    tableName: String,
    characterName: String,
    onBackToTables: () -> Unit
) {
    // rememberSaveable, so neither the tab nor an open Settings page is lost
    // to a rotation.
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (showSettings) "Settings" else tableName) },
                navigationIcon = {
                    TextButton(onClick = onBackToTables) { Text("Tables") }
                },
                actions = {
                    TextButton(onClick = { showSettings = !showSettings }) {
                        Text(if (showSettings) "Done" else "Settings")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            if (showSettings) {
                SettingsScreen()
            } else {
                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Roll") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Table") })
                    Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Stats") })
                }
                when (tab) {
                    0 -> RollScreen(tableId, tableName, characterName)
                    1 -> TableScreen(tableId, characterName)
                    else -> StatsScreen(tableId)
                }
            }
        }
    }
}
