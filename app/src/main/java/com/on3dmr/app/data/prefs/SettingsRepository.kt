package com.on3dmr.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "on3dmr_settings")

object SettingsKeys {
    val searchEngine = stringPreferencesKey("search_engine")
    val homepage = stringPreferencesKey("homepage")
    val desktopMode = booleanPreferencesKey("desktop_mode")
    val adBlock = booleanPreferencesKey("adblock")
    val incognitoDefault = booleanPreferencesKey("incognito_default")
    val clearOnExit = booleanPreferencesKey("clear_on_exit")
    val captureMedia = booleanPreferencesKey("capture_media")
    val maxConcurrent = intPreferencesKey("max_concurrent")
    val segments = intPreferencesKey("segments")
    val speedLimitKbps = intPreferencesKey("speed_limit_kbps")
    val wifiOnly = booleanPreferencesKey("wifi_only")
    val downloadSubdir = stringPreferencesKey("download_subdir")
    val notifications = booleanPreferencesKey("notifications")
    val theme = stringPreferencesKey("theme")
}

class SettingsRepository(private val context: Context) {

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            searchEngine = prefs[SettingsKeys.searchEngine]
                ?.let { name -> SearchEngine.entries.firstOrNull { it.name == name } }
                ?: SearchEngine.DUCKDUCKGO,
            homepage = prefs[SettingsKeys.homepage] ?: "https://duckduckgo.com/",
            desktopMode = prefs[SettingsKeys.desktopMode] ?: false,
            adBlock = prefs[SettingsKeys.adBlock] ?: true,
            incognitoDefault = prefs[SettingsKeys.incognitoDefault] ?: false,
            clearOnExit = prefs[SettingsKeys.clearOnExit] ?: false,
            captureMedia = prefs[SettingsKeys.captureMedia] ?: true,
            maxConcurrent = (prefs[SettingsKeys.maxConcurrent] ?: 3).coerceIn(1, 8),
            segments = (prefs[SettingsKeys.segments] ?: 8).coerceIn(1, 16),
            speedLimitKbps = (prefs[SettingsKeys.speedLimitKbps] ?: 0).coerceAtLeast(0),
            wifiOnly = prefs[SettingsKeys.wifiOnly] ?: false,
            downloadSubdir = prefs[SettingsKeys.downloadSubdir] ?: "",
            notifications = prefs[SettingsKeys.notifications] ?: true,
            theme = prefs[SettingsKeys.theme]
                ?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
                ?: ThemeMode.SYSTEM
        )
    }

    suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        context.settingsDataStore.edit { it[key] = value }
    }
}
