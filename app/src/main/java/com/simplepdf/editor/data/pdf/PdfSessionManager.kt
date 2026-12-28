package com.simplepdf.editor.data.pdf

import android.content.Context
import android.net.Uri
import com.simplepdf.editor.data.storage.SafFileHelper
import com.simplepdf.editor.domain.model.PdfDocumentInfo
import com.simplepdf.editor.domain.model.PdfRect
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

sealed interface SessionOpenResult {
    data class Opened(
        val session: PdfSession,
        val info: PdfDocumentInfo
    ) : SessionOpenResult

    data class PasswordRequired(
        val sourceUri: Uri,
        val displayName: String,
        val stagedFile: File,
        val wrongPasswordAttempt: Boolean
    ) : SessionOpenResult

    data class Error(val message: String) : SessionOpenResult
}

/**
 * Represents an active decrypted working copy of a PDF in app cacheDir.
 */
class PdfSession(
    val sessionDir: File,
    val workingFile: File,
    val sourceUri: Uri,
    val displayName: String,
    val isEncryptedOriginally: Boolean
) {
    fun close() {
        runCatching { sessionDir.deleteRecursively() }
    }
}

/**
 * Manages copying external content:// URIs into isolated app cache sessions,
 * handling password-protected PDF decryption so Android's PdfRenderer works on API 26+.
 */
class PdfSessionManager(
    private val context: Context
) {
    suspend fun openUri(uri: Uri, password: String? = null): SessionOpenResult = withContext(Dispatchers.IO) {
        val displayName = SafFileHelper.resolveDisplayName(context, uri)
        val sessionDir = File(File(context.cacheDir, SESSIONS_DIR_NAME), UUID.randomUUID().toString()).apply {
            mkdirs()
        }
        val rawFile = File(sessionDir, "source.pdf")

        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                rawFile.outputStream().use { output -> input.copyTo(output) }
            } ?: error("파일을 읽을 수 없습니다.")
        }
        if (copied.isFailure || !rawFile.exists() || rawFile.length() == 0L) {
            sessionDir.deleteRecursively()
            val error = copied.exceptionOrNull()
            val message = if (error is SecurityException) {
                "이 파일의 접근 권한이 만료되었거나 허용되지 않았습니다. 'PDF 열기' 버튼으로 파일을 다시 선택해 주세요."
            } else {
                error?.localizedMessage ?: "PDF 파일을 불러오지 못했습니다."
            }
            return@withContext SessionOpenResult.Error(message)
        }

        openStagedFile(
            sessionDir = sessionDir,
            rawFile = rawFile,
            sourceUri = uri,
            displayName = displayName,
            password = password
        )
    }

    suspend fun unlockStagedFile(
        stagedFile: File,
        sourceUri: Uri,
        displayName: String,
        password: String
    ): SessionOpenResult = withContext(Dispatchers.IO) {
        val sessionDir = stagedFile.parentFile ?: return@withContext SessionOpenResult.Error("임시 세션이 만료되었습니다.")
        openStagedFile(
            sessionDir = sessionDir,
            rawFile = stagedFile,
            sourceUri = sourceUri,
            displayName = displayName,
            password = password
        )
    }

    private fun openStagedFile(
        sessionDir: File,
        rawFile: File,
        sourceUri: Uri,
        displayName: String,
        password: String?
    ): SessionOpenResult {
        return try {
            val document = if (password != null) {
                PDDocument.load(rawFile, password)
            } else {
                PDDocument.load(rawFile)
            }

            document.use { doc ->
                val wasEncrypted = doc.isEncrypted
                val workingFile = if (wasEncrypted) {
                    val decrypted = File(sessionDir, "working_decrypted.pdf")
                    doc.isAllSecurityToBeRemoved = true
                    doc.save(decrypted)
                    // Remove encrypted source copy once decrypted working file is ready
                    rawFile.delete()
                    decrypted
                } else {
                    rawFile
                }

                val pageSizes = (0 until doc.numberOfPages).map { index ->
                    val page = doc.getPage(index)
                    val box = page.cropBox ?: page.mediaBox
                    val pdfRect = PdfRect(
                        left = box.lowerLeftX,
                        bottom = box.lowerLeftY,
                        right = box.upperRightX,
                        top = box.upperRightY
                    )
                    PdfCoordinateMapper.toVisualPageSize(pdfRect, page.rotation)
                }

                val session = PdfSession(
                    sessionDir = sessionDir,
                    workingFile = workingFile,
                    sourceUri = sourceUri,
                    displayName = displayName,
                    isEncryptedOriginally = wasEncrypted
                )
                val info = PdfDocumentInfo(
                    sourceUri = sourceUri.toString(),
                    displayName = displayName,
                    pageCount = doc.numberOfPages,
                    isEncrypted = wasEncrypted,
                    canOverwriteOriginal = SafFileHelper.canOverwrite(context, sourceUri),
                    pageSizes = pageSizes
                )
                SessionOpenResult.Opened(session = session, info = info)
            }
        } catch (_: InvalidPasswordException) {
            SessionOpenResult.PasswordRequired(
                sourceUri = sourceUri,
                displayName = displayName,
                stagedFile = rawFile,
                wrongPasswordAttempt = password != null
            )
        } catch (t: Throwable) {
            sessionDir.deleteRecursively()
            SessionOpenResult.Error("PDF를 열 수 없습니다: ${t.localizedMessage ?: "알 수 없는 오류"}")
        }
    }

    companion object {
        private const val SESSIONS_DIR_NAME = "pdf_sessions"

        fun cleanupStaleSessions(cacheDir: File) {
            runCatching {
                File(cacheDir, SESSIONS_DIR_NAME).deleteRecursively()
                File(cacheDir, "shared").deleteRecursively()
            }
        }
    }
}
