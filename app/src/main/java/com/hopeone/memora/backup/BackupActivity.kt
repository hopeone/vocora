package com.hopeone.memora.backup

import android.accounts.AccountManager
import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.hopeone.memora.BuildConfig
import com.hopeone.memora.data.MemoDao
import com.hopeone.memora.data.MemoDatabase
import com.hopeone.memora.ui.theme.MemoraTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 로그인과 사용자가 선택한 수동 Drive 작업을 별도 설정 화면에서 처리한다. */
class BackupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val dao = MemoDatabase.open(applicationContext).memos()
        val account = GoogleBackupAccount(this)
        val prefs = getSharedPreferences("drive_session", MODE_PRIVATE)
        setContent {
            MemoraTheme {
                BackupSettings(dao, account, prefs, onBack = ::finish)
            }
        }
    }
}

private enum class DriveAction(val failure: String) {
    Connect("Google Drive에 연결하지 못했습니다."),
    Refresh("마지막 백업 시각을 확인하지 못했습니다."),
    Backup("백업에 실패했습니다."),
    Browse("복원할 백업을 불러오지 못했습니다."),
    Restore("복원에 실패했습니다.")
}

/** Drive 작업은 한 번에 하나씩 실행하며, 승인 화면을 거쳐도 선택한 작업을 유지한다. */
@Composable
private fun BackupSettings(
    dao: MemoDao,
    google: GoogleBackupAccount,
    prefs: android.content.SharedPreferences,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val deviceModel = Build.MODEL.ifBlank { "알 수 없는 모델" }
    // 기기 이름은 계정 연결 해제와 무관하게 이 기기에 저장합니다.
    var deviceName by remember { mutableStateOf(prefs.getString("deviceName", null) ?: deviceModel) }
    var deviceNameDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<ReleaseUpdate?>(null) }
    var releaseAccessRequired by rememberSaveable { mutableStateOf(false) }
    var updateMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var email by remember { mutableStateOf(prefs.getString("account", null)) }
    var lastBackup by remember { mutableLongStateOf(prefs.getLong("lastBackup", 0)) }
    var busy by remember { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<DriveAction?>(null) }
    var connectingEmail by rememberSaveable { mutableStateOf<String?>(null) }
    var choosingAccount by rememberSaveable { mutableStateOf(false) }
    var restoreId by rememberSaveable { mutableStateOf<String?>(null) }
    var snapshots by remember { mutableStateOf<List<DriveSnapshot>?>(null) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val running = busy || pending != null || choosingAccount

    fun updateLastBackup(value: Long) {
        lastBackup = value
        prefs.edit().putLong("lastBackup", value).apply()
    }

    fun reportFailure(stage: String, summary: String, error: Exception) {
        val detail = (error as? DriveRequestException)?.let {
            when (it.status) {
                401, 403 -> " 인증 초기화 후 계정을 다시 연결해 주세요. 문제가 계속되면 Drive API 설정을 확인해 주세요."
                404 -> " 해당 백업을 찾을 수 없습니다."
                429 -> " 잠시 후 다시 시도해 주세요."
                else -> ""
            }
        } ?: if (error is com.google.android.gms.common.api.ApiException) {
            val guidance = when (error.statusCode) {
                7 -> " 네트워크 연결을 확인해 주세요."
                8 -> " Google Play 서비스 내부 오류입니다. 반복되면 Android OAuth 클라이언트와 Drive API 설정을 확인해 주세요."
                10 -> " Google Cloud의 Android OAuth 패키지명과 릴리스 서명 SHA-1을 확인해 주세요."
                13, 16 -> " Google Play 서비스에서 권한 요청을 완료하지 못했습니다."
                else -> " Google 계정과 앱의 OAuth 설정을 확인해 주세요."
            }
            " Google 오류 코드 ${error.statusCode}.$guidance"
        } else ""
        val code = (error as? com.google.android.gms.common.api.ApiException)?.statusCode
            ?: (error as? DriveRequestException)?.status
        android.util.Log.w("VocoraAuth", "stage=$stage type=${error.javaClass.simpleName} code=$code")
        message = summary + detail
    }

    suspend fun execute(action: DriveAction, result: com.google.android.gms.auth.api.identity.AuthorizationResult) {
        val token = result.accessToken
        if (token.isNullOrBlank() || GoogleBackupAccount.DRIVE_SCOPE !in result.grantedScopes.orEmpty()) {
            message = "Google Drive 접근을 허용해 주세요."
            return
        }
        val drive = DriveBackup(token)
        try {
            when (action) {
                DriveAction.Backup -> {
                    val memos = dao.snapshot()
                    if (memos.isEmpty()) {
                        message = "백업할 메모가 없습니다."
                        return
                    }
                    val info = BackupInfo(deviceName, deviceModel, memos.size, BuildConfig.VERSION_NAME)
                    updateLastBackup(drive.upload(memos, info).createdAt)
                    message = "메모 ${memos.size}개를 백업했습니다."
                }
                DriveAction.Connect, DriveAction.Refresh, DriveAction.Browse -> {
                    val files = drive.list()
                    // Drive 조회가 성공한 뒤에만 계정을 연결 상태로 저장합니다.
                    if (action == DriveAction.Connect) {
                        val selected = checkNotNull(connectingEmail)
                        prefs.edit().putString("account", selected).apply()
                        email = selected
                        message = "Google Drive에 연결했습니다."
                    }
                    updateLastBackup(files.firstOrNull()?.createdAt ?: 0)
                    if (action == DriveAction.Browse) {
                        if (files.isEmpty()) message = "이 계정에서 저장된 백업을 찾지 못했습니다."
                        else snapshots = files
                    }
                }
                DriveAction.Restore -> {
                    val id = checkNotNull(restoreId)
                    val memos = drive.download(id)
                    val added = dao.restoreMissing(memos).count { it != -1L }
                    message = "메모 ${added}개를 복원했습니다. 기존 메모 ${memos.size - added}개는 유지했습니다."
                }
            }
        } catch (error: DriveRequestException) {
            if (error.status == 401 || error.status == 403) {
                try {
                    google.clearToken(token)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // 원래 Drive 오류를 표시한다.
                }
            }
            throw error
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { response ->
        val action = pending ?: return@rememberLauncherForActivityResult
        pending = null
        val data = response.data
        busy = true
        scope.launch {
            try {
                // RESULT_CANCELED에도 Google 오류 코드가 담길 수 있으므로 응답을 먼저 해석합니다.
                val result = data?.let(google::readResult)
                if (response.resultCode == Activity.RESULT_OK && result != null) execute(action, result)
                else {
                    android.util.Log.w("VocoraAuth", "stage=consent result=${response.resultCode} hasData=${data != null}")
                    message = "Google Drive 권한 승인 응답을 받지 못했습니다."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportFailure("consent.${action.name}", action.failure, error)
            } finally {
                restoreId = null
                connectingEmail = null
                busy = false
            }
        }
    }

    suspend fun authorize(action: DriveAction, selectedEmail: String) {
        try {
            val result = google.authorize(selectedEmail)
            val resolution = result.pendingIntent
            if (result.hasResolution() && resolution != null) {
                pending = action
                consent.launch(IntentSenderRequest.Builder(resolution.intentSender).build())
            } else {
                execute(action, result)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            pending = null
            reportFailure("request.${action.name}", action.failure, error)
        } finally {
            if (pending == null) {
                restoreId = null
                connectingEmail = null
            }
        }
    }

    val accountPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { response ->
        choosingAccount = false
        val selected = response.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        if (response.resultCode != Activity.RESULT_OK || selected.isNullOrBlank()) {
            android.util.Log.w("VocoraAuth", "stage=accountPicker result=${response.resultCode} hasAccount=${!selected.isNullOrBlank()}")
            message = "Google 계정 선택을 완료하지 못했습니다. 기기에 Google 계정이 등록되어 있는지 확인해 주세요."
        } else {
            connectingEmail = selected
            busy = true
            scope.launch {
                try {
                    authorize(DriveAction.Connect, selected)
                } finally {
                    busy = false
                }
            }
        }
    }

    fun run(action: DriveAction, snapshot: DriveSnapshot? = null) {
        val selectedEmail = email ?: return
        if (running) return
        restoreId = snapshot?.id
        busy = true
        scope.launch {
            try {
                authorize(action, selectedEmail)
            } finally {
                busy = false
            }
        }
    }

    fun disconnect(reset: Boolean) {
        val selectedEmail = email ?: return
        if (running) return
        busy = true
        scope.launch {
            try {
                google.signOut(selectedEmail, reset)
                message = if (reset) "인증 정보를 초기화했습니다. Google 계정을 다시 연결해 주세요." else "Google 계정 연결을 해제했습니다."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val stage = if (reset) "reset" else "disconnect"
                reportFailure(stage, "앱의 연결 정보를 해제했습니다. Google 인증 작업은 완료하지 못했습니다.", error)
            } finally {
                prefs.edit().remove("account").remove("lastBackup").apply()
                email = null
                lastBackup = 0
                snapshots = null
                busy = false
            }
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TextButton(onClick = onBack) { Text("뒤로") }
            Text("설정", style = MaterialTheme.typography.headlineMedium)
            Text("현재 버전 ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(enabled = !running, onClick = {
                busy = true
                scope.launch {
                    try {
                        if (ReleaseUpdates.usesPlayStore(context)) ReleaseUpdates.openPlayStore(context)
                        else {
                            update = ReleaseUpdates.latest()
                            if (update == null) updateMessage = "현재 최신 버전을 사용 중입니다."
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: ReleaseAccessException) {
                        releaseAccessRequired = true
                    } catch (_: Exception) {
                        updateMessage = "업데이트를 확인하지 못했습니다. 연결 상태를 확인해 주세요."
                    } finally {
                        busy = false
                    }
                }
            }) { Text("업데이트 확인") }
            HorizontalDivider()
            Text("기기 이름", style = MaterialTheme.typography.titleMedium)
            TextButton(enabled = !running, onClick = { deviceNameDraft = deviceName }) { Text(deviceName) }
            HorizontalDivider()
            Text("Google Drive 백업", style = MaterialTheme.typography.titleLarge)
            val selectedEmail = email
            if (selectedEmail == null) {
                Button(enabled = !running, onClick = {
                    try {
                        choosingAccount = true
                        accountPicker.launch(google.chooseAccount())
                    } catch (error: Exception) {
                        choosingAccount = false
                        reportFailure("accountPicker", DriveAction.Connect.failure, error)
                    }
                }) { Text("Google 계정 연결") }
            } else {
                Text(selectedEmail, style = MaterialTheme.typography.bodyLarge)
                TextButton(enabled = !running, onClick = { disconnect(false) }) { Text("연결 해제") }
                TextButton(enabled = !running, onClick = { disconnect(true) }) { Text("인증 초기화") }
            }
            HorizontalDivider()
            Text(
                if (lastBackup == 0L) "마지막 백업 시각 확인 필요" else "마지막 백업  ${formatBackupDate(lastBackup)}",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
            )
            TextButton(enabled = !running && selectedEmail != null, onClick = { run(DriveAction.Refresh) }) {
                Text("백업 시각 확인")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(enabled = !running && selectedEmail != null, onClick = { run(DriveAction.Backup) }) {
                    Text("백업 만들기")
                }
                OutlinedButton(enabled = !running && selectedEmail != null, onClick = { run(DriveAction.Browse) }) {
                    Text("백업에서 복원")
                }
            }
            Text("백업과 복원은 버튼을 눌렀을 때 실행됩니다.", style = MaterialTheme.typography.bodyMedium)
            if (running) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).size(24.dp))
        }
    }

    deviceNameDraft?.let { draft ->
        val name = draft.trim()
        AlertDialog(
            onDismissRequest = { deviceNameDraft = null },
            title = { Text("기기 이름") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { deviceNameDraft = it },
                    label = { Text("기기 이름") },
                    singleLine = true,
                    supportingText = { Text("백업 목록에 표시됩니다. 최대 40자까지 입력할 수 있습니다.") }
                )
            },
            confirmButton = {
                TextButton(enabled = name.isNotEmpty() && name.length <= 40, onClick = {
                    prefs.edit().putString("deviceName", name).apply()
                    deviceName = name
                    deviceNameDraft = null
                }) { Text("저장") }
            },
            dismissButton = { TextButton(onClick = { deviceNameDraft = null }) { Text("취소") } }
        )
    }

    update?.let { release ->
        AlertDialog(
            onDismissRequest = { update = null },
            title = { Text("새 업데이트가 있습니다") },
            text = { Text("${release.version} APK를 다운로드하고 Android 설치 화면에서 업데이트하시겠습니까?") },
            confirmButton = {
                Button(onClick = {
                    if (!running) {
                        busy = true
                        scope.launch {
                            try {
                                if (ReleaseUpdates.install(context, release)) update = null

                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                update = null
                                updateMessage = "APK 다운로드 또는 설치 준비에 실패했습니다."
                            } finally {
                                busy = false
                            }
                        }
                    }
                }, enabled = !running) { Text("업데이트") }
            },
            dismissButton = { TextButton(onClick = { update = null }) { Text("나중에") } }
        )
    }

    if (releaseAccessRequired) {
        AlertDialog(
            onDismissRequest = { releaseAccessRequired = false },
            title = { Text("GitHub 릴리스") },
            text = { Text("앱에서 릴리스를 조회할 수 없습니다. 저장소 접근 권한이 있는 GitHub 계정으로 브라우저에서 확인해 주세요.") },
            confirmButton = {
                TextButton(onClick = {
                    releaseAccessRequired = false
                    try {
                        ReleaseUpdates.openReleases(context)
                    } catch (_: android.content.ActivityNotFoundException) {
                        updateMessage = "릴리스를 열 수 있는 브라우저를 찾지 못했습니다."
                    }
                }) { Text("릴리스 열기") }
            },
            dismissButton = { TextButton(onClick = { releaseAccessRequired = false }) { Text("취소") } }
        )
    }

    updateMessage?.let { detail ->
        AlertDialog(
            onDismissRequest = { updateMessage = null },
            title = { Text("업데이트") },
            text = { Text(detail) },
            confirmButton = { TextButton(onClick = { updateMessage = null }) { Text("확인") } }
        )
    }

    snapshots?.let { files ->
        RestoreDialog(
            files = files,
            onDismiss = { snapshots = null },
            onRestore = {
                snapshots = null
                run(DriveAction.Restore, it)
            }
        )
    }
    message?.let {
        AlertDialog(
            onDismissRequest = { message = null },
            title = { Text("Google Drive 백업") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("확인") } }
        )
    }
}

/** 사용자가 백업 시각을 선택하고 확인한 뒤에만 복원한다. */
@Composable
private fun RestoreDialog(files: List<DriveSnapshot>, onDismiss: () -> Unit, onRestore: (DriveSnapshot) -> Unit) {
    var selected by remember(files) { mutableStateOf(files.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("메모를 복원할까요?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("기존 메모나 완료 상태를 덮어쓰지 않습니다. 선택한 백업에서 누락된 메모만 추가합니다.")
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    files.forEach { snapshot ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = snapshot == selected, onClick = { selected = snapshot })
                            Column {
                                val info = snapshot.info
                                Text("${info?.deviceName ?: "기기 이름 없음"} (${formatBackupDate(snapshot.createdAt)})", style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
                                Text(
                                    if (info == null) "기기 정보가 없는 이전 백업"
                                    else "${info.deviceModel} · 메모 ${info.memoCount}개 · 앱 ${info.appVersion}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onRestore(selected) }) { Text("복원") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

private fun formatBackupDate(date: Long): String = DateFormat.format("yyyy-MM-dd HH:mm", date).toString()
