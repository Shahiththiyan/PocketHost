package com.pockethost.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicLong

class HostRepository {

    companion object {
        private const val MAX_LOG_ENTRIES = 300
        private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    }

    private val logIdGen = AtomicLong(0L)

    private val _runtimeState = MutableStateFlow(HostRuntimeState())
    val runtimeState: StateFlow<HostRuntimeState> = _runtimeState.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    fun updateState(transform: (HostRuntimeState) -> HostRuntimeState) {
        _runtimeState.update(transform)
    }

    fun incrementRequestCount() {
        _runtimeState.update { it.copy(requestCount = it.requestCount + 1L) }
    }

    fun log(category: LogCategory, message: String) {
        val cleaned = message.trim()
        if (cleaned.isEmpty()) return

        val entry = LogEntry(
            id = logIdGen.incrementAndGet(),
            timestamp = LocalTime.now().format(TIME_FORMATTER),
            category = category,
            message = cleaned
        )
        _logs.update { current ->
            if (current.size >= MAX_LOG_ENTRIES) {
                current.drop(current.size - MAX_LOG_ENTRIES + 1) + entry
            } else {
                current + entry
            }
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }
}
