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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethost.app.data.LogCategory
import com.pockethost.app.data.LogEntry
import com.pockethost.app.ui.theme.ConsoleBg
import com.pockethost.app.ui.theme.ErrorRed
import com.pockethost.app.ui.theme.LiveGreen
import com.pockethost.app.ui.theme.SkyAccent
import com.pockethost.app.ui.theme.SlateCard
import com.pockethost.app.ui.theme.SlateCardBorder
import com.pockethost.app.ui.theme.SlateSurfaceVariant
import com.pockethost.app.ui.theme.TextPrimary
import com.pockethost.app.ui.theme.TextSecondary

private enum class LogFilter(val label: String) {
    ALL("All"),
    HTTP("HTTP"),
    TUNNEL("Tunnel"),
    ERRORS("Errors")
}

@Composable
fun LiveLogConsole(
    logs: List<LogEntry>,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf(LogFilter.ALL) }
    var autoScroll by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    val filteredLogs = remember(logs, selectedFilter) {
        when (selectedFilter) {
            LogFilter.ALL -> logs
            LogFilter.HTTP -> logs.filter { it.category == LogCategory.HTTP }
            LogFilter.TUNNEL -> logs.filter { it.category == LogCategory.TUNNEL }
            LogFilter.ERRORS -> logs.filter { it.category == LogCategory.ERROR }
        }
    }

    LaunchedEffect(filteredLogs.lastOrNull()?.id, autoScroll) {
        if (autoScroll && filteredLogs.isNotEmpty()) {
            val targetIndex = filteredLogs.lastIndex
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (targetIndex - lastVisible > 4) {
                listState.scrollToItem(targetIndex)
            } else {
                listState.animateScrollToItem(targetIndex)
            }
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
                Column {
                    Text(
                        text = "Activity Log",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Live visitors & connection updates",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { autoScroll = !autoScroll },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerticalAlignBottom,
                            contentDescription = "Toggle auto-scroll",
                            tint = if (autoScroll) SkyAccent else TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onClearLogs,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Clear logs",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LogFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SkyAccent.copy(alpha = 0.2f),
                            selectedLabelColor = SkyAccent,
                            containerColor = SlateSurfaceVariant,
                            labelColor = TextSecondary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ConsoleBg)
                    .padding(10.dp)
            ) {
                if (filteredLogs.isEmpty()) {
                    Text(
                        text = "Nothing here yet. Tap Start above to see live visitors and tunnel updates.",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = TextSecondary,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(filteredLogs, key = { it.id }) { entry ->
                            LogRow(entry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogRow(entry: LogEntry) {
    val styledLine = remember(entry.id) {
        val tagColor = when (entry.category) {
            LogCategory.HTTP -> SkyAccent
            LogCategory.TUNNEL -> LiveGreen
            LogCategory.SYSTEM -> TextSecondary
            LogCategory.ERROR -> ErrorRed
        }
        buildAnnotatedString {
            withStyle(SpanStyle(color = TextSecondary)) {
                append("${entry.timestamp} ")
            }
            withStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.Bold)) {
                append("[${entry.category.tag}] ")
            }
            withStyle(
                SpanStyle(
                    color = if (entry.category == LogCategory.ERROR) ErrorRed else TextPrimary
                )
            ) {
                append(entry.message)
            }
        }
    }

    Text(
        text = styledLine,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.5.sp,
        lineHeight = 16.sp
    )
}
