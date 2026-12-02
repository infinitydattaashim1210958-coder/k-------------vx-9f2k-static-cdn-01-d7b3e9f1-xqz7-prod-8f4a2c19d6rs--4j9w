package com.cloudshelf.reader.core.document

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.cloudshelf.reader.domain.model.LocalDocKind
import java.io.File
import java.security.MessageDigest

/**
 * Safely stages content:// URIs into app-private cache/files storage, resolves display names,
 * detects document kinds by extension + magic bytes, and prevents path-traversal attacks.
 */
object DocumentUriHelper {
    private const val STAGED_DIR = "staged_docs"
    private const val EXPORTS_DIR = "exports"
    private const val AUTHORITY_SUFFIX = ".exportprovider"

    fun sanitizeFileName(raw: String?, fallback: String = "document"): String {
        val base = raw
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.replace(Regex("[^A-Za-z0-9._ -]"), "_")
            ?.trim()
            ?.takeIf { it.isNotBlank() && it != "." && it != ".." }
        return base ?: fallback
    }

    fun detectDocKind(fileNameOrPath: String, mimeType: String? = null): LocalDocKind {
        val lower = fileNameOrPath.substringBefore('?').lowercase()
        val mime = mimeType?.lowercase().orEmpty()
        return when {
            lower.endsWith(".pdf") || mime == "application/pdf" -> LocalDocKind.PDF
            lower.endsWith(".docx") || lower.endsWith(".docm") || lower.endsWith(".dotx") ||
                lower.endsWith(".doc") || lower.endsWith(".odt") || lower.endsWith(".rtf") ||
                mime.contains("wordprocessingml") || mime == "application/msword" ||
                mime == "application/rtf" || mime.contains("opendocument.text") -> LocalDocKind.WORD
            lower.endsWith(".xlsx") || lower.endsWith(".xlsm") || lower.endsWith(".xlsb") ||
                lower.endsWith(".xls") || lower.endsWith(".ods") || lower.endsWith(".csv") ||
                lower.endsWith(".tsv") || mime.contains("spreadsheetml") ||
                mime == "application/vnd.ms-excel" || mime == "text/csv" -> LocalDocKind.SHEETS
            lower.endsWith(".pptx") || lower.endsWith(".ppsx") || lower.endsWith(".potx") ||
                lower.endsWith(".ppt") || mime.contains("presentationml") ||
                mime == "application/vnd.ms-powerpoint" -> LocalDocKind.SLIDES
            lower.endsWith(".md") || lower.endsWith(".markdown") || mime == "text/markdown" -> LocalDocKind.MARKDOWN
            lower.endsWith(".txt") || lower.endsWith(".log") || mime == "text/plain" -> LocalDocKind.TEXT
            lower.endsWith(".epub") || mime == "application/epub+zip" -> LocalDocKind.EPUB
            lower.endsWith(".cbz") || mime.contains("comicbook") -> LocalDocKind.COMIC
            lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".webp") || lower.endsWith(".bmp") || lower.endsWith(".gif") ||
                mime.startsWith("image/") -> LocalDocKind.IMAGE
            else -> LocalDocKind.PDF
        }
    }

    fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.lastPathSegment
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }

    data class StagedDocument(
        val uriKey: String,
        val file: File,
        val displayName: String,
        val mimeType: String,
        val kind: LocalDocKind,
        val fileSize: Long,
    )

    fun stageUri(context: Context, uri: Uri): Result<StagedDocument> = runCatching {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri).orEmpty()
        val rawName = queryDisplayName(context, uri) ?: uri.lastPathSegment ?: "document"
        val safeName = sanitizeFileName(rawName)
        val kind = detectDocKind(safeName, mime)
        val stagedDir = File(context.filesDir, STAGED_DIR).apply { mkdirs() }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(uri.toString().toByteArray())
            .take(8)
            .joinToString("") { "%02x".format(it) }
        val targetFile = File(stagedDir, "${hash}_$safeName")
        if (!targetFile.canonicalPath.startsWith(stagedDir.canonicalPath)) {
            throw SecurityException("Blocked path traversal in URI staging")
        }

        if (uri.scheme == "file" && uri.path != null) {
            val src = File(uri.path!!)
            if (src.isFile) {
                src.copyTo(targetFile, overwrite = true)
            }
        } else {
            resolver.openInputStream(uri)?.use { input ->
                targetFile.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Unable to open input stream for $uri")
        }

        // Refine extension if missing and magic header reveals PDF or ZIP-based Office/EPUB
        val refinedKind = refineKindByMagic(targetFile, kind)
        StagedDocument(
            uriKey = uri.toString(),
            file = targetFile,
            displayName = safeName,
            mimeType = mime.ifBlank { defaultMimeFor(refinedKind) },
            kind = refinedKind,
            fileSize = targetFile.length(),
        )
    }

    fun exportFile(context: Context, fileName: String): File {
        val dir = File(context.cacheDir, EXPORTS_DIR).apply { mkdirs() }
        val safe = sanitizeFileName(fileName, "export.pdf")
        val target = File(dir, safe)
        if (!target.canonicalPath.startsWith(dir.canonicalPath)) {
            throw SecurityException("Invalid export path")
        }
        return target
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String = "Share"): Result<Unit> = runCatching {
        require(file.isFile) { "File does not exist: ${file.name}" }
        val vaultRoot = runCatching { context.noBackupFilesDir.canonicalPath }.getOrNull()
        val canonical = file.canonicalPath
        if (vaultRoot != null && (canonical == vaultRoot || canonical.startsWith(vaultRoot + File.separator))) {
            throw SecurityException("Blocked sharing file inside encrypted vault directory")
        }
        val authority = context.packageName + AUTHORITY_SUFFIX
        val shareableFile = runCatching {
            FileProvider.getUriForFile(context, authority, file)
            file
        }.getOrElse {
            val staged = exportFile(context, file.name)
            file.copyTo(staged, overwrite = true)
            staged
        }
        val uri = FileProvider.getUriForFile(context, authority, shareableFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun defaultMimeFor(kind: LocalDocKind): String = when (kind) {
        LocalDocKind.PDF -> "application/pdf"
        LocalDocKind.WORD -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        LocalDocKind.SHEETS -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        LocalDocKind.SLIDES -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        LocalDocKind.MARKDOWN -> "text/markdown"
        LocalDocKind.TEXT -> "text/plain"
        LocalDocKind.IMAGE -> "image/jpeg"
        LocalDocKind.EPUB -> "application/epub+zip"
        LocalDocKind.COMIC -> "application/vnd.comicbook+zip"
    }

    private fun refineKindByMagic(file: File, fallback: LocalDocKind): LocalDocKind {
        val header = ByteArray(8)
        val read = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
        if (read >= 4) {
            if (header[0] == '%'.code.toByte() && header[1] == 'P'.code.toByte() &&
                header[2] == 'D'.code.toByte() && header[3] == 'F'.code.toByte()
            ) {
                return LocalDocKind.PDF
            }
            if (header[0] == 0x89.toByte() && header[1] == 'P'.code.toByte() &&
                header[2] == 'N'.code.toByte() && header[3] == 'G'.code.toByte()
            ) {
                return LocalDocKind.IMAGE
            }
            if (header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte()) {
                return LocalDocKind.IMAGE
            }
        }
        return fallback
    }
}
