package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.FloatingMicMode
import com.example.core.model.PerformanceProfile
import com.example.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.voxDataStore: DataStore<Preferences> by preferencesDataStore(name = "voxbridge_settings")

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val performanceProfile: PerformanceProfile = PerformanceProfile.LOW_LATENCY,
    val selectedInputLanguages: List<String> = listOf("en", "hi", "bn"),
    val fixedTargetLanguage: String = "zh",
    val enableTranslation: Boolean = true,
    val enableTinyParFormatting: Boolean = true,
    val saveLocalHistory: Boolean = false,
    val autoInsertViaIme: Boolean = true,
    val floatingMicMode: FloatingMicMode = FloatingMicMode.PREVIEW_COPY,
    val floatingPillCompact: Boolean = false,
    val floatingPillOpacity: Float = 0.96f,
    val favoriteToolIds: Set<String> = setOf("voice_workspace", "model_manager")
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PERF_PROFILE = stringPreferencesKey("perf_profile")
        val INPUT_LANGS = stringPreferencesKey("input_langs")
        val TARGET_LANG = stringPreferencesKey("target_lang")
        val ENABLE_TRANSLATION = booleanPreferencesKey("enable_translation")
        val ENABLE_TINYPAR = booleanPreferencesKey("enable_tinypar")
        val SAVE_HISTORY = booleanPreferencesKey("save_local_history")
        val AUTO_INSERT_IME = booleanPreferencesKey("auto_insert_ime")
        val FLOATING_MODE = stringPreferencesKey("floating_mic_mode")
        val PILL_COMPACT = booleanPreferencesKey("pill_compact")
        val PILL_OPACITY = floatPreferencesKey("pill_opacity")
        val FAVORITES = stringPreferencesKey("favorite_tools")
    }

    val settings: Flow<UserSettings> = context.voxDataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            performanceProfile = prefs[Keys.PERF_PROFILE]
                ?.let { runCatching { PerformanceProfile.valueOf(it) }.getOrNull() }
                ?: PerformanceProfile.LOW_LATENCY,
            selectedInputLanguages = prefs[Keys.INPUT_LANGS]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.ifEmpty { listOf("en") }
                ?: listOf("en", "hi", "bn"),
            fixedTargetLanguage = prefs[Keys.TARGET_LANG] ?: "zh",
            enableTranslation = prefs[Keys.ENABLE_TRANSLATION] ?: true,
            enableTinyParFormatting = prefs[Keys.ENABLE_TINYPAR] ?: true,
            saveLocalHistory = prefs[Keys.SAVE_HISTORY] ?: false,
            autoInsertViaIme = prefs[Keys.AUTO_INSERT_IME] ?: true,
            floatingMicMode = prefs[Keys.FLOATING_MODE]
                ?.let { runCatching { FloatingMicMode.valueOf(it) }.getOrNull() }
                ?: FloatingMicMode.PREVIEW_COPY,
            floatingPillCompact = prefs[Keys.PILL_COMPACT] ?: false,
            floatingPillOpacity = prefs[Keys.PILL_OPACITY] ?: 0.96f,
            favoriteToolIds = prefs[Keys.FAVORITES]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                ?: setOf("voice_workspace", "model_manager")
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.voxDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setPerformanceProfile(profile: PerformanceProfile) {
        context.voxDataStore.edit { it[Keys.PERF_PROFILE] = profile.name }
    }

    suspend fun toggleInputLanguage(code: String) {
        context.voxDataStore.edit { prefs ->
            val current = prefs[Keys.INPUT_LANGS]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toMutableList()
                ?: mutableListOf("en", "hi", "bn")
            if (current.contains(code)) {
                if (current.size > 1) current.remove(code)
            } else {
                current.add(code)
            }
            prefs[Keys.INPUT_LANGS] = current.joinToString(",")
        }
    }

    suspend fun setInputLanguages(codes: List<String>) {
        val cleaned = codes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return
        context.voxDataStore.edit { it[Keys.INPUT_LANGS] = cleaned.joinToString(",") }
    }

    suspend fun setFixedTargetLanguage(code: String) {
        context.voxDataStore.edit { it[Keys.TARGET_LANG] = code }
    }

    suspend fun setEnableTranslation(enabled: Boolean) {
        context.voxDataStore.edit { it[Keys.ENABLE_TRANSLATION] = enabled }
    }

    suspend fun setEnableTinyPar(enabled: Boolean) {
        context.voxDataStore.edit { it[Keys.ENABLE_TINYPAR] = enabled }
    }

    suspend fun setSaveLocalHistory(enabled: Boolean) {
        context.voxDataStore.edit { it[Keys.SAVE_HISTORY] = enabled }
    }

    suspend fun setAutoInsertViaIme(enabled: Boolean) {
        context.voxDataStore.edit { it[Keys.AUTO_INSERT_IME] = enabled }
    }

    suspend fun setFloatingMicMode(mode: FloatingMicMode) {
        context.voxDataStore.edit {
            it[Keys.FLOATING_MODE] = mode.name
            it[Keys.AUTO_INSERT_IME] = (mode == FloatingMicMode.DIRECT_IME)
        }
    }

    suspend fun setFloatingPillCompact(compact: Boolean) {
        context.voxDataStore.edit { it[Keys.PILL_COMPACT] = compact }
    }

    suspend fun setFloatingPillOpacity(opacity: Float) {
        context.voxDataStore.edit { it[Keys.PILL_OPACITY] = opacity.coerceIn(0.6f, 1.0f) }
    }

    suspend fun toggleFavoriteTool(toolId: String) {
        context.voxDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITES]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toMutableSet()
                ?: mutableSetOf("voice_workspace", "model_manager")
            if (!current.add(toolId)) current.remove(toolId)
            prefs[Keys.FAVORITES] = current.joinToString(",")
        }
    }
}
