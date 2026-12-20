package com.pockethost.app.server

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure-JVM helper for sanitizing HTTP paths and detecting MIME types.
 */
object PathSanitizer {

    const val MAX_PATH_LENGTH = 1024
    const val MAX_PATH_SEGMENTS = 16
    private val LOG_UNSAFE_REGEX = Regex("[\\r\\n\\u0000-\\u001F\\u007F]")

    private val MIME_OVERRIDES = mapOf(
        "html" to "text/html; charset=utf-8",
        "htm" to "text/html; charset=utf-8",
        "css" to "text/css; charset=utf-8",
        "js" to "application/javascript; charset=utf-8",
        "mjs" to "application/javascript; charset=utf-8",
        "json" to "application/json; charset=utf-8",
        "map" to "application/json; charset=utf-8",
        "xml" to "application/xml; charset=utf-8",
        "txt" to "text/plain; charset=utf-8",
        "md" to "text/markdown; charset=utf-8",
        "svg" to "image/svg+xml",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "avif" to "image/avif",
        "ico" to "image/x-icon",
        "woff" to "font/woff",
        "woff2" to "font/woff2",
        "ttf" to "font/ttf",
        "otf" to "font/otf",
        "wasm" to "application/wasm",
        "pdf" to "application/pdf",
        "mp4" to "video/mp4",
        "webm" to "video/webm",
        "mp3" to "audio/mpeg",
        "ogg" to "audio/ogg",
        "wav" to "audio/wav",
        "webmanifest" to "application/manifest+json"
    )

    /**
     * Parses and validates a raw HTTP request path into clean relative path segments.
     * Returns null if the path contains traversal attempts (`..`, `\`, null bytes) or malformed encoding.
     * Returns an empty list for the root directory `/`.
     */
    fun toSafeSegments(rawPath: String): List<String>? {
        val withoutQuery = rawPath.substringBefore('?').substringBefore('#')
        if (withoutQuery.length > MAX_PATH_LENGTH ||
            withoutQuery.any { it.code < 0x20 || it.code == 0x7F } ||
            withoutQuery.contains('\\')
        ) {
            return null
        }

        val rawSegments = withoutQuery.split('/').filter { it.isNotEmpty() }
        if (rawSegments.size > MAX_PATH_SEGMENTS) {
            return null
        }

        val result = ArrayList<String>(rawSegments.size)
        for (raw in rawSegments) {
            val decoded = try {
                // Replace '+' with '%2B' so literal '+' in filenames is preserved during URL decoding
                URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8.name())
            } catch (_: IllegalArgumentException) {
                return null
            }

            if (decoded.isEmpty() ||
                decoded.startsWith('.') ||
                decoded.contains('/') ||
                decoded.contains('\\') ||
                decoded.any { it.code < 0x20 || it.code == 0x7F }
            ) {
                return null
            }
            result.add(decoded)
        }
        return result
    }

    fun sanitizeForLog(raw: String): String =
        raw.replace(LOG_UNSAFE_REGEX, " ").take(256)

    /**
     * When a subdirectory index (e.g. `/site1/index.html`) is requested without a trailing slash
     * (`/site1`), returns `/site1/` (preserving safe query string) rebuilt strictly from validated
     * segments to prevent protocol-relative open redirects (`//evil.com`) and CRLF header injection.
     */
    fun directoryRedirectLocation(rawRequestUri: String): String? {
        val withoutFragment = rawRequestUri.substringBefore('#')
        val queryIdx = withoutFragment.indexOf('?')
        val pathPart = if (queryIdx >= 0) withoutFragment.substring(0, queryIdx) else withoutFragment
        val queryPart = if (queryIdx >= 0) withoutFragment.substring(queryIdx) else ""
        if (pathPart.isEmpty() || pathPart == "/" || pathPart.endsWith('/')) return null
        if (queryPart.any { it.code < 0x20 || it.code == 0x7F }) return null
        val segments = toSafeSegments(pathPart) ?: return null
        if (segments.isEmpty()) return null
        val safePath = "/" + segments.joinToString("/") { seg ->
            URLEncoder.encode(seg, StandardCharsets.UTF_8.name()).replace("+", "%20")
        } + "/"
        return safePath + queryPart
    }

    fun escapeHtml(input: String): String =
        input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")

    /**
     * Returns true when a request path looks like a client-side SPA route (no file extension
     * on the final segment, e.g. `/dashboard`, `/users/42`) rather than a missing static asset.
     */
    fun isLikelySpaRoute(rawPath: String): Boolean {
        val segments = toSafeSegments(rawPath) ?: return false
        val last = segments.lastOrNull() ?: return true
        return !last.contains('.')
    }

    fun detectMimeType(fileName: String, providerMimeType: String? = null): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isNotEmpty()) {
            MIME_OVERRIDES[ext]?.let { return it }
            try {
                MimeTypeMap.getSingleton()?.getMimeTypeFromExtension(ext)?.let { return it }
            } catch (_: Throwable) {
                // MimeTypeMap is unavailable in plain JVM unit tests
            }
        }
        if (!providerMimeType.isNullOrBlank() && providerMimeType != DocumentsContract.Document.MIME_TYPE_DIR) {
            return providerMimeType
        }
        return "application/octet-stream"
    }
}

sealed interface SafResolveResult {
    data class Found(
        val uri: Uri,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val lastModifiedMs: Long = 0L,
        val isDirectoryIndex: Boolean = false
    ) : SafResolveResult {
        val etag: String?
            get() = if (sizeBytes >= 0L && lastModifiedMs > 0L) {
                "W/\"$sizeBytes-$lastModifiedMs\""
            } else {
                null
            }
    }

    data object NotFound : SafResolveResult
    data object Forbidden : SafResolveResult
}

sealed interface ByteRangeResult {
    data object None : ByteRangeResult
    data class Valid(val start: Long, val endInclusive: Long) : ByteRangeResult {
        val length: Long
            get() = endInclusive - start + 1L
    }

    data object Unsatisfiable : ByteRangeResult
}

/**
 * Pure-JVM RFC 9110 single byte-range parser for HTTP 206 Partial Content streaming.
 */
object RangeParser {
    private const val MAX_RANGE_HEADER_LENGTH = 128

    fun parse(rangeHeader: String?, totalLength: Long): ByteRangeResult {
        if (rangeHeader.isNullOrBlank() || rangeHeader.length > MAX_RANGE_HEADER_LENGTH || totalLength <= 0L) {
            return ByteRangeResult.None
        }
        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) return ByteRangeResult.None

        val spec = trimmed.substring(6).trim()
        // Ignore multi-range requests (serve full 200 OK cleanly)
        if (spec.isEmpty() || spec.contains(',')) return ByteRangeResult.None

        val dashIdx = spec.indexOf('-')
        if (dashIdx < 0) return ByteRangeResult.Unsatisfiable

        val startPart = spec.substring(0, dashIdx).trim()
        val endPart = spec.substring(dashIdx + 1).trim()

        return if (startPart.isEmpty()) {
            // Suffix range: bytes=-500 (last 500 bytes)
            val suffix = endPart.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
            if (suffix <= 0L) return ByteRangeResult.Unsatisfiable
            val start = (totalLength - suffix).coerceAtLeast(0L)
            ByteRangeResult.Valid(start, totalLength - 1L)
        } else {
            val start = startPart.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
            if (start < 0L || start >= totalLength) return ByteRangeResult.Unsatisfiable

            val end = if (endPart.isEmpty()) {
                totalLength - 1L
            } else {
                val parsedEnd = endPart.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
                parsedEnd.coerceAtMost(totalLength - 1L)
            }
            if (end < start) return ByteRangeResult.Unsatisfiable
            ByteRangeResult.Valid(start, end)
        }
    }
}

/**
 * Resolves relative HTTP paths against an Android SAF tree URI efficiently using
 * DocumentsContract child queries with a short TTL cache and DocumentFile fallback.
 */
class SafFileResolver(
    private val context: Context,
    private val treeUri: Uri
) {
    private data class CachedEntry(
        val result: SafResolveResult.Found,
        val expiresAtMs: Long
    )

    private data class CachedDir(
        val childrenByName: Map<String, ChildDoc>,
        val expiresAtMs: Long
    )

    private data class ChildDoc(
        val documentId: String,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val lastModifiedMs: Long
    ) {
        val isDirectory: Boolean
            get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
    }

    private val cache = ConcurrentHashMap<String, CachedEntry>()
    private val dirCache = ConcurrentHashMap<String, CachedDir>()

    companion object {
        private const val CACHE_TTL_MS = 5_000L
        private const val MAX_CACHE_ENTRIES = 256
        private const val MAX_DIR_CACHE_ENTRIES = 64
        private const val INDEX_FILE = "index.html"
        private val CHILD_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
    }

    fun clearCache() {
        cache.clear()
        dirCache.clear()
    }

    fun resolve(rawPath: String): SafResolveResult {
        val segments = PathSanitizer.toSafeSegments(rawPath) ?: return SafResolveResult.Forbidden
        val cacheKey = segments.joinToString("/")
        val now = System.currentTimeMillis()

        cache[cacheKey]?.let { cached ->
            if (cached.expiresAtMs > now) {
                return cached.result
            } else {
                cache.remove(cacheKey)
            }
        }

        val resolved = resolveViaDocumentsContract(segments) ?: resolveViaDocumentFile(segments)
        if (resolved is SafResolveResult.Found) {
            if (cache.size >= MAX_CACHE_ENTRIES) {
                cache.entries.removeIf { it.value.expiresAtMs <= now }
                if (cache.size >= MAX_CACHE_ENTRIES) {
                    cache.clear()
                }
            }
            cache[cacheKey] = CachedEntry(resolved, now + CACHE_TTL_MS)
        }
        return resolved
    }

    private fun resolveViaDocumentsContract(segments: List<String>): SafResolveResult? {
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Throwable) {
            return null
        }

        var currentDocId = rootDocId
        var currentDoc: ChildDoc? = null

        for (segment in segments) {
            val child = findChild(currentDocId, segment) ?: return SafResolveResult.NotFound
            currentDoc = child
            currentDocId = child.documentId
        }

        // Root `/` or directory -> look for `index.html` inside
        val isDirIndex = currentDoc == null || currentDoc.isDirectory
        if (isDirIndex) {
            val indexDoc = findChild(currentDocId, INDEX_FILE) ?: return SafResolveResult.NotFound
            if (indexDoc.isDirectory) return SafResolveResult.NotFound
            currentDoc = indexDoc
            currentDocId = indexDoc.documentId
        }

        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)
        val mime = PathSanitizer.detectMimeType(currentDoc.displayName, currentDoc.mimeType)
        return SafResolveResult.Found(
            uri = docUri,
            displayName = currentDoc.displayName,
            mimeType = mime,
            sizeBytes = currentDoc.sizeBytes,
            lastModifiedMs = currentDoc.lastModifiedMs,
            isDirectoryIndex = isDirIndex
        )
    }

    private fun findChild(parentDocumentId: String, targetName: String): ChildDoc? {
        val now = System.currentTimeMillis()
        dirCache[parentDocumentId]?.let { cached ->
            if (cached.expiresAtMs > now) {
                return cached.childrenByName[targetName]
            } else {
                dirCache.remove(parentDocumentId)
            }
        }

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
        val map = HashMap<String, ChildDoc>()
        try {
            context.contentResolver.query(
                childrenUri,
                CHILD_PROJECTION,
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                if (idIdx < 0 || nameIdx < 0) return null

                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx) ?: continue
                    val id = cursor.getString(idIdx) ?: continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else -1L
                    val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    map[name] = ChildDoc(id, name, mime, size, modified)
                }
            }
        } catch (_: Throwable) {
            return null
        }

        if (dirCache.size >= MAX_DIR_CACHE_ENTRIES) {
            dirCache.entries.removeIf { it.value.expiresAtMs <= now }
            if (dirCache.size >= MAX_DIR_CACHE_ENTRIES) {
                dirCache.clear()
            }
        }
        dirCache[parentDocumentId] = CachedDir(map, now + CACHE_TTL_MS)
        return map[targetName]
    }

    private fun resolveViaDocumentFile(segments: List<String>): SafResolveResult {
        var current: DocumentFile = DocumentFile.fromTreeUri(context, treeUri)
            ?: return SafResolveResult.NotFound

        for (segment in segments) {
            current = current.findFile(segment) ?: return SafResolveResult.NotFound
        }

        val isDirIndex = current.isDirectory
        if (isDirIndex) {
            current = current.findFile(INDEX_FILE) ?: return SafResolveResult.NotFound
            if (current.isDirectory) return SafResolveResult.NotFound
        }

        val name = current.name ?: INDEX_FILE
        val mime = PathSanitizer.detectMimeType(name, current.type)
        return SafResolveResult.Found(
            uri = current.uri,
            displayName = name,
            mimeType = mime,
            sizeBytes = current.length().takeIf { it >= 0L } ?: -1L,
            lastModifiedMs = current.lastModified(),
            isDirectoryIndex = isDirIndex
        )
    }
}
