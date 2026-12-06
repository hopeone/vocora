package com.hopeone.memora.backup

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.content.Intent
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** 앱 로그인과 Drive 권한 승인을 구분하고 작업마다 선택된 계정만 사용한다. */
internal class GoogleBackupAccount(private val activity: Activity) {
    private val credentials = CredentialManager.create(activity)
    private val auth = Identity.getAuthorizationClient(activity)

    // Drive 백업에는 로그인용 ID 토큰이 필요하지 않습니다. 기기 계정을 선택한 뒤 Drive 권한만 요청합니다.
    fun chooseAccount(): Intent = AccountManager.newChooseAccountIntent(
        null, null, arrayOf("com.google"), null, null, null, null
    )

    suspend fun signOut(email: String, reset: Boolean) {
        try {
            if (reset) {
                // Drive 권한을 다시 요청할 수 있도록 선택된 계정의 앱 승인만 철회합니다.
                auth.revokeAccess(RevokeAccessRequest.builder()
                    .setAccount(Account(email, "com.google"))
                    .setScopes(listOf(Scope(DRIVE_SCOPE)))
                    .build()).awaitResult()
            }
        } finally {
            credentials.clearCredentialState(ClearCredentialStateRequest())
        }
    }

    suspend fun authorize(email: String): AuthorizationResult =
        auth.authorize(
            AuthorizationRequest.builder()
                .setAccount(Account(email, "com.google"))
                .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
                .setOptOutIncludingGrantedScopes(true)
                .build()
        ).awaitResult()

    fun readResult(data: Intent): AuthorizationResult = auth.getAuthorizationResultFromIntent(data)

    suspend fun clearToken(token: String) {
        auth.clearToken(ClearTokenRequest.builder().setToken(token).build()).awaitResult()
    }

    companion object {
        const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    }
}

/** 취소된 화면에 콜백을 전달하지 않으면서 Google Task 결과를 기다린다. */
private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        when {
            task.isCanceled -> continuation.resumeWithException(
                com.google.android.gms.common.api.ApiException(
                    com.google.android.gms.common.api.Status(com.google.android.gms.common.api.CommonStatusCodes.CANCELED)
                )
            )
            task.isSuccessful -> continuation.resume(task.result)
            else -> continuation.resumeWithException(task.exception ?: IllegalStateException("Google task failed"))
        }
    }
}
