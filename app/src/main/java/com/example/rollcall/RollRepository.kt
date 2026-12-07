package com.example.rollcall

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query

// ============================================================
// Rolls in a table's feed
// ============================================================

// What the feed strip shows: a trimmed view of the stored document.
data class FeedRoll(
    val id: String,
    val rollerName: String,
    val label: String,
    val notation: String,
    val total: Int,
    val isCrit: Boolean,
    val isFumble: Boolean
)

object RollRepository {

    private val db = FirebaseFirestore.getInstance()

    // ---- writing ----
    // The roller's name is copied onto the roll rather than looked up.
    // Firestore has no joins, and a frozen name keeps the log readable after
    // someone renames their character or leaves the table.

    fun postRoll(
        tableId: String,
        rollerUid: String,
        rollerName: String,
        result: RollResult,
        onError: (String) -> Unit
    ) {
        val roll = hashMapOf(
            "rollerUid" to rollerUid,
            "rollerName" to rollerName,
            "label" to result.label,
            "notation" to result.notation,
            "dice" to result.dice,
            "kept" to result.kept,
            "modifier" to result.modifier,
            "total" to result.total,
            "mode" to result.mode.name,
            // Worked out by the roller from their own crit setting and then
            // stored, so every member sees the same badge on the same roll.
            "isCrit" to result.isCrit,
            "isFumble" to result.isFumble,
            "createdAt" to FieldValue.serverTimestamp()
        )

        db.collection("tables").document(tableId)
            .collection("rolls")
            .add(roll)
            .addOnFailureListener { onError(it.message ?: "Could not post the roll") }
    }

    // ---- reading, live ----
    // A snapshot listener pushes every change to every member within about a
    // second. Returns its registration so the caller can remove it: a leaked
    // listener keeps billing and fires into a screen that is gone.

    fun observeRolls(
        tableId: String,
        onChange: (List<FeedRoll>) -> Unit
    ): ListenerRegistration =
        db.collection("tables").document(tableId)
            .collection("rolls")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(10)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null) return@addSnapshotListener
                onChange(
                    snapshot.documents.map { doc ->
                        FeedRoll(
                            id = doc.id,
                            rollerName = doc.getString("rollerName") ?: "?",
                            label = doc.getString("label") ?: "",
                            notation = doc.getString("notation") ?: "",
                            total = (doc.getLong("total") ?: 0L).toInt(),
                            isCrit = doc.getBoolean("isCrit") ?: false,
                            isFumble = doc.getBoolean("isFumble") ?: false
                        )
                    }
                )
            }
}