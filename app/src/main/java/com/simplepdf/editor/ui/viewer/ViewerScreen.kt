package com.simplepdf.editor.ui.viewer

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simplepdf.editor.data.storage.SafFileHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    pdfUri: Uri,
    viewModel: ViewerViewModel,
    autoEnableEditMode: Boolean = false,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var showSaveSheet by remember { mutableStateOf(false) }
    var showPageJumpDialog by remember { mutableStateOf(false) }
    var showUnsavedExitDialog by remember { mutableStateOf(false) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val requestNavigateBack: (Boolean) -> Unit = { handleSearchFirst ->
        when {
            handleSearchFirst && state.isSearchOpen -> viewModel.toggleSearch()
            state.hasUnsavedChanges -> showUnsavedExitDialog = true
            else -> onNavigateBack()
        }
    }

    BackHandler(enabled = true) {
        requestNavigateBack(true)
    }

    val saveCopyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { targetUri ->
        if (targetUri != null) {
            viewModel.saveCopyToUri(targetUri)
        }
    }

    LaunchedEffect(pdfUri) {
        viewModel.openDocument(pdfUri, autoEnableEditMode = autoEnableEditMode)
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    LaunchedEffect(state.pendingShareIntent) {
        val intent = state.pendingShareIntent ?: return@LaunchedEffect
        context.startActivity(intent)
        viewModel.consumeShareIntent()
    }

    LaunchedEffect(state.scrollToPageEvent) {
        val event = state.scrollToPageEvent ?: return@LaunchedEffect
        listState.animateScrollToItem(event.second)
        viewModel.consumeScrollEvent()
    }

    val currentVisiblePage by remember {
        derivedStateOf { listState.firstVisibleItemIndex + 1 }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (state.documentInfo != null &&
                !state.isLoading &&
                state.errorMessage == null &&
                state.hasSelectableText != false
            ) {
                when {
                    !state.isEditMode -> {
                        ExtendedFloatingActionButton(
                            onClick = viewModel::toggleEditMode,
                            icon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            text = { Text("텍스트 편집") }
                        )
                    }
                    state.hasUnsavedChanges -> {
                        ExtendedFloatingActionButton(
                            onClick = { showSaveSheet = true },
                            icon = { Icon(Icons.Outlined.Save, contentDescription = null) },
                            text = { Text("저장하기 (${state.patches.size}건)") }
                        )
                    }
                    else -> {
                        ExtendedFloatingActionButton(
                            onClick = viewModel::toggleEditMode,
                            icon = { Icon(Icons.Outlined.Check, contentDescription = null) },
                            text = { Text("편집 종료") }
                        )
                    }
                }
            }
        },
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { requestNavigateBack(false) }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "뒤로")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = state.documentInfo?.displayName ?: "PDF 불러오는 중...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (state.isEditMode) {
                                Text(
                                    text = "편집 모드 · 수정할 줄을 탭하세요",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    actions = {
                        if (state.documentInfo != null) {
                            if (state.isEditMode) {
                                IconButton(onClick = viewModel::undo, enabled = state.canUndo) {
                                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "실행 취소")
                                }
                                IconButton(onClick = viewModel::redo, enabled = state.canRedo) {
                                    Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "다시 실행")
                                }
                            }
                            IconButton(onClick = viewModel::toggleSearch) {
                                Icon(Icons.Outlined.Search, contentDescription = "검색")
                            }
                            IconButton(onClick = { showSaveSheet = true }) {
                                Icon(Icons.Outlined.Save, contentDescription = "저장 및 공유")
                            }
                        }
                    }
                )

                if (state.isSaving) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                // Search bar
                if (state.isSearchOpen) {
                    SearchBarRow(
                        query = state.searchQuery,
                        matchCount = state.searchMatches.size,
                        currentIndex = state.currentSearchIndex,
                        onQueryChange = viewModel::updateSearchQuery,
                        onPrev = { viewModel.navigateSearch(-1) },
                        onNext = { viewModel.navigateSearch(1) },
                        onClose = viewModel::toggleSearch
                    )
                }

                // Scanned / Image-only PDF notice banner
                if (state.hasSelectableText == false) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "텍스트 레이어가 없는 이미지(스캔) PDF입니다. 보기 전용으로 열렸습니다.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            when {
                state.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("PDF를 여는 중...")
                        }
                    }
                }

                state.errorMessage != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = state.errorMessage ?: "오류가 발생했습니다.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = onNavigateBack) {
                                Text("홈으로 돌아가기")
                            }
                        }
                    }
                }

                state.documentInfo != null -> {
                    val info = state.documentInfo!!
                    val activeSearchLineId = state.searchMatches
                        .getOrNull(state.currentSearchIndex)
                        ?.lineId

                    // Pinch-to-zoom wrapper that preserves single-finger vertical scrolling at 1x
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent()
                                        val pointerCount = event.changes.count { it.pressed }
                                        if (pointerCount >= 2) {
                                            val zoom = event.calculateZoom()
                                            val pan = event.calculatePan()
                                            val newScale = (zoomScale * zoom).coerceIn(1f, 4f)
                                            zoomScale = newScale
                                            if (newScale > 1.01f) {
                                                val maxX = size.width * (newScale - 1f) / 2f
                                                val maxY = size.height * (newScale - 1f) / 2f
                                                panOffset = Offset(
                                                    x = (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                                    y = (panOffset.y + pan.y).coerceIn(-maxY, maxY)
                                                )
                                            } else {
                                                panOffset = Offset.Zero
                                            }
                                            event.changes.forEach { it.consume() }
                                        } else if (zoomScale > 1.02f && pointerCount == 1) {
                                            val pan = event.calculatePan()
                                            if (pan.getDistance() > 1f) {
                                                val maxX = size.width * (zoomScale - 1f) / 2f
                                                val maxY = size.height * (zoomScale - 1f) / 2f
                                                panOffset = Offset(
                                                    x = (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                                    y = (panOffset.y + pan.y).coerceIn(-maxY, maxY)
                                                )
                                                event.changes.forEach { change ->
                                                    if (change.positionChange() != Offset.Zero) {
                                                        change.consume()
                                                    }
                                                }
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                },
                            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                count = info.pageCount,
                                key = { idx -> "${state.renderGeneration}_$idx" }
                            ) { pageIndex ->
                                val pageSize = info.pageSizes[pageIndex]
                                val pageLines = state.pageLines[pageIndex].orEmpty()
                                val pageMatches = remember(state.searchMatches, pageIndex) {
                                    state.searchMatches.filter { it.pageIndex == pageIndex }
                                }
                                PdfPageItem(
                                    pageIndex = pageIndex,
                                    pageSize = pageSize,
                                    renderGeneration = state.renderGeneration,
                                    lines = pageLines,
                                    patches = state.patches,
                                    searchMatches = pageMatches,
                                    activeSearchLineId = activeSearchLineId,
                                    isEditMode = state.isEditMode,
                                    renderPage = viewModel::renderPage,
                                    onLineTapped = { line, bmp ->
                                        viewModel.selectLineForEdit(line, bmp)
                                    }
                                )
                            }
                        }

                        // Bottom page indicator & zoom reset pill (aligned start to avoid FAB overlap)
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 16.dp, bottom = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = Color(0xCC1E293B),
                                contentColor = Color.White,
                                modifier = Modifier.clickable { showPageJumpDialog = true }
                            ) {
                                Text(
                                    text = "$currentVisiblePage / ${info.pageCount}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }

                            if (zoomScale > 1.05f) {
                                Surface(
                                    shape = RoundedCornerShape(24.dp),
                                    color = Color(0xCC1A56DB),
                                    contentColor = Color.White,
                                    modifier = Modifier.clickable {
                                        zoomScale = 1f
                                        panOffset = Offset.Zero
                                    }
                                ) {
                                    Text(
                                        text = "${(zoomScale * 100).toInt()}% 초기화",
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Password dialog
    val pwdPrompt = state.passwordPrompt
    if (pwdPrompt != null) {
        PasswordDialog(
            displayName = pwdPrompt.displayName,
            wrongPassword = pwdPrompt.wrongPasswordAttempt,
            onSubmit = viewModel::submitPassword,
            onCancel = {
                viewModel.cancelPasswordPrompt()
                onNavigateBack()
            }
        )
    }

    // Line edit bottom sheet
    val activeEdit = state.activeLineEdit
    if (activeEdit != null) {
        TextEditBottomSheet(
            activeEdit = activeEdit,
            onDismiss = viewModel::dismissLineEditor,
            onApply = viewModel::applyLineEdit
        )
    }

    // Page jump dialog
    if (showPageJumpDialog && state.documentInfo != null) {
        PageJumpDialog(
            currentPage = currentVisiblePage,
            pageCount = state.documentInfo!!.pageCount,
            onJump = { page ->
                showPageJumpDialog = false
                viewModel.jumpToPage(page)
            },
            onDismiss = { showPageJumpDialog = false }
        )
    }

    // Unsaved changes confirmation dialog
    if (showUnsavedExitDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedExitDialog = false },
            title = { Text("저장하지 않은 변경 사항") },
            text = { Text("편집한 내용이 아직 저장되지 않았습니다. 저장하지 않고 나가시겠습니까?") },
            confirmButton = {
                Button(
                    onClick = {
                        showUnsavedExitDialog = false
                        onNavigateBack()
                    }
                ) {
                    Text("나가기")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnsavedExitDialog = false }) {
                    Text("계속 편집")
                }
            }
        )
    }

    // One-handed Save & Share bottom sheet
    if (showSaveSheet && state.documentInfo != null) {
        val docInfo = state.documentInfo!!
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSaveSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (state.hasUnsavedChanges) {
                        "저장 및 공유 (${state.patches.size}건 수정됨)"
                    } else {
                        "저장 및 공유"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                SaveActionRow(
                    icon = Icons.Outlined.Save,
                    title = "사본으로 저장 (추천)",
                    subtitle = "원본을 그대로 두고 새 PDF 파일로 저장합니다.",
                    enabled = true,
                    onClick = {
                        showSaveSheet = false
                        saveCopyLauncher.launch(SafFileHelper.suggestCopyFileName(docInfo.displayName))
                    }
                )
                SaveActionRow(
                    icon = Icons.Outlined.Edit,
                    title = if (docInfo.canOverwriteOriginal) "원본 파일 덮어쓰기" else "원본 덮어쓰기 (읽기 전용)",
                    subtitle = if (docInfo.canOverwriteOriginal) {
                        if (state.hasUnsavedChanges) "열려 있는 원본 PDF 파일에 변경 내용을 직접 반영합니다." else "저장할 수정 내용이 없습니다."
                    } else {
                        "이 파일은 읽기 전용으로 열려 있어 사본으로 저장해 주세요."
                    },
                    enabled = docInfo.canOverwriteOriginal && state.hasUnsavedChanges,
                    onClick = {
                        showSaveSheet = false
                        viewModel.overwriteOriginal()
                    }
                )
                SaveActionRow(
                    icon = Icons.Outlined.Share,
                    title = "다른 앱으로 공유하기",
                    subtitle = "카카오톡, 메일, 클라우드 등으로 현재 PDF를 바로 보냅니다.",
                    enabled = true,
                    onClick = {
                        showSaveSheet = false
                        viewModel.shareCurrentPdf()
                    }
                )
            }
        }
    }
}

@Composable
private fun SaveActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (enabled) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 0.9f else 0.5f)
                )
            }
        }
    }
}

@Composable
private fun SearchBarRow(
    query: String,
    matchCount: Int,
    currentIndex: Int,
    onQueryChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("본문 단어 검색") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (matchCount > 0) "${currentIndex + 1}/$matchCount" else "0/0",
                style = MaterialTheme.typography.labelMedium
            )
            IconButton(onClick = onPrev, enabled = matchCount > 0) {
                Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "이전 결과")
            }
            IconButton(onClick = onNext, enabled = matchCount > 0) {
                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "다음 결과")
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = "검색 닫기")
            }
        }
    }
}

@Composable
private fun PageJumpDialog(
    currentPage: Int,
    pageCount: Int,
    onJump: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf(currentPage.toString()) }
    val parsed = input.toIntOrNull()
    val valid = parsed != null && parsed in 1..pageCount

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("페이지 이동") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.filter { ch -> ch.isDigit() } },
                label = { Text("페이지 번호 (1 ~ $pageCount)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = input.isNotEmpty() && !valid,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { if (parsed != null) onJump(parsed) },
                enabled = valid
            ) {
                Text("이동")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("취소")
            }
        }
    )
}
