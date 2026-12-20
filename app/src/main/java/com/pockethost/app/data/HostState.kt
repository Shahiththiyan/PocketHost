package com.pockethost.app.data

import kotlinx.serialization.Serializable

enum class ServerMode(val label: String) {
    LOCAL_ONLY("Wi-Fi Only"),
    QUICK_TUNNEL("Free Public Link"),
    CUSTOM_DOMAIN("Custom Domain")
}

enum class SourceMode(val label: String) {
    STATIC_SITE("Website Folder"),
    PORT_FORWARD("Backend / Termux")
}

@Serializable
data class SavedFolder(
    val uri: String,
    val name: String
)

enum class ServiceStatus(val label: String) {
    STOPPED("Offline"),
    STARTING("Starting..."),
    RUNNING_LOCAL("Live on Wi-Fi"),
    CONNECTING_TUNNEL("Connecting..."),
    LIVE_HTTPS("Live Online"),
    RECONNECTING("Reconnecting..."),
    ERROR("Needs Attention");

    val isActive: Boolean
        get() = this != STOPPED && this != ERROR
}

enum class LogCategory(val tag: String) {
    HTTP("HTTP"),
    TUNNEL("TUNNEL"),
    SYSTEM("SYS"),
    ERROR("ERR")
}

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val category: LogCategory,
    val message: String
)

data class HostConfig(
    val mode: ServerMode = ServerMode.QUICK_TUNNEL,
    val sourceMode: SourceMode = SourceMode.STATIC_SITE,
    val port: Int = 8080,
    val targetBackendPort: Int = 3000,
    val spaFallback: Boolean = true,
    val rootUri: String? = null,
    val rootDisplayName: String? = null,
    val savedFolders: List<SavedFolder> = emptyList(),
    val tunnelToken: String = "",
    val customDomainUrl: String = ""
)

data class HostRuntimeState(
    val status: ServiceStatus = ServiceStatus.STOPPED,
    val activeMode: ServerMode = ServerMode.QUICK_TUNNEL,
    val activeSourceMode: SourceMode = SourceMode.STATIC_SITE,
    val localUrl: String? = null,
    val lanUrl: String? = null,
    val publicUrl: String? = null,
    val statusDetail: String = "Ready to start",
    val requestCount: Long = 0L,
    val cloudflaredBinaryReady: Boolean = false
)
