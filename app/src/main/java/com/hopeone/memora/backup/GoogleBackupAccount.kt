package com.hopeone.memora.backup

import android.accounts.Account
import android.app.Activity
import android.content.Intent
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** 앱 로그인과 Drive 권한 승인을 구분하고 작업마다 선택된 계정만 사용한다. */
internal class GoogleBackupAccount(private val activity: Activity) {
    private val credentials = CredentialManager.create(activity)
    private val auth = Identity.getAuthorizationClient(activity)

    suspend fun signIn(clientId: String): String {
        val option = GetSignInWithGoogleOption.Builder(clientId).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = credentials.getCredential(activity, request).credential
        check(credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        return GoogleIdTokenCredential.createFrom(credential.data).id
    }

    suspend fun signOut() = credentials.clearCredentialState(ClearCredentialStateRequest())

    suspend fun authorize(email: String): AuthorizationResult =
        auth.authorize(
            AuthorizationRequest.builder()
                .setAccount(Account(email, "com.google"))
                .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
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
            task.isCanceled -> continuation.cancel()
            task.isSuccessful -> continuation.resume(task.result)
            else -> continuation.resumeWithException(task.exception ?: IllegalStateException("Google task failed"))
        }
    }
}
