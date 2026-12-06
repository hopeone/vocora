package com.hopeone.memora.backup

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.hopeone.memora.BuildConfig
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.ensureActive
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class ReleaseUpdate(val version: String, val apk: Uri, val size: Long, val digest: String?)
internal class ReleaseAccessException : IOException("GitHub 릴리스에 공개 접근할 수 없습니다")

internal object ReleaseUpdates {
    // GitHub 배포 저장소와 APK 파일명을 바꿀 때 아래 두 값을 함께 확인합니다.
    private const val REPOSITORY = "hopeone/vocora"
    private const val APK = "vocora.apk"
    private const val PLAY_STORE = "com.android.vending"

    @Suppress("DEPRECATION")
    fun usesPlayStore(context: Context): Boolean {
        if (BuildConfig.PLAY_DISTRIBUTION) return true
        val packages = context.packageManager
        val name = context.packageName
        if (Build.VERSION.SDK_INT < 30) return packages.getInstallerPackageName(name) == PLAY_STORE
        val source = packages.getInstallSourceInfo(name)
        return source.installingPackageName == PLAY_STORE ||
            source.initiatingPackageName == PLAY_STORE ||
            (Build.VERSION.SDK_INT >= 34 && source.updateOwnerPackageName == PLAY_STORE)
    }

    fun openPlayStore(context: Context) {
        val path = "details?id=${context.packageName}"
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://$path")).setPackage(PLAY_STORE)
        try {
            context.startActivity(market)
        } catch (_: android.content.ActivityNotFoundException) {
            open(context, Uri.parse("https://play.google.com/store/apps/$path"))
        }
    }

    fun open(context: Context, uri: Uri) {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }

    fun openReleases(context: Context) {
        open(context, Uri.parse("https://github.com/$REPOSITORY/releases/latest"))
    }

    /** 설치 권한 화면을 거친 경우 사용자가 업데이트 버튼을 다시 눌러야 합니다. */
    suspend fun install(context: Context, release: ReleaseUpdate): Boolean {
        check(!usesPlayStore(context))
        if (BuildConfig.DEBUG) {
            open(context, release.apk)
            return true
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.fromParts("package", context.packageName, null)))
            return false
        }
        val apk = withContext(Dispatchers.IO) {
            val directory = File(context.cacheDir, "updates").apply { mkdirs() }
            val temp = File.createTempFile("vocora-", ".apk", directory)
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                val connection = openDownload(URL(release.apk.toString()))
                try {
                    connection.inputStream.use { input ->
                        temp.outputStream().buffered().use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var total = 0L
                            while (true) {
                                ensureActive()
                                val count = input.read(buffer)
                                if (count == -1) break
                                total += count
                                if (total > release.size) throw IOException("APK 크기가 일치하지 않습니다")
                                digest.update(buffer, 0, count)
                                output.write(buffer, 0, count)
                            }
                            if (total != release.size) throw IOException("APK 다운로드가 완료되지 않았습니다")
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                require(release.digest == null || release.digest == "sha256:$actual")
                validateApk(context, temp)
                ensureActive()
                val destination = File(directory, "vocora.apk")
                check(temp.renameTo(destination))
                destination
            } finally {
                temp.delete()
            }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        return true
    }

    @Suppress("DEPRECATION")
    private fun validateApk(context: Context, apk: File) {
        val packages = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES
        val installed = packages.getPackageInfo(context.packageName, flags)
        val archive = checkNotNull(packages.getPackageArchiveInfo(apk.path, flags))
        fun signers(info: PackageInfo) =
            (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures)
                .orEmpty().toSet()
        // 사용자 데이터를 유지하는 덮어쓰기 업데이트만 허용합니다.
        check(archive.packageName == context.packageName)
        check(PackageInfoCompat.getLongVersionCode(archive) > PackageInfoCompat.getLongVersionCode(installed))
        val installedSigners = signers(installed)
        check(installedSigners.isNotEmpty() && signers(archive) == installedSigners)
    }

    private fun openDownload(initial: URL): HttpsURLConnection {
        var url = initial
        repeat(5) {
            require(url.protocol == "https" && url.port in listOf(-1, 443) && url.userInfo == null &&
                url.host in setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
            val connection = (url.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 30_000
            }
            var keepOpen = false
            try {
                when (connection.responseCode) {
                    200 -> {
                        keepOpen = true
                        return connection
                    }
                    301, 302, 303, 307, 308 -> url = URL(url, checkNotNull(connection.getHeaderField("Location")))
                    else -> throw IOException("APK 다운로드 응답 오류")
                }
            } finally {
                if (!keepOpen) connection.disconnect()
            }
        }
        throw IOException("APK 리디렉션 한도 초과")
    }

    suspend fun latest(): ReleaseUpdate? = withContext(Dispatchers.IO) {
        val connection = URL("https://api.github.com/repos/$REPOSITORY/releases/latest")
            .openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            val status = connection.responseCode
            if (status == 404) throw ReleaseAccessException()
            if (status != 200) throw IOException("GitHub 릴리스 조회 실패")
            val release = connection.inputStream.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
            val tag = release.getString("tag_name")
            if (!isNewerVersion(tag, BuildConfig.VERSION_NAME)) return@withContext null
            val assets = release.getJSONArray("assets")
            val expected = "https://github.com/$REPOSITORY/releases/download/$tag/$APK"
            for (index in 0 until assets.length()) {
                val asset = assets.getJSONObject(index)
                if (asset.optString("name") == APK && asset.optString("browser_download_url") == expected) {
                    val size = asset.getLong("size")
                    require(size in 1..100L * 1024 * 1024)
                    val digest = asset.optString("digest").takeUnless { it.isBlank() || it == "null" }
                    require(digest == null || Regex("sha256:[0-9a-f]{64}").matches(digest))
                    return@withContext ReleaseUpdate(tag, Uri.parse(expected), size, digest)
                }
            }
            throw IOException("릴리스에 배포 APK가 없습니다")
        } finally {
            connection.disconnect()
        }
    }
}

/** 릴리스 태그의 숫자 구성 요소를 비교합니다. 예를 들어 1.10은 1.9보다 최신입니다. */
internal fun isNewerVersion(candidate: String, installed: String): Boolean {
    val pattern = Regex("v?[0-9]+(?:\\.[0-9]+){0,3}")
    fun parts(value: String): List<Int> {
        require(pattern.matches(value))
        return value.removePrefix("v").split('.').map(String::toInt)
    }
    val latest = parts(candidate)
    val current = parts(installed)
    for (index in 0 until maxOf(latest.size, current.size)) {
        val delta = latest.getOrElse(index) { 0 }.compareTo(current.getOrElse(index) { 0 })
        if (delta != 0) return delta > 0
    }
    return false
}
