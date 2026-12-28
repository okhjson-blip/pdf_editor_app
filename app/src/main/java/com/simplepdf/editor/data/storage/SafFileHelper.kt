package com.simplepdf.editor.data.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object SafFileHelper {

    fun resolveDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        val segment = uri.lastPathSegment?.substringAfterLast('/')
        return if (!segment.isNullOrBlank()) segment else "문서.pdf"
    }

    fun takePersistableReadPermission(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
    }

    fun hasPersistableReadPermission(context: Context, uri: Uri): Boolean {
        if (uri.scheme == "file") {
            val path = uri.path ?: return false
            val cachePath = context.cacheDir.absolutePath
            return !path.startsWith(cachePath)
        }
        return runCatching {
            context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
        }.getOrDefault(false)
    }

    fun canOverwrite(context: Context, uri: Uri): Boolean {
        if (uri.scheme != "content") return false
        return runCatching {
            if (!DocumentsContract.isDocumentUri(context, uri)) return@runCatching false
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_FLAGS),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                    if (idx >= 0) {
                        val flags = cursor.getInt(idx)
                        return@runCatching (flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
                    }
                }
            }
            false
        }.getOrDefault(false)
    }

    suspend fun copyFileToUri(
        context: Context,
        sourceFile: File,
        targetUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val outStream = runCatching {
                context.contentResolver.openOutputStream(targetUri, "wt")
            }.getOrNull() ?: context.contentResolver.openOutputStream(targetUri, "w")
                ?: error("대상 파일에 쓰기 권한이 없습니다.")

            outStream.use { output ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(output)
                }
                output.flush()
            }
        }
    }

    suspend fun createShareIntent(
        context: Context,
        sourceFile: File,
        displayName: String
    ): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val safeFileName = sanitizeFileName(displayName).let {
                if (it.endsWith(".pdf", ignoreCase = true)) it else "$it.pdf"
            }
            val shareDir = File(context.cacheDir, "shared").apply { mkdirs() }
            val shareFile = File(shareDir, safeFileName)
            sourceFile.copyTo(shareFile, overwrite = true)

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                shareFile
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, safeFileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(sendIntent, "PDF 공유하기")
        }
    }

    fun suggestCopyFileName(originalName: String): String {
        val base = originalName.removeSuffix(".pdf").removeSuffix(".PDF")
        return "${base}_편집.pdf"
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "edited_document.pdf" }
    }
}
