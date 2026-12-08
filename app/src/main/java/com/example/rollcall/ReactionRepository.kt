package com.example.rollcall

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

// ============================================================
// Reactions
// ============================================================
// Reactions live in their own collection rather than on the thing being
// reacted to, because a roll is a fact: the security rules deny every update
// to a roll document, and that claim is worth more than the convenience.
//
// One document per person per item, with the id "<targetId>_<uid>", so a
// person can only ever hold one reaction on a thing and the rule that checks
// it is a single comparison. One listener covers the whole table.

enum class Reaction(val key: String, val emoji: String) {
    FIRE("fire", "🔥"),
    SKULL("skull", "💀"),
    PARTY("party", "🎉")
}

data class ReactionDoc(
    val targetId: String,
    val uid: String,
    val key: String
)

object ReactionRepository {

    private val db = FirebaseFirestore.getInstance()

    private fun reactions(tableId: String) =
        db.collection("tables").document(tableId).collection("reactions")

    // Passing null clears this person's reaction on that item.
    fun setReaction(
        tableId: String,
        targetId: String,
        uid: String,
        reaction: Reaction?,
        onError: (String) -> Unit
    ) {
        val doc = reactions(tableId).document("${targetId}_$uid")

        if (reaction == null) {
            doc.delete().addOnFailureListener {
                onError(it.message ?: "Could not remove the reaction")
            }
        } else {
            doc.set(
                hashMapOf(
                    "targetId" to targetId,
                    "uid" to uid,
                    "key" to reaction.key
                )
            ).addOnFailureListener { onError(it.message ?: "Could not react") }
        }
    }

    fun observeReactions(
        tableId: String,
        onChange: (List<ReactionDoc>) -> Unit
    ): ListenerRegistration =
        reactions(tableId)
            .limit(500)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null) return@addSnapshotListener
                onChange(
                    snapshot.documents.map { doc ->
                        ReactionDoc(
                            targetId = doc.getString("targetId") ?: "",
                            uid = doc.getString("uid") ?: "",
                            key = doc.getString("key") ?: ""
                        )
                    }
                )
            }
}
