package com.example.rollcall

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

// ============================================================
// Sign in / create account
// ============================================================
// One screen with a toggle rather than two, because at this stage the only difference between them is which Firebase call runs.
// Test1 Lgin: test01@gmail.com / testpass01
// Test2 Lgin: test02@gmail.com / testpass02
@Composable
fun LoginScreen(modifier: Modifier = Modifier) {

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Text("Rollcall", style = MaterialTheme.typography.displaySmall)
        Text(
            if (creating) "Create an account" else "Sign in",
            style = MaterialTheme.typography.titleMedium
        )

        OutlinedTextField(
            value = email,
            onValueChange = { email = it; error = null },
            label = { Text("Email") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; error = null },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )

        // ---- validate here, so a typo never costs a network round trip ----
        Button(
            enabled = !busy && email.isNotBlank() && password.length >= 6,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                busy = true
                val onError: (String) -> Unit = { message -> error = message; busy = false }
                if (creating) {
                    AuthRepository.createAccount(email, password, onError)
                } else {
                    AuthRepository.signIn(email, password, onError)
                }
            }
        ) { Text(if (creating) "Create account" else "Sign in") }

        error?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        TextButton(onClick = { creating = !creating; error = null }) {
            Text(if (creating) "I already have an account" else "New here? Create an account")
        }

        if (password.isNotEmpty() && password.length < 6) {
            Text("Password must be at least 6 characters.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}