package com.pockethost.app.ui

import android.app.Application
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pockethost.app.PocketHostApp
import com.pockethost.app.data.HostConfig
import com.pockethost.app.data.HostRuntimeState
import com.pockethost.app.data.LogCategory
import com.pockethost.app.data.LogEntry
import com.pockethost.app.data.SavedFolder
import com.pockethost.app.data.ServerMode
import com.pockethost.app.data.SourceMode
import com.pockethost.app.service.HostForegroundService
import com.pockethost.app.tunnel.CloudflaredManager
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
    val config: HostConfig = HostConfig(),
    val runtime: HostRuntimeState = HostRuntimeState()
)

class DashboardViewModel(application: Application) : AndroidViewModel(application) {

    private val app: PocketHostApp = application as PocketHostApp
    private val preferences = app.preferences
    private val repository = app.repository

    // Keep logs in a separate StateFlow so streaming log lines don't recompose header/QR/config cards
    val logs: StateFlow<List<LogEntry>> = repository.logs

    val uiState: StateFlow<DashboardUiState> = combine(
        preferences.configFlow,
        repository.runtimeState
    ) { config, runtime ->
        DashboardUiState(
            config = config,
            runtime = runtime
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DashboardUiState(
            runtime = repository.runtimeState.value
        )
    )

    fun refreshBinaryStatus() {
        val ready = CloudflaredManager.isBinaryAvailable(app)
        repository.updateState { it.copy(cloudflaredBinaryReady = ready) }
    }

    fun setMode(mode: ServerMode) {
        viewModelScope.launch {
            preferences.setMode(mode)
        }
    }

    fun setSourceMode(sourceMode: SourceMode) {
        viewModelScope.launch {
            preferences.setSourceMode(sourceMode)
        }
    }

    fun setPort(port: Int) {
        viewModelScope.launch {
            preferences.setPort(port)
        }
    }

    fun setTargetBackendPort(port: Int) {
        viewModelScope.launch {
            preferences.setTargetBackendPort(port)
        }
    }

    fun setSpaFallback(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setSpaFallback(enabled)
        }
    }

    fun setTunnelToken(token: String) {
        viewModelScope.launch {
            preferences.setTunnelToken(token)
        }
    }

    fun setCustomDomainUrl(url: String) {
        viewModelScope.launch {
            preferences.setCustomDomainUrl(url)
        }
    }

    fun selectSavedFolder(folder: SavedFolder) {
        viewModelScope.launch {
            preferences.setRootFolder(folder.uri, folder.name)
            repository.log(LogCategory.SYSTEM, "Switched web root to: ${folder.name}")
        }
    }

    fun onFolderSelected(treeUri: Uri) {
        val docName = DocumentFile.fromTreeUri(app, treeUri)?.name
            ?: treeUri.lastPathSegment
            ?: "Selected Folder"

        viewModelScope.launch {
            preferences.setRootFolder(treeUri.toString(), docName)
            repository.log(LogCategory.SYSTEM, "Web root selected: $docName")
        }
    }

    fun startServer() {
        HostForegroundService.start(app)
    }

    fun stopServer() {
        HostForegroundService.stop(app)
    }

    fun clearLogs() {
        repository.clearLogs()
    }
}
