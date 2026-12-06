package com.hopeone.memora.backup

import android.net.Uri
import com.hopeone.memora.data.Memo
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class DriveSnapshot(val id: String, val createdAt: Long, val info: BackupInfo?)

internal data class BackupInfo(val deviceName: String, val deviceModel: String, val memoCount: Int, val appVersion: String) {
    fun toJson() = JSONObject()
        .put("deviceName", deviceName)
        .put("deviceModel", deviceModel)
        .put("memoCount", memoCount)
        .put("appVersion", appVersion)

    companion object {
        fun fromDescription(description: String): BackupInfo? = runCatching {
            val json = JSONObject(description)
            BackupInfo(
                json.getString("deviceName"),
                json.getString("deviceModel"),
                json.getInt("memoCount"),
                json.getString("appVersion")
            )
        }.getOrNull()
    }
}

internal class DriveRequestException(val status: Int) : IOException("Drive HTTP $status")

/** 접근 토큰은 요청에만 사용하고 백업 파일은 앱 전용 Drive 공간에 저장한다. */
internal class DriveBackup(private val accessToken: String) {
    suspend fun list(): List<DriveSnapshot> = withContext(Dispatchers.IO) {
        val query = Uri.Builder()
            .appendQueryParameter("spaces", "appDataFolder")
            .appendQueryParameter("q", "name = '$FILE_NAME' and trashed = false")
            .appendQueryParameter("fields", "files(id,createdTime,description)")
            .appendQueryParameter("orderBy", "createdTime desc")
            .appendQueryParameter("pageSize", "20")
            .build().encodedQuery

        val files = JSONObject(request("$FILES?$query")).getJSONArray("files")
        List(files.length()) { parseSnapshot(files.getJSONObject(it)) }
    }

    /** 새 스냅샷을 추가해 이미 저장된 백업 파일을 덮어쓰지 않는다. */
    suspend fun upload(memos: List<Memo>, info: BackupInfo): DriveSnapshot = withContext(Dispatchers.IO) {
        val json = BackupFormat.encode(memos)
        require(json.size <= MAX_BYTES)
        val metadata = JSONObject()
            .put("name", FILE_NAME)
            .put("mimeType", "application/json")
            // 파일 본문을 내려받지 않고 복원 목록에 기기와 백업 정보를 표시합니다.
            .put("description", info.toJson().toString())
            .put("parents", JSONArray().put("appDataFolder"))
        val boundary = UUID.randomUUID().toString()
        val header = ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n" +
            "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n").toByteArray()
        val footer = "\r\n--$boundary--\r\n".toByteArray()
        val response = request(
            url = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,createdTime,description",
            contentType = "multipart/related; boundary=$boundary",
            body = header + json + footer
        )
        parseSnapshot(JSONObject(response))
    }

    /** 파일 전체가 유효한지 확인한 뒤에만 호출자에게 복원할 메모를 전달한다. */
    suspend fun download(id: String): List<Memo> = withContext(Dispatchers.IO) {
        BackupFormat.decode(request("$FILES/${Uri.encode(id)}?alt=media"))
    }

    private fun parseSnapshot(value: JSONObject) = DriveSnapshot(
        value.getString("id"),
        Instant.parse(value.getString("createdTime")).toEpochMilli(),
        BackupInfo.fromDescription(value.optString("description"))
    )

    private fun request(url: String, contentType: String? = null, body: ByteArray? = null): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer $accessToken")
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", contentType)
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }

            val status = connection.responseCode
            if (status !in 200..299) throw DriveRequestException(status)
            return connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > MAX_BYTES) throw IOException("Backup size limit exceeded")
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val FILES = "https://www.googleapis.com/drive/v3/files"
        const val FILE_NAME = "memora-backup-v1.json"
        const val MAX_BYTES = 16 * 1024 * 1024
    }
}

/** 로컬 행 번호를 제외한 메모 내용을 버전이 지정된 JSON으로 변환한다. */
internal object BackupFormat {
    private val keyPattern = Regex("[0-9a-f]{32}|[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

    fun encode(memos: List<Memo>): ByteArray {
        val rows = JSONArray()
        memos.forEach { memo ->
            rows.put(JSONObject()
                .put("key", memo.backupKey)
                .put("content", memo.content)
                .put("createdAt", memo.createdAt)
                .put("completed", memo.completed))
        }
        return JSONObject().put("version", 1).put("memos", rows).toString().toByteArray()
    }

    fun decode(json: String): List<Memo> {
        val root = JSONObject(json)
        require(root.get("version") == 1)
        val rows = root.getJSONArray("memos")
        val keys = mutableSetOf<String>()
        return List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            val key = row.get("key") as String
            require(key.matches(keyPattern) && keys.add(key))
            val content = row.get("content") as String
            require(content.isNotBlank())
            val createdAt = when (val timestamp = row.get("createdAt")) {
                is Int -> timestamp.toLong()
                is Long -> timestamp
                else -> error("Invalid timestamp")
            }
            Memo(content = content, createdAt = createdAt, completed = row.get("completed") as Boolean, backupKey = key)
        }
    }
}
