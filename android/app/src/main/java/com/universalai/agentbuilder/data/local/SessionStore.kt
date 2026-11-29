package com.universalai.agentbuilder.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.sessionDataStore by preferencesDataStore(name = "universal_ai_session")

private val KEY_TOKEN = stringPreferencesKey("session_token")
private val KEY_CSRF = stringPreferencesKey("csrf_token")
private val KEY_USER_NAME = stringPreferencesKey("user_name")

/**
 * Session token for the Phase-1 backend (uai_session). Phase 1 stores it in DataStore;
 * Phase 2 swaps this for EncryptedSharedPreferences-backed secure storage with Firebase Auth.
 */
class SessionStore(private val context: Context) {
    val tokenFlow: Flow<String?> = context.sessionDataStore.data.map { it[KEY_TOKEN] }
    val userNameFlow: Flow<String?> = context.sessionDataStore.data.map { it[KEY_USER_NAME] }

    suspend fun token(): String? = tokenFlow.first()

    suspend fun save(token: String, csrf: String?, userName: String?) {
        context.sessionDataStore.edit { prefs ->
            prefs[KEY_TOKEN] = token
            if (csrf != null) prefs[KEY_CSRF] = csrf
            if (userName != null) prefs[KEY_USER_NAME] = userName
        }
    }

    suspend fun clear() {
        context.sessionDataStore.edit { it.clear() }
    }
}
