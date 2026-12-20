package com.pockethost.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethost.app.ui.DashboardScreen
import com.pockethost.app.ui.DashboardViewModel
import com.pockethost.app.ui.theme.PocketHostTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DashboardViewModel by viewModels()
    private var isBatteryOptimized by mutableStateOf(false)

    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.onFolderSelected(treeUri)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Start server regardless; notification is helpful but server works either way
        viewModel.startServer()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshSystemStatus()

        setContent {
            PocketHostTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val logs by viewModel.logs.collectAsStateWithLifecycle()

                DashboardScreen(
                    uiState = uiState,
                    logs = logs,
                    isBatteryOptimized = isBatteryOptimized,
                    onRequestBatteryExemption = ::requestIgnoreBatteryOptimizations,
                    onModeSelected = viewModel::setMode,
                    onSourceModeSelected = viewModel::setSourceMode,
                    onPortChanged = viewModel::setPort,
                    onTargetBackendPortChanged = viewModel::setTargetBackendPort,
                    onSpaFallbackChanged = viewModel::setSpaFallback,
                    onTunnelTokenChanged = viewModel::setTunnelToken,
                    onCustomDomainUrlChanged = viewModel::setCustomDomainUrl,
                    onSecureScreenChanged = ::setSecureScreenEnabled,
                    onPickFolderClick = { folderPickerLauncher.launch(null) },
                    onSelectSavedFolder = viewModel::selectSavedFolder,
                    onToggleServer = {
                        if (uiState.runtime.status.isActive) {
                            viewModel.stopServer()
                        } else {
                            startWithNotificationPermissionCheck()
                        }
                    },
                    onCopyUrl = ::copyToClipboard,
                    onOpenUrl = ::openInBrowser,
                    onClearLogs = viewModel::clearLogs
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshSystemStatus()
    }

    private fun refreshSystemStatus() {
        viewModel.refreshBinaryStatus()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        isBatteryOptimized = !pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun startWithNotificationPermissionCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        viewModel.startServer()
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        runCatching {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("PocketHost URL", text))
    }

    private fun setSecureScreenEnabled(secure: Boolean) {
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun openInBrowser(url: String) {
        runCatching {
            val uri = Uri.parse(url.trim())
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.trim().orEmpty()
            if ((scheme == "https" || scheme == "http") && host.isNotEmpty()) {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            }
        }
    }
}
