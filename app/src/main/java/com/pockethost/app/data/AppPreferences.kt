package com.pockethost.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "pockethost_prefs")

class AppPreferences(private val context: Context) {

    companion object {
        private const val MAX_SAVED_FOLDERS = 5
        private val json = Json { ignoreUnknownKeys = true }
    }

    private object Keys {
        val MODE = stringPreferencesKey("server_mode")
        val SOURCE_MODE = stringPreferencesKey("source_mode")
        val PORT = intPreferencesKey("server_port")
        val TARGET_BACKEND_PORT = intPreferencesKey("target_backend_port")
        val SPA_FALLBACK = booleanPreferencesKey("spa_fallback")
        val ROOT_URI = stringPreferencesKey("root_uri")
        val ROOT_DISPLAY_NAME = stringPreferencesKey("root_display_name")
        val SAVED_FOLDERS = stringPreferencesKey("saved_folders_json")
        val TUNNEL_TOKEN = stringPreferencesKey("tunnel_token")
        val CUSTOM_DOMAIN_URL = stringPreferencesKey("custom_domain_url")
    }

    val configFlow: Flow<HostConfig> = context.dataStore.data.map { prefs ->
        val mode = prefs[Keys.MODE]?.let { name ->
            ServerMode.entries.firstOrNull { it.name == name }
        } ?: ServerMode.QUICK_TUNNEL

        val sourceMode = prefs[Keys.SOURCE_MODE]?.let { name ->
            SourceMode.entries.firstOrNull { it.name == name }
        } ?: SourceMode.STATIC_SITE

        val savedFolders = prefs[Keys.SAVED_FOLDERS]?.let { raw ->
            runCatching { json.decodeFromString<List<SavedFolder>>(raw) }.getOrNull()
        } ?: emptyList()

        HostConfig(
            mode = mode,
            sourceMode = sourceMode,
            port = (prefs[Keys.PORT] ?: 8080).coerceIn(1024, 65535),
            targetBackendPort = (prefs[Keys.TARGET_BACKEND_PORT] ?: 3000).coerceIn(1024, 65535),
            spaFallback = prefs[Keys.SPA_FALLBACK] ?: true,
            rootUri = prefs[Keys.ROOT_URI],
            rootDisplayName = prefs[Keys.ROOT_DISPLAY_NAME],
            savedFolders = savedFolders,
            tunnelToken = SecureTokenCipher.decrypt(prefs[Keys.TUNNEL_TOKEN] ?: ""),
            customDomainUrl = prefs[Keys.CUSTOM_DOMAIN_URL] ?: ""
        )
    }

    suspend fun getCurrentConfig(): HostConfig = configFlow.first()

    suspend fun setMode(mode: ServerMode) {
        context.dataStore.edit { it[Keys.MODE] = mode.name }
    }

    suspend fun setSourceMode(sourceMode: SourceMode) {
        context.dataStore.edit { it[Keys.SOURCE_MODE] = sourceMode.name }
    }

    suspend fun setPort(port: Int) {
        context.dataStore.edit { it[Keys.PORT] = port.coerceIn(1024, 65535) }
    }

    suspend fun setTargetBackendPort(port: Int) {
        context.dataStore.edit { it[Keys.TARGET_BACKEND_PORT] = port.coerceIn(1024, 65535) }
    }

    suspend fun setSpaFallback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPA_FALLBACK] = enabled }
    }

    suspend fun setTunnelToken(token: String) {
        val encrypted = SecureTokenCipher.encrypt(token)
        context.dataStore.edit { it[Keys.TUNNEL_TOKEN] = encrypted }
    }

    suspend fun setCustomDomainUrl(url: String) {
        context.dataStore.edit { it[Keys.CUSTOM_DOMAIN_URL] = url }
    }

    suspend fun setRootFolder(uri: String, displayName: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ROOT_URI] = uri
            prefs[Keys.ROOT_DISPLAY_NAME] = displayName

            val existing = prefs[Keys.SAVED_FOLDERS]?.let { raw ->
                runCatching { json.decodeFromString<List<SavedFolder>>(raw) }.getOrNull()
            } ?: emptyList()

            val updated = (listOf(SavedFolder(uri, displayName)) + existing.filterNot { it.uri == uri })
                .take(MAX_SAVED_FOLDERS)
            prefs[Keys.SAVED_FOLDERS] = json.encodeToString(updated)
        }
    }
}
