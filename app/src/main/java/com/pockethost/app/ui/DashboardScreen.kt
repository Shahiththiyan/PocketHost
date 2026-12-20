package com.pockethost.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pockethost.app.data.LogEntry
import com.pockethost.app.data.SavedFolder
import com.pockethost.app.data.ServerMode
import com.pockethost.app.data.SourceMode
import com.pockethost.app.ui.components.LiveLogConsole
import com.pockethost.app.ui.components.LiveUrlQrCard
import com.pockethost.app.ui.components.ModeSelectorCard
import com.pockethost.app.ui.components.StatusHeaderCard
import com.pockethost.app.ui.theme.SkyAccent
import com.pockethost.app.ui.theme.SlateBg
import com.pockethost.app.ui.theme.SlateCard
import com.pockethost.app.ui.theme.TextPrimary
import com.pockethost.app.ui.theme.TextSecondary
import com.pockethost.app.ui.theme.WarnAmber
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    uiState: DashboardUiState,
    logs: List<LogEntry>,
    isBatteryOptimized: Boolean,
    onRequestBatteryExemption: () -> Unit,
    onModeSelected: (ServerMode) -> Unit,
    onSourceModeSelected: (SourceMode) -> Unit,
    onPortChanged: (Int) -> Unit,
    onTargetBackendPortChanged: (Int) -> Unit,
    onSpaFallbackChanged: (Boolean) -> Unit,
    onTunnelTokenChanged: (String) -> Unit,
    onCustomDomainUrlChanged: (String) -> Unit,
    onSecureScreenChanged: (Boolean) -> Unit,
    onPickFolderClick: () -> Unit,
    onSelectSavedFolder: (SavedFolder) -> Unit,
    onToggleServer: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onClearLogs: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var showHelpDialog by remember { mutableStateOf(false) }

    if (showHelpDialog) {
        QuickHelpDialog(onDismiss = { showHelpDialog = false })
    }

    Scaffold(
        containerColor = SlateBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = SkyAccent,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "PocketHost",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "Turn your phone into a web server",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showHelpDialog = true }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = "Quick guide & help",
                            tint = SkyAccent
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SlateBg,
                    titleContentColor = TextPrimary
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (isBatteryOptimized) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SlateCard,
                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatteryAlert,
                            contentDescription = null,
                            tint = WarnAmber,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Disable battery optimization for 24/7 uptime",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onRequestBatteryExemption) {
                            Text("Allow", color = SkyAccent)
                        }
                    }
                }
            }

            StatusHeaderCard(
                config = uiState.config,
                runtime = uiState.runtime,
                onToggleServer = onToggleServer
            )

            LiveUrlQrCard(
                runtime = uiState.runtime,
                onCopyUrl = { url ->
                    onCopyUrl(url)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Copied: $url")
                    }
                },
                onOpenUrl = onOpenUrl
            )

            ModeSelectorCard(
                config = uiState.config,
                isLocked = uiState.runtime.status.isActive,
                onModeSelected = onModeSelected,
                onSourceModeSelected = onSourceModeSelected,
                onPortChanged = onPortChanged,
                onTargetBackendPortChanged = onTargetBackendPortChanged,
                onSpaFallbackChanged = onSpaFallbackChanged,
                onTunnelTokenChanged = onTunnelTokenChanged,
                onCustomDomainUrlChanged = onCustomDomainUrlChanged,
                onSecureScreenChanged = onSecureScreenChanged,
                onPickFolderClick = onPickFolderClick,
                onSelectSavedFolder = onSelectSavedFolder
            )

            LiveLogConsole(
                logs = logs,
                onClearLogs = onClearLogs
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun QuickHelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = "How to Use PocketHost",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HelpItem(
                    heading = "1. Host a Website Folder",
                    body = "Choose \"Website Folder\", tap Pick Folder, select any folder with index.html, then tap Start."
                )
                HelpItem(
                    heading = "2. Host a Termux Backend",
                    body = "Start Node.js, Python, or PHP in Termux (e.g. port 3000), choose \"Backend / Termux\", pick that port, and tap Start."
                )
                HelpItem(
                    heading = "3. Free Public Link vs Custom Domain",
                    body = "\"Free Public Link\" gives an instant https:// link with no sign-up. Use \"Custom Domain\" with a Cloudflare Zero Trust token to host on your own domain."
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Got it", color = SkyAccent, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun HelpItem(heading: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = heading,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}
