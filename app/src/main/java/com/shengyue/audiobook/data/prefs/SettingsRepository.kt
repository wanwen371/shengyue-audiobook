package com.shengyue.audiobook.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Typed, observable application settings backed by DataStore. */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val ROOTS = stringSetPreferencesKey("root_uris")
        val THEME = stringPreferencesKey("theme") // system | light | dark
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val DEFAULT_SPEED = floatPreferencesKey("default_speed")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val AUTO_REWIND = stringPreferencesKey("auto_rewind") // off | small | medium
        val VOLUME_BOOST_DB = intPreferencesKey("volume_boost_db")
        val SLEEP_MINUTES = intPreferencesKey("sleep_minutes") // -1 = end of file
        val FADE_OUT = booleanPreferencesKey("fade_out")
        val SHAKE_TO_RESET = booleanPreferencesKey("shake_to_reset")
        val EQ_BANDS = stringPreferencesKey("eq_bands") // "0,0,0,0,0"
        val EQ_BALANCE = floatPreferencesKey("eq_balance")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val LAST_BOOK_ID = longPreferencesKey("last_book_id")
        val GEMINI_PROMPTS = booleanPreferencesKey("gemini_prompts")
    }

    val roots: Flow<Set<String>> = context.dataStore.data.map { it[Keys.ROOTS] ?: emptySet() }
    val theme: Flow<String> = context.dataStore.data.map { it[Keys.THEME] ?: "system" }
    val dynamicColor: Flow<Boolean> = context.dataStore.data.map { it[Keys.DYNAMIC_COLOR] ?: false }
    val defaultSpeed: Flow<Float> = context.dataStore.data.map { it[Keys.DEFAULT_SPEED] ?: 1.0f }
    val skipSilence: Flow<Boolean> = context.dataStore.data.map { it[Keys.SKIP_SILENCE] ?: false }
    val autoRewind: Flow<String> = context.dataStore.data.map { it[Keys.AUTO_REWIND] ?: "medium" }
    val volumeBoostDb: Flow<Int> = context.dataStore.data.map { it[Keys.VOLUME_BOOST_DB] ?: 0 }
    val sleepMinutes: Flow<Int> = context.dataStore.data.map { it[Keys.SLEEP_MINUTES] ?: 15 }
    val fadeOut: Flow<Boolean> = context.dataStore.data.map { it[Keys.FADE_OUT] ?: true }
    val shakeToReset: Flow<Boolean> = context.dataStore.data.map { it[Keys.SHAKE_TO_RESET] ?: false }
    val equalizerBands: Flow<List<Int>> = context.dataStore.data.map { prefs ->
        prefs[Keys.EQ_BANDS]?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 5 } ?: List(5) { 0 }
    }
    val equalizerBalance: Flow<Float> = context.dataStore.data.map { it[Keys.EQ_BALANCE] ?: 0f }
    val keepScreenOn: Flow<Boolean> = context.dataStore.data.map { it[Keys.KEEP_SCREEN_ON] ?: false }
    val lastBookId: Flow<Long> = context.dataStore.data.map { it[Keys.LAST_BOOK_ID] ?: 0L }

    suspend fun addRoot(uri: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.ROOTS] ?: emptySet()
            prefs[Keys.ROOTS] = current + uri
        }
    }

    suspend fun removeRoot(uri: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.ROOTS] ?: emptySet()
            prefs[Keys.ROOTS] = current - uri
        }
    }

    suspend fun setRoots(uris: Set<String>) {
        context.dataStore.edit { it[Keys.ROOTS] = uris }
    }

    suspend fun setTheme(value: String) = context.dataStore.edit { it[Keys.THEME] = value }
    suspend fun setDynamicColor(value: Boolean) = context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = value }
    suspend fun setDefaultSpeed(value: Float) = context.dataStore.edit { it[Keys.DEFAULT_SPEED] = value }
    suspend fun setSkipSilence(value: Boolean) = context.dataStore.edit { it[Keys.SKIP_SILENCE] = value }
    suspend fun setAutoRewind(value: String) = context.dataStore.edit { it[Keys.AUTO_REWIND] = value }
    suspend fun setVolumeBoostDb(value: Int) = context.dataStore.edit { it[Keys.VOLUME_BOOST_DB] = value }
    suspend fun setSleepMinutes(value: Int) = context.dataStore.edit { it[Keys.SLEEP_MINUTES] = value }
    suspend fun setFadeOut(value: Boolean) = context.dataStore.edit { it[Keys.FADE_OUT] = value }
    suspend fun setShakeToReset(value: Boolean) = context.dataStore.edit { it[Keys.SHAKE_TO_RESET] = value }
    suspend fun setEqualizerBands(values: List<Int>) = context.dataStore.edit { it[Keys.EQ_BANDS] = values.joinToString(",") }
    suspend fun setEqualizerBalance(value: Float) = context.dataStore.edit { it[Keys.EQ_BALANCE] = value }
    suspend fun setKeepScreenOn(value: Boolean) = context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = value }
    suspend fun setLastBookId(value: Long) = context.dataStore.edit { it[Keys.LAST_BOOK_ID] = value }
}

