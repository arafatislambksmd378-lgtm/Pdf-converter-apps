package com.arena.pdfcreator.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("pdf_creator_settings")

data class AppSettings(
    val language: String = "en",
    val defaultPageSize: String = "A4",
    val defaultDpi: Int = 150,
    val defaultMarginMm: Int = 0,
    val theme: AppTheme = AppTheme.SYSTEM,
    val keepHistory: Boolean = true,
    val originalQualityByDefault: Boolean = true,
    val lastOutputFolder: String? = null
)

enum class AppTheme { LIGHT, DARK, SYSTEM }

class SettingsRepository(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val PAGE_SIZE = stringPreferencesKey("page_size")
        val DPI = intPreferencesKey("dpi")
        val MARGIN = intPreferencesKey("margin")
        val THEME = stringPreferencesKey("theme")
        val KEEP_HISTORY = booleanPreferencesKey("keep_history")
        val ORIGINAL_QUALITY = booleanPreferencesKey("original_quality")
        val LAST_FOLDER = stringPreferencesKey("last_folder")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            language = prefs[Keys.LANGUAGE] ?: "en",
            defaultPageSize = prefs[Keys.PAGE_SIZE] ?: "A4",
            defaultDpi = prefs[Keys.DPI] ?: 150,
            defaultMarginMm = prefs[Keys.MARGIN] ?: 0,
            theme = runCatching { AppTheme.valueOf(prefs[Keys.THEME] ?: "SYSTEM") }.getOrDefault(AppTheme.SYSTEM),
            keepHistory = prefs[Keys.KEEP_HISTORY] ?: true,
            originalQualityByDefault = prefs[Keys.ORIGINAL_QUALITY] ?: true,
            lastOutputFolder = prefs[Keys.LAST_FOLDER]
        )
    }

    suspend fun setLanguage(code: String) = edit { it[Keys.LANGUAGE] = code }
    suspend fun setPageSize(label: String) = edit { it[Keys.PAGE_SIZE] = label }
    suspend fun setDpi(dpi: Int) = edit { it[Keys.DPI] = dpi }
    suspend fun setMargin(mm: Int) = edit { it[Keys.MARGIN] = mm }
    suspend fun setTheme(theme: AppTheme) = edit { it[Keys.THEME] = theme.name }
    suspend fun setKeepHistory(keep: Boolean) = edit { it[Keys.KEEP_HISTORY] = keep }
    suspend fun setOriginalQualityEnabled(enabled: Boolean) = edit { it[Keys.ORIGINAL_QUALITY] = enabled }
    suspend fun setLastOutputFolder(uri: String?) = edit {
        if (uri == null) it.remove(Keys.LAST_FOLDER) else it[Keys.LAST_FOLDER] = uri
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }
}
