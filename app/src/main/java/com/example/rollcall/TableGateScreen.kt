package com.example.rollcall

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// ============================================================
// Getting into a table
// ============================================================
// Stands in for the full Tables screen. Joining is where a character name is
// chosen, because that name is per table, not per account.

@Composable
fun TableGateScreen(
    onEntered: (tableId: String, tableName: String, characterName: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var characterName by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }
    var tableName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val uid = AuthRepository.uid

    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Text("Pick a table", style = MaterialTheme.typography.headlineSmall)

        // ---- the name other players will see on every roll ----
        OutlinedTextField(
            value = characterName,
            onValueChange = { characterName = it; error = null },
            label = { Text("Play as") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "Players at this table see this name on every roll you make.",
            style = MaterialTheme.typography.bodySmall
        )

        HorizontalDivider()

        // ---- join an existing one ----
        OutlinedTextField(
            value = joinCode,
            onValueChange = { joinCode = it.uppercase(); error = null },
            label = { Text("Join code") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            enabled = !busy && uid != null &&
                    characterName.isNotBlank() && joinCode.length == 5,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                busy = true
                TableRepository.joinByCode(
                    code = joinCode,
                    uid = uid!!,
                    characterName = characterName,
                    onReady = { id, name -> onEntered(id, name, characterName.trim()) },
                    onError = { error = it; busy = false }
                )
            }
        ) { Text("Join table") }

        HorizontalDivider()

        // ---- or start one ----
        OutlinedTextField(
            value = tableName,
            onValueChange = { tableName = it; error = null },
            label = { Text("New table name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedButton(
            enabled = !busy && uid != null &&
                    characterName.isNotBlank() && tableName.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                busy = true
                TableRepository.createTable(
                    name = tableName,
                    uid = uid!!,
                    characterName = characterName,
                    onReady = { id, _ -> onEntered(id, tableName.trim(), characterName.trim()) },
                    onError = { error = it; busy = false }
                )
            }
        ) { Text("Create a table") }

        error?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        TextButton(onClick = { AuthRepository.signOut() }) { Text("Sign out") }
    }
}