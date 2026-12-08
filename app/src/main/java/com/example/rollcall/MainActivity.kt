package com.example.rollcall

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.rollcall.ui.theme.RollcallTheme

// ============================================================
// Two gates, then the app
// ============================================================
// Not signed in -> Login. Signed in but no table open -> the Tables list, or
// lifetime stats.
// A table open -> the tabs. Nothing is pushed on a back stack, so Back never
// lands on a screen already passed.

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Must run before any ViewModel reads settings, or they stay at their defaults.
        SettingsRepository.init(this)

        setContent {
            // The theme is the one setting read outside a single screen, so it
            // is collected here, above everything it affects.
            // remember, or settings() hands back a new Flow on every
            // recomposition and the collection restarts each time.
            val settingsFlow = remember { SettingsRepository.settings() }
            val settings by settingsFlow.collectAsStateWithLifecycle(AppSettings())

            val dark = when (settings.theme) {
                ThemeChoice.SYSTEM -> isSystemInDarkTheme()
                ThemeChoice.LIGHT -> false
                ThemeChoice.DARK -> true
            }

            // Dynamic colour off, so Light and Dark follow the user's choice
            // rather than the wallpaper.
            RollcallTheme(darkTheme = dark, dynamicColor = false) {
                AuthGate {

                    // Which table this device is rolling into.
                    // rememberSaveable, so a rotation does not throw you back
                    // to the picker.
                    var tableId by rememberSaveable { mutableStateOf("") }
                    var tableName by rememberSaveable { mutableStateOf("") }
                    var characterName by rememberSaveable { mutableStateOf("") }

                    // Lifetime stats sit beside the Tables list rather than
                    // inside a table, since they span all of them.
                    var showMyDice by rememberSaveable { mutableStateOf(false) }

                    if (tableId.isEmpty()) {
                        if (showMyDice) {
                            MyDiceScreen(onBack = { showMyDice = false })
                        } else {
                            TablesScreen(
                                onEntered = { id, name, character ->
                                    tableId = id
                                    tableName = name
                                    characterName = character
                                },
                                onMyDice = { showMyDice = true }
                            )
                        }
                    } else {
                        AppScaffold(
                            tableId = tableId,
                            tableName = tableName,
                            characterName = characterName,
                            onBackToTables = { tableId = "" }
                        )
                    }
                }
            }
        }
    }
}
