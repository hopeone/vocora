package com.hopeone.memora.ui

import android.Manifest
import androidx.compose.foundation.BorderStroke
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hopeone.memora.R
import com.hopeone.memora.data.Memo
import com.hopeone.memora.data.MemoDao
import com.hopeone.memora.speech.KoreanSpeechRecognizer
import kotlinx.coroutines.launch

private enum class SpeechState { Idle, Listening, Processing }

/** 검색과 메모 편집 상태를 관리하고 음성인식 결과를 편집창에 전달한다. */
@Composable
fun MemoScreen(
    dao: MemoDao,
    widgetSpeechPending: Boolean,
    onWidgetSpeechHandled: () -> Unit,
    onOpenSettings: (() -> Unit)?
) {
    val context = LocalContext.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val speech = remember(context) { KoreanSpeechRecognizer(context) }
    val scope = rememberCoroutineScope()
    val allMemos by remember(dao) { dao.observeAll() }.collectAsStateWithLifecycle(initialValue = null)
    var query by rememberSaveable { mutableStateOf("") }
    val visibleMemos = remember(allMemos, query) {
        allMemos?.filter { it.content.contains(query.trim(), ignoreCase = true) }
    }
    val (activeMemos, completedMemos) = remember(visibleMemos) {
        visibleMemos.orEmpty().partition { !it.completed }
    }
    val listState = rememberLazyListState()
    // 새 메모가 Room 목록에 실제 반영된 후에만 맨 위로 이동한다.
    var pendingScrollKey by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(pendingScrollKey, activeMemos) {
        val key = pendingScrollKey ?: return@LaunchedEffect
        if (activeMemos.any { it.backupKey == key }) {
            listState.scrollToItem(0)
            pendingScrollKey = null
        }
    }
    val snackbar = remember { SnackbarHostState() }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    // 미리보기는 현재 세션에서만 사용하고 편집창에는 최종 결과만 전달한다.
    var preview by remember { mutableStateOf("") }
    var speechState by remember { mutableStateOf(SpeechState.Idle) }
    var speechError by remember { mutableStateOf<String?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var writeError by remember { mutableStateOf<String?>(null) }

    fun openEditor(memo: Memo? = null, content: String = "") {
        editingId = memo?.id
        draft = memo?.content ?: content
        writeError = null
    }

    fun startSpeech() {
        preview = ""
        speechState = SpeechState.Listening
        speech.start(
            onPartial = { preview = it },
            onProcessing = { speechState = SpeechState.Processing },
            onResult = {
                speechState = SpeechState.Idle
                openEditor(content = it)
            },
            onError = {
                speechState = SpeechState.Idle
                speechError = it
            }
        )
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) startSpeech() else permissionDenied = true
    }

    fun requestSpeech() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) startSpeech() else permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    LifecycleStartEffect(speech) {
        onStopOrDispose {
            speech.cancel()
            speechState = SpeechState.Idle
        }
    }

    // 편집 중이면 초안을 보존하고 기존 창을 닫은 뒤 위젯 요청을 처리한다.
    LaunchedEffect(widgetSpeechPending, lifecycleState, draft, deleteId, speechState, speechError, permissionDenied) {
        if (widgetSpeechPending && lifecycleState == Lifecycle.State.RESUMED && draft == null && deleteId == null &&
            speechState == SpeechState.Idle && speechError == null && !permissionDenied
        ) {
            onWidgetSpeechHandled()
            requestSpeech()
        }
    }

    fun write(action: suspend () -> Unit, onSuccess: () -> Unit = {}) {
        if (writing) return
        writing = true
        writeError = null
        scope.launch {
            try {
                action()
                onSuccess()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val message = "변경 사항을 저장하지 못했습니다. 다시 시도해 주세요."
                writeError = message
                if (draft == null && deleteId == null) scope.launch { snackbar.showSnackbar(message) }
            } finally {
                writing = false
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing.union(WindowInsets.ime),
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            FloatingActionButton(
                onClick = ::requestSpeech,
                modifier = Modifier.size(72.dp),
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(painterResource(R.drawable.ic_mic), "음성 메모 추가", Modifier.size(32.dp))
            }
        }
    ) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "구매 위시리스트",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    FilledTonalIconButton(onClick = { openEditor() }) {
                        Icon(painterResource(R.drawable.ic_add), "키보드로 메모 추가")
                    }
                    if (onOpenSettings != null) {
                        IconButton(onClick = onOpenSettings) {
                            Icon(painterResource(R.drawable.ic_settings), "설정")
                        }
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    placeholder = { Text("메모 검색") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        { IconButton(onClick = { query = "" }) {
                            Icon(painterResource(R.drawable.ic_close), "검색어 지우기")
                        } }
                    } else null,
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    )
                )
                val memos = visibleMemos
                if (memos == null || memos.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(horizontal = 24.dp).padding(bottom = 92.dp),
                        contentAlignment = Alignment.Center) {
                        if (memos == null) {
                            CircularProgressIndicator(Modifier.size(28.dp))
                        } else {
                            Text(
                                if (query.isBlank()) "마이크 또는 추가 버튼으로 첫 메모를 남겨보세요."
                                else "검색 결과가 없습니다.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                } else {
                    val row: @Composable (Memo) -> Unit = { memo ->
                        MemoRow(
                            memo = memo,
                            onEdit = { openEditor(memo) },
                            onToggle = { write(action = { dao.setCompleted(memo.id, !memo.completed) }) },
                            onDelete = {
                                writeError = null
                                deleteId = memo.id
                            }
                        )
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.testTag("memo-list"),
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 108.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(activeMemos, key = { it.id }) { row(it) }
                        if (completedMemos.isNotEmpty()) {
                            item(key = "completed-heading") { CompletedHeading() }
                            items(completedMemos, key = { it.id }) { row(it) }
                        }
                    }
                }
            }
        }
    }

    if (speechState != SpeechState.Idle) {
        fun cancelSpeech() {
            speech.cancel()
            speechState = SpeechState.Idle
        }
        AlertDialog(
            onDismissRequest = ::cancelSpeech,
            title = { Text(if (speechState == SpeechState.Listening) "듣고 있어요" else "음성을 변환하는 중") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(
                        preview.ifBlank {
                            if (speechState == SpeechState.Listening) "메모할 내용을 말해 주세요."
                            else "잠시만 기다려 주세요."
                        },
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            confirmButton = { TextButton(onClick = ::cancelSpeech) { Text("취소") } }
        )
    }

    speechError?.let { error ->
        AlertDialog(
            onDismissRequest = { speechError = null },
            title = { Text("음성인식 안내") },
            text = { Text(error) },
            confirmButton = { TextButton(onClick = {
                speechError = null
                requestSpeech()
            }) { Text("다시 시도") } },
            dismissButton = { TextButton(onClick = { speechError = null }) { Text("닫기") } }
        )
    }

    if (permissionDenied) {
        AlertDialog(
            onDismissRequest = { permissionDenied = false },
            title = { Text("마이크 권한 필요") },
            text = { Text("음성 메모를 사용하려면 앱 설정에서 마이크 권한을 허용해 주세요.") },
            confirmButton = { TextButton(onClick = {
                permissionDenied = false
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)))
            }) { Text("앱 설정") } },
            dismissButton = { TextButton(onClick = { permissionDenied = false }) { Text("닫기") } }
        )
    }

    draft?.let { content ->
        MemoEditor(
            content = content,
            editing = editingId != null,
            writing = writing,
            error = writeError,
            onChange = { draft = it },
            onDismiss = { if (!writing) draft = null },
            onSave = {
                val id = editingId
                val trimmed = content.trim()
                val newMemo = if (id == null) Memo(content = trimmed) else null
                write(
                    action = { if (newMemo != null) dao.insert(newMemo) else dao.edit(requireNotNull(id), trimmed) },
                    onSuccess = {
                        draft = null
                        if (newMemo != null) {
                            // 검색 조건에 가려지지 않도록 새 등록 시에만 검색을 초기화한다.
                            query = ""
                            pendingScrollKey = newMemo.backupKey
                        }
                    }
                )
            }
        )
    }

    deleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { if (!writing) deleteId = null },
            title = { Text("메모를 삭제할까요?") },
            text = { Text(writeError ?: "삭제한 메모는 복구할 수 없어요.") },
            confirmButton = {
                TextButton(enabled = !writing, onClick = {
                    write(action = { dao.delete(id) }, onSuccess = { deleteId = null })
                }) { Text("삭제", color = if (!writing) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified) }
            },
            dismissButton = { TextButton(enabled = !writing, onClick = { deleteId = null }) { Text("취소") } }
        )
    }
}

/** 일반 메모와 완료된 메모 사이에 구분선을 표시한다. */
@Composable
private fun CompletedHeading() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("이전 메모", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(Modifier.weight(1f))
    }
}

/** 완료 체크와 본문을 별도 동작으로 제공하고 길게 누르면 삭제 메뉴를 연다. */
@Composable
private fun MemoRow(memo: Memo, onEdit: () -> Unit, onToggle: () -> Unit, onDelete: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val timestamp = remember(memo.createdAt) { DateFormat.format("yyyy.MM.dd HH:mm", memo.createdAt).toString() }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconToggleButton(checked = memo.completed, onCheckedChange = { onToggle() }) {
                    Icon(
                        painterResource(if (memo.completed) R.drawable.ic_check_circle else R.drawable.ic_circle_outline),
                        if (memo.completed) "완료 해제" else "완료 표시",
                        tint = if (memo.completed) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(
                    Modifier.weight(1f)
                        .combinedClickable(onClick = onEdit, onLongClick = { menuOpen = true }, onLongClickLabel = "메모 메뉴")
                        .padding(end = 18.dp, top = 15.dp, bottom = 15.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(memo.content.lineSequence().first(), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (memo.completed) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface,
                        textDecoration = if (memo.completed) TextDecoration.LineThrough else null)
                    Text(timestamp, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("삭제") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                    onClick = { menuOpen = false; onDelete() }
                )
            }
        }
    }
}
