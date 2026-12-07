package com.example.rollcall

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

// ============================================================
// Tables: the rooms rolls are posted into
// ============================================================
// memberUids is the array the security rules check and the array an
// array-contains query uses to list someone's rooms. members holds the
// character name each person plays here.

object TableRepository {

    private val db = FirebaseFirestore.getInstance()

    // No I, O, 0 or 1 - this code gets read out loud across a table.
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private fun newJoinCode(): String =
        (1..5).map { ALPHABET.random() }.joinToString("")

    // ---- making one ----

    fun createTable(
        name: String,
        uid: String,
        characterName: String,
        onReady: (tableId: String, joinCode: String) -> Unit,
        onError: (String) -> Unit
    ) {
        val code = newJoinCode()
        val table = hashMapOf(
            "name" to name.trim(),
            "joinCode" to code,
            "ownerUid" to uid,
            "memberUids" to listOf(uid),
            "members" to mapOf(uid to mapOf("characterName" to characterName.trim())),
            "lastActivityAt" to FieldValue.serverTimestamp()
        )

        db.collection("tables").add(table)
            .addOnSuccessListener { ref -> onReady(ref.id, code) }
            .addOnFailureListener { onError(it.message ?: "Could not create the table") }
    }

    // ---- watching one ----
    // The join code and the member count both live on the table document, so
    // one listener keeps the header current as people join.

    fun observeTable(
        tableId: String,
        onChange: (joinCode: String, memberCount: Int) -> Unit
    ): ListenerRegistration =
        db.collection("tables").document(tableId)
            .addSnapshotListener { doc, _ ->
                if (doc == null || !doc.exists()) return@addSnapshotListener
                onChange(
                    doc.getString("joinCode") ?: "",
                    (doc.get("memberUids") as? List<*>)?.size ?: 0
                )
            }

    // ---- joining one ----
    // Two writes in one update: your uid into the array, your character into
    // the map. The security rule allows exactly this and nothing else.

    fun joinByCode(
        code: String,
        uid: String,
        characterName: String,
        onReady: (tableId: String, tableName: String) -> Unit,
        onError: (String) -> Unit
    ) {
        db.collection("tables")
            .whereEqualTo("joinCode", code.trim().uppercase())
            .limit(1)
            .get()
            .addOnSuccessListener { snapshot ->
                val doc = snapshot.documents.firstOrNull()
                if (doc == null) {
                    onError("No table with that code")
                    return@addOnSuccessListener
                }
                doc.reference.update(
                    mapOf(
                        "memberUids" to FieldValue.arrayUnion(uid),
                        "members.$uid.characterName" to characterName.trim()
                    )
                )
                    .addOnSuccessListener { onReady(doc.id, doc.getString("name") ?: "Table") }
                    .addOnFailureListener { onError(it.message ?: "Could not join") }
            }
            .addOnFailureListener { onError(it.message ?: "Could not look up that code") }
    }
}