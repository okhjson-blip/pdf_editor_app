package com.simplepdf.editor.ui.viewer

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.simplepdf.editor.data.pdf.PdfRenderEngine
import com.simplepdf.editor.data.pdf.PdfSession
import com.simplepdf.editor.data.pdf.PdfSessionManager
import com.simplepdf.editor.data.pdf.PdfTextExtractor
import com.simplepdf.editor.data.pdf.PdfTextWriter
import com.simplepdf.editor.data.pdf.SessionOpenResult
import com.simplepdf.editor.data.storage.RecentFilesRepository
import com.simplepdf.editor.data.storage.SafFileHelper
import com.simplepdf.editor.domain.UndoRedoManager
import com.simplepdf.editor.domain.model.EditableTextLine
import com.simplepdf.editor.domain.model.PdfDocumentInfo
import com.simplepdf.editor.domain.model.RecentFileItem
import com.simplepdf.editor.domain.model.SearchMatch
import com.simplepdf.editor.domain.model.TextEditPatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class PasswordPromptState(
    val sourceUri: Uri,
    val displayName: String,
    val stagedFile: File,
    val wrongPasswordAttempt: Boolean
)

data class ActiveLineEdit(
    val line: EditableTextLine,
    val initialText: String,
    val initialFontSizePt: Float,
    val initialTextColorArgb: Int,
    val sampledBgColorArgb: Int,
    val isCurrentlyDeleted: Boolean
)

data class ViewerUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val passwordPrompt: PasswordPromptState? = null,
    val documentInfo: PdfDocumentInfo? = null,
    val pageLines: Map<Int, List<EditableTextLine>> = emptyMap(),
    val hasSelectableText: Boolean? = null,
    val patches: Map<String, TextEditPatch> = emptyMap(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isEditMode: Boolean = false,
    val activeLineEdit: ActiveLineEdit? = null,
    val isSearchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchMatches: List<SearchMatch> = emptyList(),
    val currentSearchIndex: Int = -1,
    val scrollToPageEvent: Pair<Long, Int>? = null,
    val renderGeneration: Int = 0,
    val isSaving: Boolean = false,
    val snackbarMessage: String? = null,
    val pendingShareIntent: Intent? = null
) {
    val hasUnsavedChanges: Boolean get() = patches.isNotEmpty()
}

class ViewerViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val sessionManager = PdfSessionManager(appContext)
    private val textWriter = PdfTextWriter(appContext)
    private val recentRepo = RecentFilesRepository(appContext)
    private val undoRedo = UndoRedoManager()

    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var currentOpenedUri: Uri? = null
    private var pendingAutoEditMode: Boolean = false
    private var activeSession: PdfSession? = null
    private var renderEngine: PdfRenderEngine? = null
    private var textExtractor: PdfTextExtractor? = null
    private var extractionJob: Job? = null

    private val _uiState = MutableStateFlow(ViewerUiState())
    val uiState: StateFlow<ViewerUiState> = _uiState.asStateFlow()

    fun openDocument(uri: Uri, autoEnableEditMode: Boolean = false) {
        if (currentOpenedUri == uri && (activeSession != null || _uiState.value.passwordPrompt != null)) {
            return
        }
        currentOpenedUri = uri
        pendingAutoEditMode = autoEnableEditMode
        viewModelScope.launch {
            closeCurrentResources()
            _uiState.value = ViewerUiState(isLoading = true)

            when (val result = sessionManager.openUri(uri)) {
                is SessionOpenResult.Opened -> onSessionOpened(result.session, result.info)
                is SessionOpenResult.PasswordRequired -> {
                    _uiState.value = ViewerUiState(
                        isLoading = false,
                        passwordPrompt = PasswordPromptState(
                            sourceUri = result.sourceUri,
                            displayName = result.displayName,
                            stagedFile = result.stagedFile,
                            wrongPasswordAttempt = result.wrongPasswordAttempt
                        )
                    )
                }
                is SessionOpenResult.Error -> {
                    currentOpenedUri = null
                    pendingAutoEditMode = false
                    _uiState.value = ViewerUiState(
                        isLoading = false,
                        errorMessage = result.message
                    )
                }
            }
        }
    }

    fun closeDocument() {
        currentOpenedUri = null
        pendingAutoEditMode = false
        val job = extractionJob
        extractionJob = null
        job?.cancel()
        val engine = renderEngine
        val session = activeSession
        renderEngine = null
        activeSession = null
        textExtractor?.clearCache()
        textExtractor = null
        undoRedo.reset()
        _uiState.value = ViewerUiState(isLoading = false)
        cleanupScope.launch {
            runCatching { engine?.close() }
            runCatching { session?.close() }
        }
    }

    fun submitPassword(password: String) {
        val prompt = _uiState.value.passwordPrompt ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            when (
                val result = sessionManager.unlockStagedFile(
                    stagedFile = prompt.stagedFile,
                    sourceUri = prompt.sourceUri,
                    displayName = prompt.displayName,
                    password = password
                )
            ) {
                is SessionOpenResult.Opened -> onSessionOpened(result.session, result.info)
                is SessionOpenResult.PasswordRequired -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            passwordPrompt = prompt.copy(wrongPasswordAttempt = true)
                        )
                    }
                }
                is SessionOpenResult.Error -> {
                    _uiState.value = ViewerUiState(
                        isLoading = false,
                        errorMessage = result.message
                    )
                }
            }
        }
    }

    fun cancelPasswordPrompt() {
        val staged = _uiState.value.passwordPrompt?.stagedFile
        runCatching { staged?.parentFile?.deleteRecursively() }
        _uiState.update { it.copy(passwordPrompt = null) }
    }

    private suspend fun onSessionOpened(session: PdfSession, info: PdfDocumentInfo) {
        activeSession = session
        undoRedo.reset()

        val engine = runCatching { PdfRenderEngine(session.workingFile) }.getOrElse { err ->
            session.close()
            activeSession = null
            _uiState.value = ViewerUiState(
                isLoading = false,
                errorMessage = "PDF 렌더러 초기화 실패: ${err.localizedMessage ?: "파일 손상"}"
            )
            return
        }
        renderEngine = engine
        textExtractor = PdfTextExtractor(session.workingFile)

        _uiState.value = ViewerUiState(
            isLoading = false,
            documentInfo = info,
            hasSelectableText = null,
            renderGeneration = 1
        )

        // Record in recent files only when the URI can be reopened later
        if (SafFileHelper.hasPersistableReadPermission(appContext, session.sourceUri)) {
            recentRepo.recordOpened(
                RecentFileItem(
                    uriString = info.sourceUri,
                    displayName = info.displayName,
                    lastOpenedEpochMs = System.currentTimeMillis(),
                    pageCount = info.pageCount
                )
            )
        }

        // Extract text lines across all pages in background for editing, search, and scan detection
        startBackgroundTextExtraction(info.pageCount)
    }

    private fun startBackgroundTextExtraction(pageCount: Int) {
        extractionJob?.cancel()
        val extractor = textExtractor ?: return
        extractionJob = viewModelScope.launch {
            var anyTextFound = false
            val collected = mutableMapOf<Int, List<EditableTextLine>>()
            for (pageIndex in 0 until pageCount) {
                val lines = runCatching { extractor.extractPageLines(pageIndex) }.getOrDefault(emptyList())
                if (lines.isNotEmpty()) anyTextFound = true
                collected[pageIndex] = lines
                // Publish progressively so page 0 is ready immediately
                if (pageIndex == 0 || pageIndex % 4 == 0 || pageIndex == pageCount - 1) {
                    val snapshot = collected.toMap()
                    val shouldAutoEdit = anyTextFound && pendingAutoEditMode
                    if (shouldAutoEdit) {
                        pendingAutoEditMode = false
                    }
                    _uiState.update { state ->
                        val updatedMatches = computeSearchMatches(state.searchQuery, snapshot, state.patches)
                        state.copy(
                            pageLines = snapshot,
                            hasSelectableText = if (anyTextFound) true else if (pageIndex == pageCount - 1) false else state.hasSelectableText,
                            isEditMode = if (shouldAutoEdit) true else state.isEditMode,
                            snackbarMessage = if (shouldAutoEdit) {
                                "체험 문서가 열렸습니다. 파란 점선 줄을 탭해 수정해 보세요!"
                            } else {
                                state.snackbarMessage
                            },
                            searchMatches = updatedMatches,
                            currentSearchIndex = adjustSearchIndex(state.currentSearchIndex, updatedMatches.size)
                        )
                    }
                }
            }
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        return renderEngine?.renderPage(pageIndex, targetWidthPx)
    }

    fun toggleEditMode() {
        _uiState.update { state ->
            if (state.hasSelectableText == false && !state.isEditMode) {
                state.copy(snackbarMessage = "텍스트 레이어가 없는 이미지(스캔) PDF는 편집할 수 없습니다.")
            } else {
                val nextEditMode = !state.isEditMode
                state.copy(
                    isEditMode = nextEditMode,
                    snackbarMessage = if (nextEditMode && state.snackbarMessage == null) {
                        "파란 점선으로 표시된 줄을 탭해 수정하세요."
                    } else {
                        state.snackbarMessage
                    }
                )
            }
        }
    }

    fun selectLineForEdit(line: EditableTextLine, pageBitmap: Bitmap?) {
        val state = _uiState.value
        val existingPatch = state.patches[line.id]
        val (sampledFg, sampledBg) = if (pageBitmap != null && renderEngine != null) {
            renderEngine!!.sampleLineColors(pageBitmap, line.normalizedBounds)
        } else {
            line.estimatedTextColorArgb to line.estimatedBgColorArgb
        }

        val activeEdit = ActiveLineEdit(
            line = line.copy(
                estimatedTextColorArgb = sampledFg,
                estimatedBgColorArgb = sampledBg
            ),
            initialText = existingPatch?.newText ?: line.text,
            initialFontSizePt = existingPatch?.fontSizePt ?: line.fontSizePt,
            initialTextColorArgb = existingPatch?.textColorArgb ?: sampledFg,
            sampledBgColorArgb = existingPatch?.bgColorArgb ?: sampledBg,
            isCurrentlyDeleted = existingPatch?.isDeleted ?: false
        )
        _uiState.update { it.copy(activeLineEdit = activeEdit) }
    }

    fun dismissLineEditor() {
        _uiState.update { it.copy(activeLineEdit = null) }
    }

    fun applyLineEdit(
        newText: String,
        fontSizePt: Float,
        textColorArgb: Int,
        isDeleted: Boolean
    ) {
        val active = _uiState.value.activeLineEdit ?: return
        val nextPatches = undoRedo.current.toMutableMap()

        val isUnchangedFromOriginal = !isDeleted &&
            newText == active.line.text &&
            kotlin.math.abs(fontSizePt - active.line.fontSizePt) < 0.25f &&
            textColorArgb == active.line.estimatedTextColorArgb

        if (isUnchangedFromOriginal) {
            nextPatches.remove(active.line.id)
        } else {
            nextPatches[active.line.id] = TextEditPatch(
                lineId = active.line.id,
                pageIndex = active.line.pageIndex,
                originalLine = active.line,
                newText = newText,
                isDeleted = isDeleted,
                fontSizePt = fontSizePt.coerceIn(6f, 96f),
                textColorArgb = textColorArgb,
                bgColorArgb = active.sampledBgColorArgb
            )
        }

        undoRedo.commit(nextPatches)
        syncPatchState(closeEditor = true)
    }

    fun undo() {
        undoRedo.undo()
        syncPatchState(closeEditor = false)
    }

    fun redo() {
        undoRedo.redo()
        syncPatchState(closeEditor = false)
    }

    private fun syncPatchState(closeEditor: Boolean) {
        val currentPatches = undoRedo.current
        _uiState.update { state ->
            val updatedMatches = computeSearchMatches(state.searchQuery, state.pageLines, currentPatches)
            state.copy(
                patches = currentPatches,
                canUndo = undoRedo.canUndo,
                canRedo = undoRedo.canRedo,
                activeLineEdit = if (closeEditor) null else state.activeLineEdit,
                searchMatches = updatedMatches,
                currentSearchIndex = adjustSearchIndex(state.currentSearchIndex, updatedMatches.size)
            )
        }
    }

    fun toggleSearch() {
        _uiState.update { state ->
            val nextOpen = !state.isSearchOpen
            if (!nextOpen) {
                state.copy(
                    isSearchOpen = false,
                    searchQuery = "",
                    searchMatches = emptyList(),
                    currentSearchIndex = -1
                )
            } else {
                state.copy(isSearchOpen = true)
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { state ->
            val matches = computeSearchMatches(query, state.pageLines, state.patches)
            val nextIdx = if (matches.isNotEmpty()) 0 else -1
            val scrollEvent = matches.getOrNull(nextIdx)?.let { System.nanoTime() to it.pageIndex }
            state.copy(
                searchQuery = query,
                searchMatches = matches,
                currentSearchIndex = nextIdx,
                scrollToPageEvent = scrollEvent ?: state.scrollToPageEvent
            )
        }
    }

    fun navigateSearch(delta: Int) {
        _uiState.update { state ->
            if (state.searchMatches.isEmpty()) return@update state
            val size = state.searchMatches.size
            val nextIdx = ((state.currentSearchIndex + delta) % size + size) % size
            val page = state.searchMatches[nextIdx].pageIndex
            state.copy(
                currentSearchIndex = nextIdx,
                scrollToPageEvent = System.nanoTime() to page
            )
        }
    }

    fun jumpToPage(oneBasedPage: Int) {
        val count = _uiState.value.documentInfo?.pageCount ?: return
        val index = (oneBasedPage - 1).coerceIn(0, count - 1)
        _uiState.update { it.copy(scrollToPageEvent = System.nanoTime() to index) }
    }

    fun consumeScrollEvent() {
        _uiState.update { it.copy(scrollToPageEvent = null) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun consumeShareIntent() {
        _uiState.update { it.copy(pendingShareIntent = null) }
    }

    fun saveCopyToUri(targetUri: Uri) {
        val session = activeSession ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val preparedResult = prepareOutputPdf(session, "copy_output.pdf")
            val copyResult = preparedResult.fold(
                onSuccess = { outFile ->
                    try {
                        SafFileHelper.copyFileToUri(appContext, outFile, targetUri)
                    } finally {
                        if (outFile != session.workingFile) {
                            runCatching { outFile.delete() }
                        }
                    }
                },
                onFailure = { Result.failure(it) }
            )
            _uiState.update { state ->
                state.copy(
                    isSaving = false,
                    snackbarMessage = if (copyResult.isSuccess) {
                        "사본으로 저장되었습니다."
                    } else {
                        "사본 저장 실패: ${copyResult.exceptionOrNull()?.localizedMessage ?: "오류"}"
                    }
                )
            }
        }
    }

    fun overwriteOriginal() {
        val session = activeSession ?: return
        val info = _uiState.value.documentInfo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val preparedResult = prepareOutputPdf(session, "overwrite_output.pdf")
            val writeResult = preparedResult.fold(
                onSuccess = { outFile ->
                    val copied = SafFileHelper.copyFileToUri(appContext, outFile, session.sourceUri)
                    if (copied.isSuccess) {
                        // Replace working copy with newly saved file so renderer reflects committed edits
                        reloadWorkingFile(session, outFile, info)
                    } else if (outFile != session.workingFile) {
                        runCatching { outFile.delete() }
                    }
                    copied
                },
                onFailure = { Result.failure(it) }
            )

            _uiState.update { state ->
                state.copy(
                    isSaving = false,
                    snackbarMessage = if (writeResult.isSuccess) {
                        "원본 파일에 저장되었습니다."
                    } else {
                        "원본 덮어쓰기 권한이 없습니다. '사본 저장'을 이용해 주세요."
                    }
                )
            }
        }
    }

    fun shareCurrentPdf() {
        val session = activeSession ?: return
        val info = _uiState.value.documentInfo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val preparedResult = prepareOutputPdf(session, "share_output.pdf")
            val intentResult = preparedResult.fold(
                onSuccess = { outFile ->
                    try {
                        val shareName = if (_uiState.value.hasUnsavedChanges) {
                            SafFileHelper.suggestCopyFileName(info.displayName)
                        } else {
                            info.displayName
                        }
                        SafFileHelper.createShareIntent(appContext, outFile, shareName)
                    } finally {
                        if (outFile != session.workingFile) {
                            runCatching { outFile.delete() }
                        }
                    }
                },
                onFailure = { Result.failure(it) }
            )
            _uiState.update { state ->
                state.copy(
                    isSaving = false,
                    pendingShareIntent = intentResult.getOrNull(),
                    snackbarMessage = if (intentResult.isFailure) {
                        "공유 준비 실패: ${intentResult.exceptionOrNull()?.localizedMessage ?: "오류"}"
                    } else {
                        state.snackbarMessage
                    }
                )
            }
        }
    }

    private suspend fun prepareOutputPdf(session: PdfSession, fileName: String): Result<File> {
        val currentPatches = undoRedo.current.values
        if (currentPatches.isEmpty()) {
            return Result.success(session.workingFile)
        }
        val target = File(session.sessionDir, fileName)
        return textWriter.writePatchedPdf(
            sourcePdf = session.workingFile,
            outputPdf = target,
            patches = currentPatches
        )
    }

    private suspend fun reloadWorkingFile(session: PdfSession, newPdfFile: File, info: PdfDocumentInfo) {
        extractionJob?.cancel()
        renderEngine?.close()
        newPdfFile.copyTo(session.workingFile, overwrite = true)
        newPdfFile.delete()

        renderEngine = PdfRenderEngine(session.workingFile)
        textExtractor = PdfTextExtractor(session.workingFile)
        undoRedo.reset()

        _uiState.update { state ->
            state.copy(
                patches = emptyMap(),
                canUndo = false,
                canRedo = false,
                pageLines = emptyMap(),
                renderGeneration = state.renderGeneration + 1
            )
        }
        startBackgroundTextExtraction(info.pageCount)
    }

    private fun computeSearchMatches(
        query: String,
        pageLines: Map<Int, List<EditableTextLine>>,
        patches: Map<String, TextEditPatch>
    ): List<SearchMatch> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()

        val matches = mutableListOf<SearchMatch>()
        for ((pageIndex, lines) in pageLines.toSortedMap()) {
            for (line in lines) {
                val patch = patches[line.id]
                if (patch?.isDeleted == true) continue
                val effectiveText = patch?.newText ?: line.text
                if (effectiveText.contains(trimmed, ignoreCase = true)) {
                    matches.add(
                        SearchMatch(
                            pageIndex = pageIndex,
                            lineId = line.id,
                            normalizedBounds = line.normalizedBounds,
                            previewText = effectiveText
                        )
                    )
                }
            }
        }
        return matches
    }

    private fun adjustSearchIndex(currentIdx: Int, newSize: Int): Int {
        if (newSize == 0) return -1
        return if (currentIdx in 0 until newSize) currentIdx else 0
    }

    private suspend fun closeCurrentResources() {
        extractionJob?.cancel()
        extractionJob = null
        renderEngine?.close()
        renderEngine = null
        textExtractor?.clearCache()
        textExtractor = null
        activeSession?.close()
        activeSession = null
        undoRedo.reset()
    }

    override fun onCleared() {
        super.onCleared()
        extractionJob?.cancel()
        extractionJob = null
        val engine = renderEngine
        val session = activeSession
        renderEngine = null
        activeSession = null
        textExtractor?.clearCache()
        textExtractor = null
        currentOpenedUri = null
        cleanupScope.launch {
            runCatching { engine?.close() }
            runCatching { session?.close() }
        }
    }
}
