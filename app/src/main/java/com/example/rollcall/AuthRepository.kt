package com.example.rollcall

import com.google.firebase.auth.FirebaseAuth

// ============================================================
// Accounts
// ============================================================
// An account is credentials. The name other players see is the character chosen when joining a table, which is a separate thing.

object AuthRepository {

    private val auth = FirebaseAuth.getInstance()

    val uid: String? get() = auth.currentUser?.uid

    fun signIn(email: String, password: String, onError: (String) -> Unit) {
        auth.signInWithEmailAndPassword(email.trim(), password)
            .addOnFailureListener { onError(it.message ?: "Could not sign in") }
    }

    fun createAccount(email: String, password: String, onError: (String) -> Unit) {
        auth.createUserWithEmailAndPassword(email.trim(), password)
            .addOnFailureListener { onError(it.message ?: "Could not create the account") }
    }

    fun signOut() = auth.signOut()
}