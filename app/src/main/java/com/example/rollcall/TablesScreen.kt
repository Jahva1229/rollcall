package com.example.rollcall

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

// ============================================================
// Tables
// ============================================================
// Where a returning player lands: the tables they are in, found with one
// array-contains query on memberUids. Tapping one opens it with the
// character they already play there, so the name is only chosen once.

@Composable
fun TablesScreen(
    onEntered: (tableId: String, tableName: String, characterName: String) -> Unit,
    onMyDice: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TablesViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val myUid = AuthRepository.uid

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Your tables",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
                // Stats for every table at once, so they are reachable
                // without opening one.
                TextButton(onClick = onMyDice) { Text("My dice") }
            }
        }

        // Errors belong at the top. Below the form they sit off the bottom of
        // the screen, which is how a failing delete looked like nothing
        // happening at all.
        state.error?.let { message ->
            item {
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        if (state.tables.isEmpty()) {
            item {
                Text(
                    "You are not at a table yet. Join one with a code, or start your own.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            items(state.tables, key = { it.id }) { table ->
                TableRow(
                    table = table,
                    isOwner = table.ownerUid == myUid,
                    confirming = state.confirmingId == table.id,
                    enabled = !state.busy,
                    onOpen = { onEntered(table.id, table.name, table.myCharacterName) },
                    onAskConfirm = { viewModel.askConfirm(table.id) },
                    onCancel = { viewModel.cancelConfirm() },
                    onLeave = { viewModel.leave(table.id) },
                    onDelete = { viewModel.delete(table.id) }
                )
            }
        }

        // The whole form is one lazy item, so the text fields are not
        // recycled every time the tables listener fires.
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                // ---- the name other players see on every roll ----
                OutlinedTextField(
                    value = state.characterName,
                    onValueChange = viewModel::setCharacterName,
                    label = { Text("Play as") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Used when you join or create a table. Players there see " +
                        "this name on every roll you make.",
                    style = MaterialTheme.typography.bodySmall
                )

                // ---- join an existing one ----
                OutlinedTextField(
                    value = state.joinCode,
                    onValueChange = viewModel::setJoinCode,
                    label = { Text("Join code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    enabled = !state.busy && myUid != null &&
                        state.characterName.isNotBlank() && state.joinCode.length == 5,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { viewModel.join(onEntered) }
                ) { Text("Join table") }

                // ---- or start one ----
                OutlinedTextField(
                    value = state.newTableName,
                    onValueChange = viewModel::setNewTableName,
                    label = { Text("New table name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    enabled = !state.busy && myUid != null &&
                        state.characterName.isNotBlank() && state.newTableName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { viewModel.create(onEntered) }
                ) { Text("Create a table") }
            }
        }

        item {
            TextButton(onClick = { AuthRepository.signOut() }) { Text("Sign out") }
        }
    }
}

// ============================================================
// One table in the list
// ============================================================
// The confirm step is inline rather than a dialog, so leaving or deleting
// takes a deliberate second tap without anything popping over the screen.

@Composable
private fun TableRow(
    table: TableSummary,
    isOwner: Boolean,
    confirming: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    onAskConfirm: () -> Unit,
    onCancel: () -> Unit,
    onLeave: () -> Unit,
    onDelete: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled && !confirming) { onOpen() }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(table.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    table.joinCode,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace
                )
            }

            Text(
                buildString {
                    if (table.myCharacterName.isNotBlank()) {
                        append("Playing as ${table.myCharacterName} · ")
                    }
                    append(if (table.memberCount == 1) "1 player" else "${table.memberCount} players")
                    append(if (isOwner) " · Owner" else " · Player")
                },
                style = MaterialTheme.typography.bodySmall
            )

            if (confirming) {
                Text(
                    if (isOwner) {
                        "Delete ${table.name} for everyone? Its rolls and messages go too."
                    } else {
                        "Leave ${table.name}? Your past rolls stay in its log."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        enabled = enabled,
                        onClick = { if (isOwner) onDelete() else onLeave() }
                    ) { Text(if (isOwner) "Delete" else "Leave") }
                    TextButton(enabled = enabled, onClick = onCancel) { Text("Cancel") }
                }
            } else {
                TextButton(enabled = enabled, onClick = onAskConfirm) {
                    Text(if (isOwner) "Delete table" else "Leave table")
                }
            }
        }
    }
}
