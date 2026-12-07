package com.example.rollcall

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

// ============================================================
// Tables: the rooms rolls are posted into
// ============================================================
// memberUids is both the array the security rules check and the array the
// "my tables" query uses. members holds the character name each person
// plays here.

// One row in the Tables list.
data class TableSummary(
    val id: String,
    val name: String,
    val joinCode: String,
    val ownerUid: String,
    val memberCount: Int,
    val myCharacterName: String,
    val lastActivityAtMs: Long
)

object TableRepository {

    private val db = FirebaseFirestore.getInstance()

    // No I, O, 0 or 1 - this code gets read out loud across a table.
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    // How many documents to fetch per pass when clearing a table.
    private const val PAGE = 50L

    private fun newJoinCode(): String =
        (1..5).map { ALPHABET.random() }.joinToString("")

    private fun tables() = db.collection("tables")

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

        tables().add(table)
            .addOnSuccessListener { ref -> onReady(ref.id, code) }
            .addOnFailureListener { onError(it.message ?: "Could not create the table") }
    }

    // ---- listing the ones you are in ----
    // One array-contains query. Sorting happens here rather than in the
    // query, because ordering an array-contains query needs a composite
    // index and this list is never long.

    fun observeMyTables(
        uid: String,
        onChange: (List<TableSummary>) -> Unit
    ): ListenerRegistration =
        tables()
            .whereArrayContains("memberUids", uid)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null) return@addSnapshotListener
                onChange(
                    snapshot.documents.map { doc ->
                        val members = doc.get("members") as? Map<*, *>
                        val mine = members?.get(uid) as? Map<*, *>
                        TableSummary(
                            id = doc.id,
                            name = doc.getString("name") ?: "Table",
                            joinCode = doc.getString("joinCode") ?: "",
                            ownerUid = doc.getString("ownerUid") ?: "",
                            memberCount = (doc.get("memberUids") as? List<*>)?.size ?: 0,
                            myCharacterName = mine?.get("characterName") as? String ?: "",
                            lastActivityAtMs = doc.getTimestamp("lastActivityAt")
                                ?.toDate()?.time ?: 0L
                        )
                    }.sortedByDescending { it.lastActivityAtMs }
                )
            }

    // ---- watching one ----
    // The join code and the member count both live on the table document, so
    // one listener keeps the header current as people join.

    fun observeTable(
        tableId: String,
        onChange: (joinCode: String, memberCount: Int) -> Unit
    ): ListenerRegistration =
        tables().document(tableId)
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
        tables()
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

    // ---- leaving one ----
    // Your rolls stay in the log. They were facts when you made them, and the
    // name on them was copied at the time, so the history still reads right.

    fun leaveTable(
        tableId: String,
        uid: String,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        tables().document(tableId)
            .update(
                mapOf(
                    "memberUids" to FieldValue.arrayRemove(uid),
                    "members.$uid" to FieldValue.delete()
                )
            )
            .addOnSuccessListener { onDone() }
            .addOnFailureListener { onError(it.message ?: "Could not leave the table") }
    }

    // ---- deleting one, owner only ----
    // Firestore does not remove a document's subcollections with it, so the
    // rolls, messages and reactions are cleared first. Without this they
    // would be orphaned and unreachable forever.

    fun deleteTable(
        tableId: String,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        val table = tables().document(tableId)
        clearCollections(
            listOf(
                table.collection("reactions"),
                table.collection("messages"),
                table.collection("rolls")
            ),
            onDone = {
                table.delete()
                    .addOnSuccessListener { onDone() }
                    .addOnFailureListener { onError(it.message ?: "Could not delete the table") }
            },
            onError = onError
        )
    }

    // Clears each collection a page at a time, then moves on to the next.
    //
    // The documents are deleted one request each rather than in a WriteBatch.
    // Every roll deletion makes the rules evaluate isOwner(), which is a
    // get(), and a batched write is only allowed about twenty document reads
    // in total - so a batch of any size is refused outright. One delete per
    // request keeps each one well inside its own budget.
    private fun clearCollections(
        refs: List<CollectionReference>,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        val head = refs.firstOrNull()
        if (head == null) {
            onDone()
            return
        }

        head.limit(PAGE).get()
            .addOnSuccessListener { snapshot ->
                if (snapshot.isEmpty) {
                    clearCollections(refs.drop(1), onDone, onError)
                    return@addOnSuccessListener
                }

                // Firestore delivers these callbacks on the main thread, so
                // the counter needs no locking.
                var remaining = snapshot.size()
                var failed = false

                snapshot.documents.forEach { doc ->
                    doc.reference.delete()
                        .addOnSuccessListener {
                            remaining--
                            // More may be left in this collection, so come
                            // back to the same one.
                            if (remaining == 0 && !failed) {
                                clearCollections(refs, onDone, onError)
                            }
                        }
                        .addOnFailureListener {
                            if (!failed) {
                                failed = true
                                onError(it.message ?: "Could not delete the table's history")
                            }
                        }
                }
            }
            .addOnFailureListener {
                onError(it.message ?: "Could not read the table's history")
            }
    }
}
