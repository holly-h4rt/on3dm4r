package com.on3dmr.app.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.on3dmr.app.data.prefs.AppSettings
import com.on3dmr.app.data.prefs.SearchEngine
import com.on3dmr.app.data.prefs.SettingsKeys
import com.on3dmr.app.data.prefs.SettingsRepository
import com.on3dmr.app.data.prefs.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {

    val settings: StateFlow<AppSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    fun setSearchEngine(value: SearchEngine) = viewModelScope.launch {
        repository.put(SettingsKeys.searchEngine, value.name)
    }

    fun setHomepage(value: String) = viewModelScope.launch {
        repository.put(SettingsKeys.homepage, value)
    }

    fun setDesktopMode(value: Boolean) = viewModelScope.launch {
        repository.put(SettingsKeys.desktopMode, value)
    }

    fun setAdBlock(value: Boolean) = viewModelScope.launch {
        repository.put(SettingsKeys.adBlock, value)
    }

    fun setIncognitoDefault(value: Boolean) = viewModelScope.launch {
        repository.put(SettingsKeys.incognitoDefault, value)
    }

    fun setClearOnExit(value: Boolean) = viewModelScope.launch {
        repository.put(SettingsKeys.clearOnExit, value)
    }

    fun setCaptureMedia(value: Boolean) = viewModelScope.launch {
        repository.put(SettingsKeys.captureMedia, value)
    }

    fun setMaxConcurrent(value: Int) = viewModelScope.launch {
        repository.put(SettingsKeys.maxConcurrent, value)
    }

    fun setSegments(value: Int) = viewModelScope.launch {
        repository.put(SettingsKeys.segments, value)
    }

    fun setSpeedLimit(value: Int) = viewModelScope.launch {
        repository.put(SettingsKeys.speedLimitKbps, value)
    }

    fun setWifiOnly(value: Boolean) = viewModelScope.launch {
        repository.put(SettingsKeys.wifiOnly, value)
    }

    fun setDownloadSubdir(value: String) = viewModelScope.launch {
        repository.put(SettingsKeys.downloadSubdir, value.trim())
    }

    fun setNotifications(value: Boolean) = viewModelScope.launch {
        repository.put(SettingsKeys.notifications, value)
    }

    fun setTheme(value: ThemeMode) = viewModelScope.launch {
        repository.put(SettingsKeys.theme, value.name)
    }
}
