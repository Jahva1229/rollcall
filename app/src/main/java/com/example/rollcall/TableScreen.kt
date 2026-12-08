package com.example.rollcall

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

// ============================================================
// The table
// ============================================================
// Everyone's rolls and messages in one feed, newest first, pushed down by
// Firestore rather than polled. The join code sits at the top so inviting
// someone is reading five characters off the screen.

@Composable
fun TableScreen(
    tableId: String,
    characterName: String,
    modifier: Modifier = Modifier,
    viewModel: TableViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val myUid = AuthRepository.uid

    // Only one row shows its reaction picker at a time, so the feed stays
    // quiet until someone asks to react.
    var openPickerId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tableId, characterName) { viewModel.setTable(tableId, characterName) }

    Column(modifier = modifier.fillMaxSize()) {

        // ---- who is here, and how to invite one more ----
        Card(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Join code", style = MaterialTheme.typography.labelMedium)
                    Text(
                        state.joinCode.ifBlank { "…" },
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Text(
                    if (state.memberCount == 1) "1 player" else "${state.memberCount} players",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // ---- the feed, taking whatever height is left ----
        Box(modifier = Modifier.weight(1f)) {
            if (state.feed.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Nothing here yet. Roll something, or say hello.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(state.feed, key = { it.id }) { item ->
                        FeedRow(
                            item = item,
                            reactions = state.reactions[item.id].orEmpty(),
                            myUid = myUid,
                            pickerOpen = openPickerId == item.id,
                            onRowClick = {
                                openPickerId = if (openPickerId == item.id) null else item.id
                            },
                            onReact = {
                                viewModel.toggleReaction(item.id, it)
                                openPickerId = null
                            }
                        )
                    }
                }
            }
        }

        state.error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // ---- say something ----
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = state.draft,
                onValueChange = viewModel::setDraft,
                placeholder = { Text("Message") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = { viewModel.sendMessage() },
                enabled = state.draft.isNotBlank()
            ) { Text("Send") }
        }
    }
}

// ============================================================
// One line of the feed
// ============================================================
// Who, what, and the number on the right. Reactions only appear once
// somebody has given one; tapping the row opens the picker for that row and
// nothing else.

@Composable
private fun FeedRow(
    item: FeedItem,
    reactions: List<ReactionDoc>,
    myUid: String?,
    pickerOpen: Boolean,
    onRowClick: () -> Unit,
    onReact: (Reaction) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onRowClick() }
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.authorName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            when (item) {
                is RollItem -> if (item.label.isNotBlank()) {
                    Text(item.label, style = MaterialTheme.typography.bodySmall)
                }
                is MessageItem -> Text(item.text, style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (pickerOpen) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Reaction.entries.forEach { reaction ->
                    val isMine = reactions.any { it.uid == myUid && it.key == reaction.key }
                    Text(
                        reaction.emoji,
                        modifier = Modifier
                            .clickable { onReact(reaction) }
                            .padding(horizontal = 2.dp, vertical = 4.dp),
                        // Yours is the larger one, so tapping it again to take
                        // it back is obvious.
                        style = if (isMine) MaterialTheme.typography.titleLarge
                        else MaterialTheme.typography.bodyLarge
                    )
                }
            }
        } else {
            val summary = Reaction.entries.mapNotNull { reaction ->
                val count = reactions.count { it.key == reaction.key }
                if (count > 0) "${reaction.emoji}$count" else null
            }.joinToString("  ")

            if (summary.isNotEmpty()) {
                Text(summary, style = MaterialTheme.typography.bodySmall)
            }
        }

        // The number stays anchored right whether or not the picker is open.
        if (item is RollItem) {
            Text(
                when {
                    item.isCrit -> "CRIT ${item.total}"
                    item.isFumble -> "FAIL ${item.total}"
                    else -> "${item.total}"
                },
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}
