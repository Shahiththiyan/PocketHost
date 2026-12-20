package com.pockethost.app.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.pockethost.app.data.HostRuntimeState
import com.pockethost.app.data.ServerMode
import com.pockethost.app.data.ServiceStatus
import com.pockethost.app.ui.theme.LiveGreen
import com.pockethost.app.ui.theme.SkyAccent
import com.pockethost.app.ui.theme.SlateCard
import com.pockethost.app.ui.theme.SlateSurfaceVariant
import com.pockethost.app.ui.theme.TextPrimary
import com.pockethost.app.ui.theme.TextSecondary
import com.pockethost.app.ui.theme.WarnAmber

@Composable
fun LiveUrlQrCard(
    runtime: HostRuntimeState,
    onCopyUrl: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryUrl = when (runtime.activeMode) {
        ServerMode.LOCAL_ONLY -> runtime.lanUrl ?: runtime.localUrl
        ServerMode.QUICK_TUNNEL, ServerMode.CUSTOM_DOMAIN -> runtime.publicUrl
    }

    val isReady = runtime.status == ServiceStatus.LIVE_HTTPS || runtime.status == ServiceStatus.RUNNING_LOCAL
    val showConnectedCustomDomainFallback =
        runtime.status == ServiceStatus.LIVE_HTTPS &&
            runtime.activeMode == ServerMode.CUSTOM_DOMAIN &&
            primaryUrl.isNullOrBlank()

    if (!runtime.status.isActive || (primaryUrl.isNullOrBlank() && !showConnectedCustomDomainFallback)) return

    val accentColor = if (isReady) LiveGreen else WarnAmber
    val badgeLabel = when {
        runtime.activeMode == ServerMode.LOCAL_ONLY -> "Live on Your Wi-Fi"
        runtime.activeMode == ServerMode.CUSTOM_DOMAIN && isReady -> "Live on Your Custom Domain"
        runtime.activeMode == ServerMode.CUSTOM_DOMAIN -> "Connecting Your Domain..."
        isReady -> "Your Website is Live!"
        else -> "Getting Your Public Link Ready..."
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SlateCard),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = accentColor,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (!primaryUrl.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = SlateSurfaceVariant
                ) {
                    Text(
                        text = primaryUrl,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onCopyUrl(primaryUrl) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = SkyAccent.copy(alpha = 0.18f),
                            contentColor = SkyAccent
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy URL")
                    }

                    OutlinedButton(
                        onClick = { onOpenUrl(primaryUrl) },
                        enabled = isReady,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInBrowser,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isReady) "Open" else "Starting...")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                QrCodeBox(
                    content = primaryUrl,
                    size = 176.dp
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Share this link or scan the QR code from any phone",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            } else {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Tunnel is connected to Cloudflare Zero Trust. Add your domain URL in Configuration to enable 1-tap Open & QR code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            runtime.localUrl?.let { local ->
                if (local != primaryUrl) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Origin: $local",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun QrCodeBox(
    content: String,
    size: Dp
) {
    val qrBitmap: ImageBitmap? = remember(content) {
        try {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val rowOffset = y * width
                for (x in 0 until width) {
                    pixels[rowOffset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
                }
            }
            Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }

    if (qrBitmap == null) return

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .padding(10.dp)
    ) {
        Image(
            bitmap = qrBitmap,
            contentDescription = "QR code for live URL",
            filterQuality = FilterQuality.None,
            modifier = Modifier.size(size)
        )
    }
}
