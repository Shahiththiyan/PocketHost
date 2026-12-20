package com.pockethost.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pockethost.app.data.HostConfig
import com.pockethost.app.data.HostRuntimeState
import com.pockethost.app.data.ServerMode
import com.pockethost.app.data.ServiceStatus
import com.pockethost.app.data.SourceMode
import com.pockethost.app.tunnel.TunnelTokenParser
import com.pockethost.app.ui.theme.ErrorRed
import com.pockethost.app.ui.theme.LiveGreen
import com.pockethost.app.ui.theme.SkyAccent
import com.pockethost.app.ui.theme.SlateCard
import com.pockethost.app.ui.theme.SlateCardBorder
import com.pockethost.app.ui.theme.TextPrimary
import com.pockethost.app.ui.theme.TextSecondary
import com.pockethost.app.ui.theme.WarnAmber

@Composable
fun StatusHeaderCard(
    config: HostConfig,
    runtime: HostRuntimeState,
    onToggleServer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = runtime.status.isActive
    val statusColor = when (runtime.status) {
        ServiceStatus.LIVE_HTTPS, ServiceStatus.RUNNING_LOCAL -> LiveGreen
        ServiceStatus.STARTING, ServiceStatus.CONNECTING_TUNNEL, ServiceStatus.RECONNECTING -> WarnAmber
        ServiceStatus.ERROR -> ErrorRed
        ServiceStatus.STOPPED -> TextSecondary
    }

    val effectiveMode = if (config.sourceMode == SourceMode.PORT_FORWARD) {
        if (config.mode == ServerMode.CUSTOM_DOMAIN) ServerMode.CUSTOM_DOMAIN else ServerMode.QUICK_TUNNEL
    } else {
        config.mode
    }

    val needsBinaryWarning = effectiveMode != ServerMode.LOCAL_ONLY && !runtime.cloudflaredBinaryReady
    val missingFolder = !isActive && config.sourceMode == SourceMode.STATIC_SITE && config.rootUri.isNullOrBlank()
    val missingToken = !isActive &&
        effectiveMode == ServerMode.CUSTOM_DOMAIN &&
        !TunnelTokenParser.isValidToken(config.tunnelToken)

    val friendlyHint: Pair<String, Color> = when {
        runtime.status == ServiceStatus.ERROR -> runtime.statusDetail to ErrorRed
        isActive -> runtime.statusDetail to TextSecondary
        missingFolder -> "Next step: Pick your website folder in Step 2 below." to WarnAmber
        missingToken -> "Next step: Paste your Cloudflare Tunnel Token in Step 3 below." to WarnAmber
        config.sourceMode == SourceMode.PORT_FORWARD && effectiveMode == ServerMode.CUSTOM_DOMAIN ->
            "Make sure your Termux server is running on port ${config.targetBackendPort}, then tap Start." to TextSecondary
        config.sourceMode == SourceMode.PORT_FORWARD ->
            "Make sure your Termux server is running on port ${config.targetBackendPort}, then tap Start for a free HTTPS link." to TextSecondary
        effectiveMode == ServerMode.LOCAL_ONLY ->
            "Ready! Tap Start to open \"${config.rootDisplayName}\" on your Wi-Fi." to TextSecondary
        effectiveMode == ServerMode.CUSTOM_DOMAIN ->
            "Ready! Tap Start to host \"${config.rootDisplayName}\" on your custom domain." to TextSecondary
        else ->
            "Ready! Tap Start to publish \"${config.rootDisplayName}\" with a free public HTTPS link." to TextSecondary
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
                Surface(
                    shape = RoundedCornerShape(50),
                    color = statusColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = runtime.status.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = statusColor
                        )
                    }
                }

                Text(
                    text = "${runtime.requestCount} visits",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            val (hintText, hintColor) = friendlyHint
            if (missingFolder || missingToken) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = WarnAmber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = WarnAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = hintText,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            } else {
                Text(
                    text = hintText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = hintColor
                )
            }

            if (needsBinaryWarning) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = WarnAmber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = WarnAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Tunnel engine missing in this build. Rebuild with cloudflared bundled.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WarnAmber
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val buttonContainerColor = if (isActive) ErrorRed else SkyAccent
            val buttonContentColor = if (isActive) Color.White else Color(0xFF042030)
            val buttonText = when {
                isActive -> "Stop Server"
                config.sourceMode == SourceMode.PORT_FORWARD && effectiveMode == ServerMode.CUSTOM_DOMAIN ->
                    "Start Custom Domain (:${config.targetBackendPort})"
                config.sourceMode == SourceMode.PORT_FORWARD ->
                    "Start Free Public Link (:${config.targetBackendPort})"
                effectiveMode == ServerMode.LOCAL_ONLY -> "Start on Wi-Fi Only"
                effectiveMode == ServerMode.CUSTOM_DOMAIN -> "Start Custom Domain"
                else -> "Start & Get Free Link"
            }

            Button(
                onClick = onToggleServer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = buttonContainerColor,
                    contentColor = buttonContentColor
                )
            ) {
                Icon(
                    imageVector = if (isActive) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = buttonText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
