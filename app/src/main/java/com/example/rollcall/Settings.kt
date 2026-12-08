package com.example.rollcall

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

// ============================================================
// The five settings, plus one stored marker
// ============================================================
// Each setting changes real behaviour somewhere: sensitivity in the shake
// listener, haptics in the roll action, the crit rule in Dice.roll, the
// default die in the ViewModel on first open.

enum class ShakeSensitivity(val threshold: Float, val label: String) {
    LOW(14f, "Low"),        // needs a hard shake
    MEDIUM(10f, "Medium"),
    HIGH(6f, "High")        // goes off easily
}

enum class CritRule(val threshold: Int, val label: String) {
    NAT_20(20, "Nat 20 only"),
    NINETEEN_TWENTY(19, "19–20")
}

enum class ThemeChoice { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val shakeSensitivity: ShakeSensitivity = ShakeSensitivity.MEDIUM,
    val hapticsOn: Boolean = true,
    val defaultDie: Int = 20,
    val critRule: CritRule = CritRule.NAT_20,
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    // Not a setting the user picks from a list: the moment they last erased
    // their stats. Stats count only rolls after it, which erases the numbers
    // without touching the roll log the whole app depends on being permanent.
    val statsResetAt: Long = 0L
)

// ============================================================
// Storage
// ============================================================

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore("settings")

object SettingsRepository {

    private val SHAKE = stringPreferencesKey("shake_sensitivity")
    private val HAPTICS = booleanPreferencesKey("haptics")
    private val DEFAULT_DIE = intPreferencesKey("default_die")
    private val CRIT = stringPreferencesKey("crit_rule")
    private val THEME = stringPreferencesKey("theme")
    private val STATS_RESET = longPreferencesKey("stats_reset_at")

    private var store: DataStore<Preferences>? = null

    // Called once, from MainActivity.onCreate.
    fun init(context: Context) {
        if (store == null) store = context.applicationContext.settingsStore
    }

    // ---- reading ----
    // Emits again every time any setting changes, so screens follow along
    // without being told. Falls back to defaults if init was never called.

    fun settings(): Flow<AppSettings> {
        val s = store ?: return flowOf(AppSettings())
        return s.data.map { p ->
            AppSettings(
                shakeSensitivity = enumOr(p[SHAKE], ShakeSensitivity.MEDIUM),
                hapticsOn = p[HAPTICS] ?: true,
                defaultDie = p[DEFAULT_DIE] ?: 20,
                critRule = enumOr(p[CRIT], CritRule.NAT_20),
                theme = enumOr(p[THEME], ThemeChoice.SYSTEM),
                statsResetAt = p[STATS_RESET] ?: 0L
            )
        }
    }

    // ---- writing ----

    suspend fun setShakeSensitivity(value: ShakeSensitivity) = put { it[SHAKE] = value.name }
    suspend fun setHaptics(value: Boolean) = put { it[HAPTICS] = value }
    suspend fun setDefaultDie(value: Int) = put { it[DEFAULT_DIE] = value }
    suspend fun setCritRule(value: CritRule) = put { it[CRIT] = value.name }
    suspend fun setTheme(value: ThemeChoice) = put { it[THEME] = value.name }
    suspend fun setStatsResetAt(value: Long) = put { it[STATS_RESET] = value }

    private suspend fun put(block: (MutablePreferences) -> Unit) {
        store?.edit(block)
    }

    // A stored name that no longer matches the enum should not crash the app.
    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        runCatching { enumValueOf<T>(name ?: "") }.getOrDefault(fallback)
}