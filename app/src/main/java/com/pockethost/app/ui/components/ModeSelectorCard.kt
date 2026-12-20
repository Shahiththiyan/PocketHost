package com.pockethost.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockethost.app.data.HostConfig
import com.pockethost.app.data.SavedFolder
import com.pockethost.app.data.ServerMode
import com.pockethost.app.data.SourceMode
import com.pockethost.app.tunnel.TunnelTokenParser
import com.pockethost.app.ui.theme.LiveGreen
import com.pockethost.app.ui.theme.SkyAccent
import com.pockethost.app.ui.theme.SlateCard
import com.pockethost.app.ui.theme.SlateCardBorder
import com.pockethost.app.ui.theme.SlateSurfaceVariant
import com.pockethost.app.ui.theme.TextPrimary
import com.pockethost.app.ui.theme.TextSecondary

private val BACKEND_PORT_PRESETS = listOf(
    3000 to "3000 · Node.js",
    5000 to "5000 · Flask",
    8000 to "8000 · Python",
    8080 to "8080 · PHP"
)

@Composable
fun ModeSelectorCard(
    config: HostConfig,
    isLocked: Boolean,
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
    modifier: Modifier = Modifier
) {
    var portInput by remember { mutableStateOf(config.port.toString()) }
    var backendPortInput by remember { mutableStateOf(config.targetBackendPort.toString()) }
    var tokenInput by remember { mutableStateOf(config.tunnelToken) }
    var customDomainInput by remember { mutableStateOf(config.customDomainUrl) }
    var showToken by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }

    val effectiveMode = if (config.sourceMode == SourceMode.PORT_FORWARD) {
        if (config.mode == ServerMode.CUSTOM_DOMAIN) ServerMode.CUSTOM_DOMAIN else ServerMode.QUICK_TUNNEL
    } else {
        config.mode
    }

    val tokenVisibleOnScreen = showToken && effectiveMode == ServerMode.CUSTOM_DOMAIN
    DisposableEffect(tokenVisibleOnScreen) {
        onSecureScreenChanged(tokenVisibleOnScreen)
        onDispose {
            onSecureScreenChanged(false)
        }
    }

    // Sync from DataStore on initial load / external updates without clobbering active typing
    LaunchedEffect(config.port) {
        if (portInput.toIntOrNull() != config.port) {
            portInput = config.port.toString()
        }
    }
    LaunchedEffect(config.targetBackendPort) {
        if (backendPortInput.toIntOrNull() != config.targetBackendPort) {
            backendPortInput = config.targetBackendPort.toString()
        }
    }
    LaunchedEffect(config.tunnelToken) {
        if (tokenInput != config.tunnelToken && (tokenInput.isEmpty() || isLocked)) {
            tokenInput = config.tunnelToken
        }
    }
    LaunchedEffect(config.customDomainUrl) {
        if (customDomainInput != config.customDomainUrl && (customDomainInput.isEmpty() || isLocked)) {
            customDomainInput = config.customDomainUrl
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SlateCard),
        border = BorderStroke(1.dp, SlateCardBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Quick Setup",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                if (isLocked) {
                    Text(
                        text = "Stop server to change",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // STEP 1: What to Host
            StepHeading(
                step = "Step 1",
                title = "What do you want to host?",
                hint = if (config.sourceMode == SourceMode.STATIC_SITE) {
                    "Pick any folder on your phone that has an index.html file."
                } else {
                    "Expose a Node.js, Python, or PHP server already running in Termux."
                }
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SourceMode.entries.forEach { source ->
                    val selected = config.sourceMode == source
                    FilterChip(
                        selected = selected,
                        onClick = { if (!isLocked) onSourceModeSelected(source) },
                        enabled = !isLocked,
                        modifier = Modifier.weight(1f),
                        label = {
                            Text(
                                text = source.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SkyAccent.copy(alpha = 0.2f),
                            selectedLabelColor = SkyAccent,
                            containerColor = SlateSurfaceVariant,
                            labelColor = TextSecondary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = SlateCardBorder)
            Spacer(modifier = Modifier.height(14.dp))

            // STEP 2: Folder or Backend Port
            if (config.sourceMode == SourceMode.STATIC_SITE) {
                StepHeading(
                    step = "Step 2",
                    title = "Choose your website folder",
                    hint = "Select the folder containing your website's index.html file."
                )
                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SlateSurfaceVariant,
                    border = BorderStroke(1.dp, SlateCardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = config.rootDisplayName ?: "No folder chosen yet",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (config.rootDisplayName != null) TextPrimary else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (config.rootUri != null) {
                                    "Folder ready to host"
                                } else {
                                    "Tap Pick Folder to browse your phone"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (config.rootUri != null) LiveGreen else TextSecondary,
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = onPickFolderClick,
                            enabled = !isLocked,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick Folder")
                        }
                    }
                }

                if (config.savedFolders.size > 1) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Recent folders (1-tap switch)",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        config.savedFolders.forEach { folder ->
                            val isCurrent = folder.uri == config.rootUri
                            FilterChip(
                                selected = isCurrent,
                                onClick = { if (!isLocked && !isCurrent) onSelectSavedFolder(folder) },
                                enabled = !isLocked,
                                label = {
                                    Text(
                                        text = folder.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SkyAccent.copy(alpha = 0.2f),
                                    selectedLabelColor = SkyAccent,
                                    containerColor = SlateSurfaceVariant,
                                    labelColor = TextSecondary
                                )
                            )
                        }
                    }
                }
            } else {
                StepHeading(
                    step = "Step 2",
                    title = "Pick your Termux server port",
                    hint = "Tap a preset below or enter the port number your Termux app uses."
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BACKEND_PORT_PRESETS.forEach { (presetPort, label) ->
                        FilterChip(
                            selected = config.targetBackendPort == presetPort,
                            onClick = {
                                if (!isLocked) {
                                    backendPortInput = presetPort.toString()
                                    onTargetBackendPortChanged(presetPort)
                                }
                            },
                            enabled = !isLocked,
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SkyAccent.copy(alpha = 0.2f),
                                selectedLabelColor = SkyAccent,
                                containerColor = SlateSurfaceVariant,
                                labelColor = TextSecondary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = backendPortInput,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(5)
                        backendPortInput = digits
                        val parsed = digits.toIntOrNull()
                        if (parsed != null && parsed in 1024..65535) {
                            onTargetBackendPortChanged(parsed)
                        }
                    },
                    enabled = !isLocked,
                    label = { Text("Server Port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = {
                        val parsed = backendPortInput.toIntOrNull()
                        val text = if (parsed == null || parsed !in 1024..65535) {
                            "Enter a port number between 1024 and 65535"
                        } else {
                            "Tip: Start your server in Termux on port $parsed first"
                        }
                        Text(text)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = SlateCardBorder)
            Spacer(modifier = Modifier.height(14.dp))

            // STEP 3: Link Type
            val availableModes = if (config.sourceMode == SourceMode.STATIC_SITE) {
                listOf(ServerMode.QUICK_TUNNEL, ServerMode.LOCAL_ONLY, ServerMode.CUSTOM_DOMAIN)
            } else {
                listOf(ServerMode.QUICK_TUNNEL, ServerMode.CUSTOM_DOMAIN)
            }
            val modeHint = when (effectiveMode) {
                ServerMode.QUICK_TUNNEL ->
                    "Easiest option: gets a free public https:// link anyone can open — no account needed."
                ServerMode.LOCAL_ONLY ->
                    "Private mode: only devices on your same Wi-Fi router can open your site."
                ServerMode.CUSTOM_DOMAIN ->
                    "Connect your own permanent domain (like mysite.com) using a free Cloudflare Tunnel token."
            }

            StepHeading(
                step = "Step 3",
                title = "How should people open it?",
                hint = modeHint
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availableModes.forEach { mode ->
                    val selected = effectiveMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { if (!isLocked) onModeSelected(mode) },
                        enabled = !isLocked,
                        label = {
                            Text(
                                text = mode.label,
                                maxLines = 1,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SkyAccent.copy(alpha = 0.2f),
                            selectedLabelColor = SkyAccent,
                            containerColor = SlateSurfaceVariant,
                            labelColor = TextSecondary
                        )
                    )
                }
            }

            if (effectiveMode == ServerMode.CUSTOM_DOMAIN) {
                Spacer(modifier = Modifier.height(12.dp))
                val originPort = if (config.sourceMode == SourceMode.PORT_FORWARD) {
                    config.targetBackendPort
                } else {
                    config.port
                }
                CustomDomainConfigSection(
                    tokenInput = tokenInput,
                    onTokenChange = { raw ->
                        tokenInput = raw
                        onTunnelTokenChanged(raw)
                    },
                    showToken = showToken,
                    onToggleShowToken = { showToken = !showToken },
                    customDomainInput = customDomainInput,
                    onCustomDomainChange = { raw ->
                        customDomainInput = raw
                        onCustomDomainUrlChanged(raw)
                    },
                    originPort = originPort,
                    isLocked = isLocked
                )
            }

            // Collapsible Advanced Settings (Static Website mode only)
            if (config.sourceMode == SourceMode.STATIC_SITE) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = SlateCardBorder)
                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Advanced Settings",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = TextSecondary
                        )
                        Text(
                            text = "Port ${config.port} • React/Vue routing ${if (config.spaFallback) "ON" else "OFF"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary.copy(alpha = 0.8f)
                        )
                    }
                    Icon(
                        imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (showAdvanced) "Hide advanced settings" else "Show advanced settings",
                        tint = TextSecondary
                    )
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(modifier = Modifier.padding(top = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Modern Web App Mode (React / Vue)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Prevents 404 errors when refreshing sub-pages",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = config.spaFallback,
                                onCheckedChange = onSpaFallbackChanged,
                                enabled = !isLocked
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(5)
                                portInput = digits
                                val parsed = digits.toIntOrNull()
                                if (parsed != null && parsed in 1024..65535) {
                                    onPortChanged(parsed)
                                }
                            },
                            enabled = !isLocked,
                            label = { Text("Local Port (default 8080)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            supportingText = {
                                val parsed = portInput.toIntOrNull()
                                val text = if (parsed == null || parsed !in 1024..65535) {
                                    "Enter a port between 1024 and 65535"
                                } else {
                                    "Leave as 8080 unless another app uses this port"
                                }
                                Text(text)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepHeading(
    step: String,
    title: String,
    hint: String
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = SkyAccent.copy(alpha = 0.16f)
            ) {
                Text(
                    text = step,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = SkyAccent,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}

@Composable
private fun CustomDomainConfigSection(
    tokenInput: String,
    onTokenChange: (String) -> Unit,
    showToken: Boolean,
    onToggleShowToken: () -> Unit,
    customDomainInput: String,
    onCustomDomainChange: (String) -> Unit,
    originPort: Int,
    isLocked: Boolean
) {
    val isTokenValid = TunnelTokenParser.isValidToken(tokenInput)
    val normalizedDomain = TunnelTokenParser.normalizeCustomDomainUrl(customDomainInput)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SlateSurfaceVariant,
            border = BorderStroke(1.dp, SlateCardBorder)
        ) {
            Text(
                text = "How to connect your domain (3 quick steps):\n" +
                    "1. Open one.dash.cloudflare.com → Networks → Tunnels → Create a tunnel.\n" +
                    "2. Copy the token (or full command) and paste it below.\n" +
                    "3. In Public Hostname, set Service to HTTP → 127.0.0.1:$originPort.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(12.dp)
            )
        }

        OutlinedTextField(
            value = tokenInput,
            onValueChange = onTokenChange,
            enabled = !isLocked,
            label = { Text("Cloudflare Tunnel Token") },
            placeholder = { Text("Paste token here...") },
            singleLine = true,
            visualTransformation = if (showToken) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(onClick = onToggleShowToken) {
                    Icon(
                        imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showToken) "Hide token" else "Show token",
                        tint = TextSecondary
                    )
                }
            },
            supportingText = {
                val (msg, color) = when {
                    tokenInput.isBlank() ->
                        "Encrypted safely on your phone — you can paste the full install command too" to TextSecondary
                    isTokenValid ->
                        "Token looks good and ready to connect" to LiveGreen
                    else ->
                        "Token looks too short — copy the full token from Cloudflare" to TextSecondary
                }
                Text(text = msg, color = color)
            },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = customDomainInput,
            onValueChange = onCustomDomainChange,
            enabled = !isLocked,
            label = { Text("Your Domain Name (Optional)") },
            placeholder = { Text("example.com") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            supportingText = {
                val text = when {
                    customDomainInput.isBlank() ->
                        "Optional: shows a 1-tap Open button & QR code for your domain"
                    normalizedDomain != null ->
                        "Will open: $normalizedDomain"
                    else ->
                        "Type a domain like mysite.com or https://app.mysite.com"
                }
                Text(text)
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
