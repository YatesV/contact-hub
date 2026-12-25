package com.yatesv.contacthub.ui

import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.PinHash
import com.yatesv.contacthub.data.PinTries
import android.content.Context
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun canUseBiometric(act: FragmentActivity) =
    BiometricManager.from(act).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

fun biometricPrompt(act: FragmentActivity, title: String, onUsePin: () -> Unit = {}, onOk: () -> Unit) {
    val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onOk() }
        override fun onAuthenticationError(code: Int, msg: CharSequence) { if (code == BiometricPrompt.ERROR_NEGATIVE_BUTTON) onUsePin() }
    })
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder().setTitle(title).setNegativeButtonText("Use PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK).build(),
    )
}

/** Hidden chats always need your fingerprint or PIN. */
fun unlockHidden(act: MainActivity, onOk: () -> Unit) {
    if (Nav.hiddenUnlocked) { onOk(); return }
    val s = Hub.settings.value
    when {
        s.useBiometric && canUseBiometric(act) -> biometricPrompt(act, "Unlock hidden chats", onUsePin = { if (Hub.settings.value.pinHash.isNotBlank()) { Nav.openHiddenAfterUnlock = true; Nav.locked = true } }) { Nav.hiddenUnlocked = true; onOk() }
        s.pinHash.isNotBlank() -> { Nav.openHiddenAfterUnlock = true; Nav.locked = true }
        else -> Toast.makeText(act, "Set a PIN or fingerprint in Settings > Lock & hidden first", Toast.LENGTH_LONG).show()
    }
}

/** "Too many tries" with a live countdown, or null when a try is allowed. */
@Composable
fun pinWait(refresh: Int): String? {
    val ctx = LocalContext.current
    var left by remember { mutableLongStateOf(PinTries.remaining(ctx)) }
    LaunchedEffect(refresh) { while (true) { left = PinTries.remaining(ctx); if (left <= 0) break; delay(500) } }
    if (left <= 0) return null
    val s = (left + 999) / 1000
    return "Too many tries. Try again in ${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

/** Checks the PIN off the main thread; the old way of storing it is upgraded once it's typed correctly. */
suspend fun checkPin(ctx: Context, pin: String): PinTries.Result = withContext(Dispatchers.Default) {
    val stored = Hub.settings.value.pinHash
    PinTries.check(ctx, pin, stored).also { r ->
        if (r == PinTries.Result.OK && PinHash.isOld(stored)) { val better = PinHash.make(pin); Hub.settings.update { if (it.pinHash == stored) it.copy(pinHash = better) else it } }
    }
}

@Composable
fun LockScreen(act: FragmentActivity, onUnlock: () -> Unit) {
    val s = Hub.settings.value
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var tries by remember { mutableIntStateOf(0) }
    val wait = pinWait(tries)
    val digits = PinHash.digits(s.pinHash)
    val bio = s.useBiometric && canUseBiometric(act)
    val byFinger = { PinTries.reset(act); onUnlock() }
    LaunchedEffect(Unit) { if (bio) biometricPrompt(act, "Unlock Orbit", onOk = byFinger) }

    fun check() {
        if (checking || wait != null || pin.length < 4) return
        checking = true
        scope.launch {
            val r = checkPin(act, pin)
            checking = false
            if (r == PinTries.Result.OK) onUnlock() else { error = r == PinTries.Result.WRONG; pin = ""; tries++ }
        }
    }

    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text("Orbit is locked", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(20.dp))
        if (s.pinHash.isNotBlank()) {
            Text("•".repeat(pin.length).ifEmpty { " " }, fontSize = 32.sp, letterSpacing = 6.sp)
            Text(wait ?: if (error) "Wrong PIN" else if (digits == 0 && pin.length >= 4) "Tap ✓ when you're done" else " ",
                color = if (wait != null || error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            val keys = listOf("123", "456", "789", "<0✓")
            keys.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { k ->
                        TextButton({
                            error = false
                            when (k) {
                                '<' -> pin = pin.dropLast(1)
                                '✓' -> check()
                                // Checked by itself once the last digit is in, so a half-typed PIN never counts as a wrong try
                                else -> if (pin.length < 12) { pin += k; if (pin.length == digits) check() }
                            }
                        }, Modifier.size(80.dp).semantics { if (k == '<') contentDescription = "Delete digit" else if (k == '✓') contentDescription = "Unlock" },
                            enabled = wait == null && !checking) { Text(if (k == '<') "⌫" else k.toString(), fontSize = 28.sp) }
                    }
                }
            }
        }
        if (bio) TextButton({ biometricPrompt(act, "Unlock Orbit", onOk = byFinger) }) {
            Icon(Icons.Default.Fingerprint, null); Spacer(Modifier.size(8.dp)); Text("Use fingerprint")
        }
        if (!bio && s.pinHash.isBlank()) TextButton(onUnlock) { Text("Open") }
    }
}

/** Sets or changes the PIN. [askCurrent] = type the current one first, so someone holding your unlocked phone can't change it to get into hidden chats. */
@Composable
fun PinDialog(askCurrent: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var tries by remember { mutableIntStateOf(0) }
    val wait = if (askCurrent) pinWait(tries) else null
    @Composable fun field(value: String, label: String, set: (String) -> Unit) = OutlinedTextField(value, { if (it.all(Char::isDigit) && it.length <= 12) set(it) }, label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (askCurrent) "Change PIN" else "Set PIN") },
        text = {
            Column {
                if (askCurrent) field(current, "Current PIN") { current = it; wrong = false }
                field(pin, "New PIN, 4–12 digits") { pin = it }
                (wait ?: if (wrong) "That's not your current PIN" else null)?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            TextButton({
                busy = true
                scope.launch {
                    if (askCurrent && checkPin(ctx, current) != PinTries.Result.OK) { busy = false; wrong = true; current = ""; tries++; return@launch }
                    val made = withContext(Dispatchers.Default) { PinHash.make(pin) }
                    Hub.settings.update { it.copy(pinHash = made) }
                    PinTries.reset(ctx); onDone()
                }
            }, enabled = !busy && wait == null && pin.length >= 4 && (!askCurrent || current.length >= 4)) { Text("Save") }
        },
        dismissButton = { TextButton(onDone) { Text("Cancel") } },
    )
}
