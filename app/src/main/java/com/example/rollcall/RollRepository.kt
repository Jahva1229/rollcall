package com.example.rollcall

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query

// ============================================================
// Rolls in a table's feed
// ============================================================

// What Stats needs from a roll: who threw it, what die, and every face that
// came up. Fairness is about the dice themselves, so this keeps all of them,
// not just the ones that counted toward a total.
data class RollStat(
    val rollerUid: String,
    val rollerName: String,
    val createdAtMs: Long,
    val sides: Int,
    val faces: List<Int>,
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
        onChange: (List<RollItem>) -> Unit
    ): ListenerRegistration =
        db.collection("tables").document(tableId)
            .collection("rolls")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null) return@addSnapshotListener
                onChange(
                    snapshot.documents.map { doc ->
                        RollItem(
                            id = doc.id,
                            authorName = doc.getString("rollerName") ?: "?",
                            // A pending server timestamp reads as null until
                            // the write lands, so sort it as "just now".
                            createdAtMs = doc.getTimestamp("createdAt")?.toDate()?.time
                                ?: System.currentTimeMillis(),
                            label = doc.getString("label") ?: "",
                            total = (doc.getLong("total") ?: 0L).toInt(),
                            isCrit = doc.getBoolean("isCrit") ?: false,
                            isFumble = doc.getBoolean("isFumble") ?: false
                        )
                    }
                )
            }

    // ---- reading, for Stats ----
    // Two queries over the same documents. One table's worth comes from its
    // own subcollection; a lifetime total needs every table at once, which is
    // what a collection group query is for. Both are capped, and both drop a
    // roll whose notation will not parse rather than guessing at it.

    fun observeRollStats(
        tableId: String,
        onChange: (List<RollStat>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration =
        db.collection("tables").document(tableId)
            .collection("rolls")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(500)
            .addSnapshotListener { snapshot, error ->
                // A denied read or a missing index arrives here and nowhere
                // else. Swallowed, it looks exactly like an empty table.
                if (error != null) onError(error.message ?: "Could not read rolls.")
                if (snapshot != null) onChange(snapshot.documents.mapNotNull(::toRollStat))
            }

    // Every roll this account has ever made, in any table, including tables
    // it has since left. The uid filter is not a convenience: the rules only
    // open a collection group read for rolls the reader threw themselves.
    fun observeMyRollStats(
        uid: String,
        onChange: (List<RollStat>) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration =
        db.collectionGroup("rolls")
            .whereEqualTo("rollerUid", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(1000)
            .addSnapshotListener { snapshot, error ->
                // A denied read or a missing index arrives here and nowhere
                // else. Swallowed, it looks exactly like an empty table.
                if (error != null) onError(error.message ?: "Could not read rolls.")
                if (snapshot != null) onChange(snapshot.documents.mapNotNull(::toRollStat))
            }

    private fun toRollStat(doc: DocumentSnapshot): RollStat? {
        val sides = Dice.sidesOf(doc.getString("notation") ?: "") ?: return null
        val faces = (doc.get("dice") as? List<*>)
            ?.mapNotNull { (it as? Number)?.toInt() }
            .orEmpty()
        if (faces.isEmpty()) return null

        return RollStat(
            rollerUid = doc.getString("rollerUid") ?: "",
            rollerName = doc.getString("rollerName") ?: "?",
            // Null until the server stamps it, which is how a roll made
            // seconds ago reads on the device that made it.
            createdAtMs = doc.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
            sides = sides,
            faces = faces,
            isCrit = doc.getBoolean("isCrit") ?: false,
            isFumble = doc.getBoolean("isFumble") ?: false
        )
    }
}
