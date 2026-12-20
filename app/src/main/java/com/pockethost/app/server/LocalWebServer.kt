package com.pockethost.app.server

import android.content.Context
import android.net.Uri
import com.pockethost.app.data.HostRepository
import com.pockethost.app.data.LogCategory
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.uri
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.head
import io.ktor.server.routing.routing
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.ClosedWriteChannelException
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import kotlin.math.min

/**
 * Lightweight Ktor CIO embedded HTTP server serving static assets and Single-Page Apps
 * directly from an Android SAF tree, with ETag 304 revalidation and HTTP 206 Range streaming.
 */
class LocalWebServer(
    private val context: Context,
    private val repository: HostRepository
) {
    @Volatile
    private var engine: ApplicationEngine? = null
    private val requestSemaphore = Semaphore(permits = 16)

    fun start(
        bindHost: String,
        port: Int,
        rootTreeUri: Uri,
        spaFallback: Boolean = true
    ) {
        stop()
        val resolver = SafFileResolver(context, rootTreeUri)

        val server = embeddedServer(
            factory = CIO,
            port = port,
            host = bindHost
        ) {
            routing {
                get("{...}") {
                    serveRequest(call, resolver, spaFallback = spaFallback, headOnly = false)
                }
                head("{...}") {
                    serveRequest(call, resolver, spaFallback = spaFallback, headOnly = true)
                }
            }
        }

        server.start(wait = false)
        engine = server
        val spaDesc = if (spaFallback) "SPA fallback ON" else "Strict static"
        repository.log(LogCategory.SYSTEM, "HTTP server listening on http://$bindHost:$port ($spaDesc)")
    }

    fun stop() {
        val current = engine ?: return
        engine = null
        try {
            current.stop(gracePeriodMillis = 500L, timeoutMillis = 1_500L)
            repository.log(LogCategory.SYSTEM, "HTTP server stopped")
        } catch (t: Throwable) {
            repository.log(LogCategory.ERROR, "Error stopping HTTP server: ${t.message}")
        }
    }

    private suspend fun serveRequest(
        call: ApplicationCall,
        resolver: SafFileResolver,
        spaFallback: Boolean,
        headOnly: Boolean
    ) = requestSemaphore.withPermit {
        val startNs = System.nanoTime()
        val requestUri = call.request.uri
        val safeLogUri = PathSanitizer.sanitizeForLog(requestUri)
        val method = call.request.httpMethod.value
        var status = HttpStatusCode.OK

        applySecurityHeaders(call)

        try {
            var resolved = withContext(Dispatchers.IO) {
                resolver.resolve(requestUri)
            }

            // SPA Fallback: serve root index.html for extensionless client-side routes (React/Vue/Vite)
            var usedSpaFallback = false
            if (resolved is SafResolveResult.NotFound &&
                spaFallback &&
                PathSanitizer.isLikelySpaRoute(requestUri)
            ) {
                val rootIndex = withContext(Dispatchers.IO) { resolver.resolve("/") }
                if (rootIndex is SafResolveResult.Found) {
                    resolved = rootIndex
                    usedSpaFallback = true
                }
            }

            when (resolved) {
                SafResolveResult.Forbidden -> {
                    status = HttpStatusCode.Forbidden
                    call.respondText(
                        text = buildErrorHtml(403, "Forbidden", "Path traversal or hidden file access is not permitted."),
                        contentType = ContentType.Text.Html,
                        status = status
                    )
                }

                SafResolveResult.NotFound -> {
                    status = HttpStatusCode.NotFound
                    call.respondText(
                        text = buildErrorHtml(
                            404,
                            "Not Found",
                            "No file matched <code>${PathSanitizer.escapeHtml(safeLogUri)}</code> in the selected web root."
                        ),
                        contentType = ContentType.Text.Html,
                        status = status
                    )
                }

                is SafResolveResult.Found -> {
                    val redirectLocation = if (resolved.isDirectoryIndex && !usedSpaFallback) {
                        PathSanitizer.directoryRedirectLocation(requestUri)
                    } else {
                        null
                    }
                    if (redirectLocation != null) {
                        status = HttpStatusCode.MovedPermanently
                        call.response.header(HttpHeaders.Location, redirectLocation)
                        call.respond(HttpStatusCode.MovedPermanently)
                    } else {
                        status = respondSafFile(call, resolved, headOnly = headOnly)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: ClosedWriteChannelException) {
            // Client disconnected mid-stream (e.g. cancelled video seek or closed tab)
        } catch (t: Throwable) {
            status = HttpStatusCode.InternalServerError
            if (t !is IOException) {
                resolver.clearCache()
            }
            repository.log(LogCategory.ERROR, "HTTP 500 on $safeLogUri: ${t.message}")
            runCatching {
                call.respondText(
                    text = buildErrorHtml(500, "Internal Server Error", "Failed to read file from storage."),
                    contentType = ContentType.Text.Html,
                    status = status
                )
            }
        } finally {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            repository.incrementRequestCount()
            repository.log(LogCategory.HTTP, "$method $safeLogUri -> ${status.value} (${elapsedMs}ms)")
        }
    }

    private suspend fun respondSafFile(
        call: ApplicationCall,
        resolved: SafResolveResult.Found,
        headOnly: Boolean
    ): HttpStatusCode {
        val parsedContentType = try {
            ContentType.parse(resolved.mimeType)
        } catch (_: Throwable) {
            ContentType.Application.OctetStream
        }

        call.response.header(HttpHeaders.CacheControl, "no-cache")
        if (resolved.sizeBytes >= 0L) {
            call.response.header(HttpHeaders.AcceptRanges, "bytes")
        }

        val rangeHeader = call.request.header(HttpHeaders.Range)
        val rangeResult = RangeParser.parse(rangeHeader, resolved.sizeBytes)

        // Check ETag 304 when no byte range is requested
        val etag = resolved.etag
        if (etag != null) {
            call.response.header(HttpHeaders.ETag, etag)
            if (rangeResult is ByteRangeResult.None) {
                val ifNoneMatch = call.request.header(HttpHeaders.IfNoneMatch)
                if (ifNoneMatch != null && ifNoneMatch.trim() == etag) {
                    call.respond(HttpStatusCode.NotModified)
                    return HttpStatusCode.NotModified
                }
            }
        }

        when (rangeResult) {
            ByteRangeResult.Unsatisfiable -> {
                call.response.header(HttpHeaders.ContentRange, "bytes */${resolved.sizeBytes}")
                call.respond(HttpStatusCode.RequestedRangeNotSatisfiable)
                return HttpStatusCode.RequestedRangeNotSatisfiable
            }

            is ByteRangeResult.Valid -> {
                call.response.header(
                    HttpHeaders.ContentRange,
                    "bytes ${rangeResult.start}-${rangeResult.endInclusive}/${resolved.sizeBytes}"
                )
                if (headOnly) {
                    call.response.header(HttpHeaders.ContentLength, rangeResult.length.toString())
                    call.respond(HttpStatusCode.PartialContent)
                } else {
                    val content = object : OutgoingContent.WriteChannelContent() {
                        override val contentType: ContentType = parsedContentType
                        override val contentLength: Long = rangeResult.length
                        override val status: HttpStatusCode = HttpStatusCode.PartialContent

                        override suspend fun writeTo(channel: ByteWriteChannel) {
                            withContext(Dispatchers.IO) {
                                val stream = context.contentResolver.openInputStream(resolved.uri)
                                    ?: throw IllegalStateException("Unable to open SAF stream for ${resolved.displayName}")
                                stream.use { input ->
                                    skipFully(input, rangeResult.start)
                                    val buffer = ByteArray(64 * 1024)
                                    var remaining = rangeResult.length
                                    while (remaining > 0L) {
                                        val toRead = min(buffer.size.toLong(), remaining).toInt()
                                        val read = input.read(buffer, 0, toRead)
                                        if (read == -1) break
                                        channel.writeFully(buffer, 0, read)
                                        remaining -= read
                                    }
                                }
                            }
                        }
                    }
                    call.respond(content)
                }
                return HttpStatusCode.PartialContent
            }

            ByteRangeResult.None -> {
                if (headOnly) {
                    if (resolved.sizeBytes >= 0L) {
                        call.response.header(HttpHeaders.ContentLength, resolved.sizeBytes.toString())
                    }
                    call.respond(HttpStatusCode.OK)
                } else {
                    val content = object : OutgoingContent.WriteChannelContent() {
                        override val contentType: ContentType = parsedContentType
                        override val contentLength: Long? = resolved.sizeBytes.takeIf { it >= 0L }
                        override val status: HttpStatusCode = HttpStatusCode.OK

                        override suspend fun writeTo(channel: ByteWriteChannel) {
                            withContext(Dispatchers.IO) {
                                val stream = context.contentResolver.openInputStream(resolved.uri)
                                    ?: throw IllegalStateException("Unable to open SAF stream for ${resolved.displayName}")
                                stream.use { input ->
                                    val buffer = ByteArray(64 * 1024)
                                    while (true) {
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        channel.writeFully(buffer, 0, read)
                                    }
                                }
                            }
                        }
                    }
                    call.respond(content)
                }
                return HttpStatusCode.OK
            }
        }
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val discard = ByteArray(16 * 1024)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(discard, 0, min(discard.size.toLong(), remaining).toInt())
                if (read == -1) break
                remaining -= read
            }
        }
    }

    private fun applySecurityHeaders(call: ApplicationCall) {
        call.response.header("X-Content-Type-Options", "nosniff")
        call.response.header("X-Frame-Options", "SAMEORIGIN")
        call.response.header("Referrer-Policy", "strict-origin-when-cross-origin")
        call.response.header("Permissions-Policy", "camera=(), microphone=(), geolocation=()")
        call.response.header("X-Permitted-Cross-Domain-Policies", "none")
    }

    private fun buildErrorHtml(code: Int, title: String, detail: String): String =
        """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1" />
          <title>$code $title — PocketHost</title>
          <style>
            body { font-family: system-ui, sans-serif; background: #0f172a; color: #e2e8f0;
                   display: grid; place-items: center; min-height: 100vh; margin: 0; padding: 24px; }
            .card { background: #1e293b; border: 1px solid #334155; border-radius: 14px;
                    padding: 28px 32px; max-width: 480px; width: 100%; }
            h1 { margin: 0 0 8px; color: #38bdf8; font-size: 1.5rem; }
            p { margin: 0; color: #cbd5e1; line-height: 1.5; }
            code { background: #0f172a; padding: 2px 6px; border-radius: 6px; color: #f8fafc; }
          </style>
        </head>
        <body>
          <div class="card">
            <h1>$code $title</h1>
            <p>$detail</p>
          </div>
        </body>
        </html>
        """.trimIndent()
}
