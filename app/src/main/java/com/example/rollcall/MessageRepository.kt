package com.example.rollcall

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query

// ============================================================
// Chat in a table
// ============================================================
// Messages sit beside rolls in the same feed. The author's character name is
// copied onto each one for the same reason it is copied onto a roll: there
// are no joins, and a frozen name keeps the log readable later.

object MessageRepository {

    private val db = FirebaseFirestore.getInstance()

    fun postMessage(
        tableId: String,
        authorUid: String,
        authorName: String,
        text: String,
        onError: (String) -> Unit
    ) {
        val message = hashMapOf(
            "authorUid" to authorUid,
            "authorName" to authorName,
            "text" to text.trim(),
            "createdAt" to FieldValue.serverTimestamp()
        )

        db.collection("tables").document(tableId)
            .collection("messages")
            .add(message)
            .addOnFailureListener { onError(it.message ?: "Could not send the message") }
    }

    fun observeMessages(
        tableId: String,
        onChange: (List<MessageItem>) -> Unit
    ): ListenerRegistration =
        db.collection("tables").document(tableId)
            .collection("messages")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null) return@addSnapshotListener
                onChange(
                    snapshot.documents.map { doc ->
                        MessageItem(
                            id = doc.id,
                            authorName = doc.getString("authorName") ?: "?",
                            // A pending server timestamp reads as null until
                            // the write lands, so sort it as "just now".
                            createdAtMs = doc.getTimestamp("createdAt")?.toDate()?.time
                                ?: System.currentTimeMillis(),
                            text = doc.getString("text") ?: ""
                        )
                    }
                )
            }
}
