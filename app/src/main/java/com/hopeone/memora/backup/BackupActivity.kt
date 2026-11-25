package com.hopeone.memora.backup

import android.app.Activity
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.hopeone.memora.R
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
    val clientId = stringResource(R.string.google_web_client_id)
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf(prefs.getString("account", null)) }
    var lastBackup by remember { mutableLongStateOf(prefs.getLong("lastBackup", 0)) }
    var busy by remember { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<DriveAction?>(null) }
    var restoreId by rememberSaveable { mutableStateOf<String?>(null) }
    var snapshots by remember { mutableStateOf<List<DriveSnapshot>?>(null) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val running = busy || pending != null

    fun updateLastBackup(value: Long) {
        lastBackup = value
        prefs.edit().putLong("lastBackup", value).apply()
    }

    fun failure(action: DriveAction, error: Exception) {
        val detail = (error as? DriveRequestException)?.let {
            when (it.status) {
                401, 403 -> " Google 계정 권한과 Drive API 설정을 확인해 주세요."
                404 -> " 해당 백업을 찾을 수 없습니다."
                429 -> " 잠시 후 다시 시도해 주세요."
                else -> ""
            }
        } ?: ""
        message = action.failure + detail
    }

    suspend fun execute(action: DriveAction, result: com.google.android.gms.auth.api.identity.AuthorizationResult) {
        val token = result.accessToken
        if (token.isNullOrBlank() || GoogleBackupAccount.DRIVE_SCOPE !in result.grantedScopes) {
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
                    updateLastBackup(drive.upload(memos).createdAt)
                    message = "메모 ${memos.size}개를 백업했습니다."
                }
                DriveAction.Refresh, DriveAction.Browse -> {
                    val files = drive.list()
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
            if (error.status == 401) {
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
        if (response.resultCode != Activity.RESULT_OK || data == null) {
            restoreId = null
            message = "Google Drive 권한 요청을 완료하지 않았습니다."
            return@rememberLauncherForActivityResult
        }
        busy = true
        scope.launch {
            try {
                execute(action, google.readResult(data))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failure(action, error)
            } finally {
                restoreId = null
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
            failure(action, error)
        } finally {
            if (pending == null) restoreId = null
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

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TextButton(onClick = onBack) { Text("뒤로") }
            Text("설정", style = MaterialTheme.typography.headlineMedium)
            Text("Google Drive 백업", style = MaterialTheme.typography.titleLarge)
            if (clientId.isBlank()) {
                Text("Google 로그인을 사용하려면 앱 빌드에 OAuth 클라이언트 ID 설정이 필요합니다.")
            }
            val selectedEmail = email
            if (selectedEmail == null) {
                Button(enabled = !running && clientId.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val selected = google.signIn(clientId)
                            prefs.edit().putString("account", selected).remove("lastBackup").apply()
                            email = selected
                            lastBackup = 0
                            authorize(DriveAction.Refresh, selected)
                        } catch (_: GetCredentialCancellationException) {
                            message = "Google 로그인이 취소되었습니다."
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            message = "Google 로그인에 실패했습니다. 계정과 앱의 OAuth 설정을 확인해 주세요."
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Google 계정 로그인") }
            } else {
                Text(selectedEmail, style = MaterialTheme.typography.bodyLarge)
                TextButton(enabled = !running, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            google.signOut()
                            prefs.edit().clear().apply()
                            email = null
                            lastBackup = 0
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            message = "로그아웃에 실패했습니다. 다시 시도해 주세요."
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("로그아웃") }
            }
            HorizontalDivider()
            Text(
                if (lastBackup == 0L) "마지막 백업 시각 확인 필요" else "마지막 백업  ${formatBackupDate(lastBackup)}",
                style = MaterialTheme.typography.bodyMedium
            )
            TextButton(enabled = !running && selectedEmail != null, onClick = { run(DriveAction.Refresh) }) {
                Text("백업 시각 확인")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(enabled = !running && selectedEmail != null, onClick = { run(DriveAction.Backup) }) {
                    Text("지금 백업")
                }
                OutlinedButton(enabled = !running && selectedEmail != null, onClick = { run(DriveAction.Browse) }) {
                    Text("복원")
                }
            }
            Text("백업과 복원은 버튼을 눌렀을 때 실행됩니다.", style = MaterialTheme.typography.bodyMedium)
            if (running) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).size(24.dp))
        }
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
                Text("선택한 백업에서 누락된 메모만 추가합니다. 기존 메모와 완료 상태는 그대로 유지됩니다.")
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    files.forEach { snapshot ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = snapshot == selected, onClick = { selected = snapshot })
                            Text(formatBackupDate(snapshot.createdAt))
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onRestore(selected) }) { Text("복원") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

private fun formatBackupDate(date: Long): String = DateFormat.format("yyyy.MM.dd HH:mm", date).toString()
