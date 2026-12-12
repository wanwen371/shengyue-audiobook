package com.shengyue.audiobook.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * 设置文件的 DataStore。
 *
 * [ReplaceFileCorruptionHandler] 不能省：preferences 文件写坏（进程在写盘中途被杀、磁盘满）
 * 时，DataStore 的默认行为是每次读取都抛 CorruptionException。而设置流被书库、设置页、
 * 播放服务同时收集，等于整个 App 每次启动都崩，用户除了清应用数据没有任何恢复手段。
 * 换成「用空设置覆盖」后至少能正常启动（设置回到默认值，书库重扫即可恢复）。
 */
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** Typed, observable application settings backed by DataStore. */
class SettingsRepository(private val context: Context) {

    /**
     * 读取失败（磁盘 IO 错误、文件被临时占用）时退化成默认值，而不是让整条 Flow 抛出。
     *
     * 两点必须守住：
     *  - 只吞 [IOException]。无差别 catch 会把解析类异常也当成「读取失败」，用户看到的就是
     *    「设置全丢了」却没有任何线索；CancellationException 更必须重抛，否则收集方的
     *    取消信号会被吞掉（docs/05「runCatching 比 try-catch 简洁」那条）。
     *  - 退化成空设置只影响这一次读取，DataStore 的 data 是冷流，下次收集会重新读盘。
     */
    private val data: Flow<Preferences> = context.dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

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

    /** 均衡器 5 段的取值范围，与播放页 Slider 的 -15..15 保持一致。 */
    private val eqRange = -15..15

    val roots: Flow<Set<String>> = data.map { it[Keys.ROOTS] ?: emptySet() }
    val theme: Flow<String> = data.map { it[Keys.THEME] ?: "system" }
    val dynamicColor: Flow<Boolean> = data.map { it[Keys.DYNAMIC_COLOR] ?: false }
    val defaultSpeed: Flow<Float> = data.map { it[Keys.DEFAULT_SPEED] ?: 1.0f }
    val skipSilence: Flow<Boolean> = data.map { it[Keys.SKIP_SILENCE] ?: false }
    val autoRewind: Flow<String> = data.map { it[Keys.AUTO_REWIND] ?: "medium" }
    val volumeBoostDb: Flow<Int> = data.map { it[Keys.VOLUME_BOOST_DB] ?: 0 }
    val sleepMinutes: Flow<Int> = data.map { it[Keys.SLEEP_MINUTES] ?: 15 }
    val fadeOut: Flow<Boolean> = data.map { it[Keys.FADE_OUT] ?: true }
    val shakeToReset: Flow<Boolean> = data.map { it[Keys.SHAKE_TO_RESET] ?: false }
    val equalizerBands: Flow<List<Int>> = data.map { prefs ->
        // 脏数据（"1,2,x"、长度不是 5、值越界）一律回落到默认值：
        // EqualizerManager 会把每个值 *100 后转成 Short 再交给 setBandLevel，
        // 越界值在部分设备上会抛 IllegalArgumentException，不能让它流到播放链路。
        val parsed = prefs[Keys.EQ_BANDS]
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.takeIf { it.size == 5 }
        parsed?.map { it.coerceIn(eqRange) } ?: List(5) { 0 }
    }
    val equalizerBalance: Flow<Float> = data.map { it[Keys.EQ_BALANCE] ?: 0f }
    val keepScreenOn: Flow<Boolean> = data.map { it[Keys.KEEP_SCREEN_ON] ?: false }
    val lastBookId: Flow<Long> = data.map { it[Keys.LAST_BOOK_ID] ?: 0L }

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

    suspend fun setEqualizerBands(values: List<Int>) = context.dataStore.edit {
        // 写入侧就规范化：保证落盘的永远是 5 个 ±15 的整数，
        // 这样读取侧不需要兼容任意长度/任意取值的列表。
        val normalized = (values + List(5) { 0 }).take(5).map { it.coerceIn(eqRange) }
        it[Keys.EQ_BANDS] = normalized.joinToString(",")
    }

    suspend fun setEqualizerBalance(value: Float) = context.dataStore.edit { it[Keys.EQ_BALANCE] = value }
    suspend fun setKeepScreenOn(value: Boolean) = context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = value }
    suspend fun setLastBookId(value: Long) = context.dataStore.edit { it[Keys.LAST_BOOK_ID] = value }
}
