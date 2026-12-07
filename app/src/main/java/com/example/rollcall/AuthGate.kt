package com.example.rollcall

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.firebase.auth.FirebaseAuth

// ============================================================
// Who gets to see the app
// ============================================================
// Login is rendered instead of the app, never pushed on top of it, so Back
// from inside never lands on a screen the user already passed.

@Composable
fun AuthGate(content: @Composable () -> Unit) {

    val auth = remember { FirebaseAuth.getInstance() }
    var signedIn by remember { mutableStateOf(auth.currentUser != null) }

    // Firebase tells us the moment sign-in or sign-out completes, so neither
    // screen has to navigate anywhere.
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { signedIn = it.currentUser != null }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    if (signedIn) content() else LoginScreen()
}