package com.example.rollcall

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.abs
import kotlin.math.sqrt

// ============================================================
// The Roll screen
// ============================================================
// tableId says where the roll is written, tableName and characterName say it
// in words. All three come from whatever chose the table.

@Composable
fun RollScreen(
    tableId: String,
    tableName: String,
    characterName: String,
    modifier: Modifier = Modifier,
    viewModel: RollViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current

    // Hand the destination over once, not on every recomposition.
    LaunchedEffect(tableId, characterName) {
        viewModel.setTable(tableId, characterName)
    }

    // One place both the button and the shake go through, so they always
    // behave identically.
    val throwDice: () -> Unit = {
        if (state.settings.hapticsOn) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        viewModel.roll()
    }

    ShakeToRoll(threshold = state.settings.shakeSensitivity.threshold, onShake = throwDice)

    var showSettings by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        // ---- where this roll is going, and the way into settings ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "$tableName · as $characterName",
                style = MaterialTheme.typography.bodyMedium
            )
            TextButton(onClick = { showSettings = true }) { Text("Settings") }
        }

        // ---- die type ----
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Dice.SIDES.forEach { sides ->
                FilterChip(
                    selected = state.dieSides == sides,
                    onClick = { viewModel.selectDie(sides) },
                    label = { Text("d$sides") }
                )
            }
        }

        // ---- notation, how many dice, and the modifier ----
        Card {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    state.notation,
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = FontFamily.Monospace
                )
                Stepper(
                    label = if (state.count == 1) "1 die" else "${state.count} dice",
                    onMinus = { viewModel.changeCount(-1) },
                    onPlus = { viewModel.changeCount(+1) }
                )
                Stepper(
                    label = "modifier ${withSign(state.modifier)}",
                    onMinus = { viewModel.changeModifier(-1) },
                    onPlus = { viewModel.changeModifier(+1) }
                )
            }
        }

        // ---- keep all / keep highest / keep lowest ----
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ModeChip("Normal", RollMode.NORMAL, state.mode, viewModel::setMode)
            ModeChip("Advantage", RollMode.ADVANTAGE, state.mode, viewModel::setMode)
            ModeChip("Disadvantage", RollMode.DISADVANTAGE, state.mode, viewModel::setMode)
        }

        // ---- what the roll is for ----
        OutlinedTextField(
            value = state.label,
            onValueChange = viewModel::setLabel,
            label = { Text("Label (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        // ---- throw it ----
        Button(onClick = throwDice, modifier = Modifier.fillMaxWidth()) { Text("Roll") }

        Text(
            "or shake the phone",
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        // ---- the last result ----
        state.lastResult?.let { result ->
            ResultCard(result = result, tableName = tableName)
        }

        // ---- live feed: the proof other devices are seeing this ----
        if (state.feed.isNotEmpty()) {
            HorizontalDivider()
            Text("At this table", style = MaterialTheme.typography.titleSmall)
            state.feed.forEach { roll ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        buildString {
                            append(roll.rollerName)
                            if (roll.label.isNotBlank()) append(" · ${roll.label}")
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        when {
                            roll.isCrit -> "CRIT  ${roll.total}"
                            roll.isFumble -> "CRIT FAIL  ${roll.total}"
                            else -> "${roll.total}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            settings = state.settings,
            viewModel = viewModel,
            onDismiss = { showSettings = false }
        )
    }
}

// ============================================================
// Pieces of the screen
// ============================================================

// A minus / label / plus row, used for both the dice count and the modifier.
@Composable
private fun Stepper(label: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onMinus) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }
        Text(label, style = MaterialTheme.typography.bodyLarge)
        TextButton(onClick = onPlus) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun ModeChip(
    text: String,
    mode: RollMode,
    selected: RollMode,
    onSelect: (RollMode) -> Unit
) {
    FilterChip(
        selected = selected == mode,
        onClick = { onSelect(mode) },
        label = { Text(text) }
    )
}

// The result. Discarded dice are struck through, so advantage is visible at a
// glance rather than needing an explanation.
@Composable
private fun ResultCard(result: RollResult, tableName: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (result.label.isNotBlank()) {
                Text(result.label, style = MaterialTheme.typography.titleMedium)
            }

            Text("${result.total}", style = MaterialTheme.typography.displayLarge)

            when {
                result.isCrit -> Text("CRIT", style = MaterialTheme.typography.titleMedium)
                result.isFumble -> Text("CRIT FAIL", style = MaterialTheme.typography.titleMedium)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                result.dice.forEach { die ->
                    val counted = die in result.kept
                    Text(
                        "$die",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (counted) null else TextDecoration.LineThrough
                    )
                }
                if (result.modifier != 0) {
                    Text(
                        withSign(result.modifier),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }

            Text("Posted to $tableName", style = MaterialTheme.typography.bodySmall)
        }
    }
}

// "+5", "-2", "+0"
private fun withSign(value: Int): String = if (value >= 0) "+$value" else "$value"

// ============================================================
// Shake to roll
// ============================================================

// Decides whether a burst of acceleration counts as a shake. The cooldown is
// what stops one vigorous shake throwing six rolls.
private class ShakeDetector {

    private val cooldownMs = 1200L
    private var lastShakeAtMs = 0L

    fun isShake(x: Float, y: Float, z: Float, nowMs: Long, threshold: Float): Boolean {
        // How far the phone is from sitting still. Gravity is always in the
        // reading, so subtract it out before comparing.
        val force = abs(sqrt(x * x + y * y + z * z) - 9.81f)

        if (force > threshold && nowMs - lastShakeAtMs > cooldownMs) {
            lastShakeAtMs = nowMs
            return true
        }
        return false
    }
}

// Listens to the accelerometer while this screen is showing AND the app is in
// the foreground, and stops on either condition ending. A listener left
// running drains the battery for nothing.
@Composable
private fun ShakeToRoll(threshold: Float, onShake: () -> Unit) {

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Keeps the effect from tearing down and rebuilding when these change.
    val currentOnShake by rememberUpdatedState(onShake)
    val currentThreshold by rememberUpdatedState(threshold)

    DisposableEffect(lifecycleOwner) {
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val detector = ShakeDetector()

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val shaken = detector.isShake(
                    event.values[0], event.values[1], event.values[2],
                    System.currentTimeMillis(), currentThreshold
                )
                if (shaken) currentOnShake()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) { }
        }

        // SENSOR_DELAY_UI is about 16 readings a second. A shake lasts a third
        // of a second, so this is plenty - a step detector needs GAME, this
        // does not, and the slower rate costs less battery.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> accelerometer?.let {
                    sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
                }
                Lifecycle.Event.ON_PAUSE -> sensorManager.unregisterListener(listener)
                else -> { }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            sensorManager.unregisterListener(listener)
        }
    }
}

// ============================================================
// Settings sheet
// ============================================================
// Five values, all stored in DataStore, each one read somewhere real.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(
    settings: AppSettings,
    viewModel: RollViewModel,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)

            // ---- shake ----
            Text("Shake sensitivity", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShakeSensitivity.entries.forEach { option ->
                    FilterChip(
                        selected = settings.shakeSensitivity == option,
                        onClick = { viewModel.setShakeSensitivity(option) },
                        label = { Text(option.label) }
                    )
                }
            }

            HorizontalDivider()

            // ---- haptics ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Buzz on roll", style = MaterialTheme.typography.bodyLarge)
                Switch(
                    checked = settings.hapticsOn,
                    onCheckedChange = { viewModel.setHaptics(it) }
                )
            }

            HorizontalDivider()

            // ---- default die ----
            Text("Default die", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Dice.SIDES.forEach { sides ->
                    FilterChip(
                        selected = settings.defaultDie == sides,
                        onClick = { viewModel.setDefaultDie(sides) },
                        label = { Text("d$sides") }
                    )
                }
            }

            HorizontalDivider()

            // ---- crit rule ----
            Text("A critical hit is", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CritRule.entries.forEach { option ->
                    FilterChip(
                        selected = settings.critRule == option,
                        onClick = { viewModel.setCritRule(option) },
                        label = { Text(option.label) }
                    )
                }
            }

            HorizontalDivider()

            // ---- theme ----
            Text("Theme", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeChoice.entries.forEach { option ->
                    FilterChip(
                        selected = settings.theme == option,
                        onClick = { viewModel.setTheme(option) },
                        label = {
                            Text(option.name.lowercase().replaceFirstChar { it.uppercase() })
                        }
                    )
                }
            }
        }
    }
}