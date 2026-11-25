package com.anand.notes.drive

import com.anand.notes.data.NoteEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

data class DriveBackupResult(val notes: List<NoteEntity>, val createdNewBackup: Boolean)

/** Stores a versioned JSON snapshot in the private Google Drive appDataFolder. */
object DriveBackupClient {
    const val APP_DATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val BACKUP_FILE_NAME = "arins_notes_backup.json"
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun backupAndMerge(localNotes: List<NoteEntity>, accessToken: String): DriveBackupResult =
        withContext(Dispatchers.IO) {
            require(accessToken.isNotBlank()) { "Google Drive did not return an access token." }
            val existing = findBackupFile(accessToken)
            val remoteNotes = existing?.let { downloadBackup(it, accessToken) }.orEmpty()
            val merged = mergeNotes(localNotes, remoteNotes)
            val payload = encodeBackup(merged)
            if (existing == null) createBackup(payload, accessToken)
            else updateBackup(existing, payload, accessToken)
            DriveBackupResult(merged, existing == null)
        }

    private fun findBackupFile(token: String): String? {
        val q = "name = '$BACKUP_FILE_NAME' and trashed = false"
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=" +
            encode(q) + "&fields=files(id,name,modifiedTime)&pageSize=10"
        val files = request("GET", url, token).optJSONArray("files") ?: JSONArray()
        if (files.length() == 0) return null
        return files.getJSONObject(0).optString("id").takeIf { it.isNotBlank() }
    }

    private fun downloadBackup(fileId: String, token: String): List<NoteEntity> {
        val url = "https://www.googleapis.com/drive/v3/files/" + encodePath(fileId) + "?alt=media"
        val text = requestText("GET", url, token)
        val root = try { JSONObject(text) } catch (e: Exception) {
            throw IOException("The Drive backup is not valid JSON. Local notes were not changed.", e)
        }
        val notes = root.optJSONArray("notes") ?: JSONArray()
        return buildList {
            for (i in 0 until notes.length()) {
                val item = notes.optJSONObject(i) ?: continue
                val id = item.optString("id")
                if (id.isBlank()) continue
                add(NoteEntity(
                    id = id,
                    title = item.optString("title"),
                    content = item.optString("content"),
                    createdAt = item.optLong("createdAt"),
                    updatedAt = item.optLong("updatedAt"),
                    isDeleted = item.optBoolean("isDeleted", false),
                    isPinned = item.optBoolean("isPinned", false),
                    isStarred = item.optBoolean("isStarred", false),
                    category = item.optString("category", "General"),
                    imageUris = item.optString("imageUris", "[]")
                ))
            }
        }
    }

    private fun createBackup(payload: String, token: String) {
        val boundary = "MyNotes" + UUID.randomUUID().toString().replace("-", "")
        val metadata = JSONObject().put("name", BACKUP_FILE_NAME)
            .put("parents", JSONArray().put("appDataFolder"))
        val multipart = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata).append("\r\n")
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(payload).append("\r\n")
            append("--").append(boundary).append("--\r\n")
        }
        requestText(
            "POST",
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name",
            token,
            multipart,
            "multipart/related; boundary=$boundary"
        )
    }

    private fun updateBackup(fileId: String, payload: String, token: String) {
        val url = "https://www.googleapis.com/upload/drive/v3/files/" +
            encodePath(fileId) + "?uploadType=media"
        requestText("PATCH", url, token, payload, "application/json; charset=UTF-8")
    }

    private fun encodeBackup(notes: List<NoteEntity>): String {
        val array = JSONArray()
        notes.forEach { note ->
            array.put(JSONObject()
                .put("id", note.id)
                .put("title", note.title)
                .put("content", note.content)
                .put("createdAt", note.createdAt)
                .put("updatedAt", note.updatedAt)
                .put("isDeleted", note.isDeleted)
                .put("isPinned", note.isPinned)
                .put("isStarred", note.isStarred)
                .put("category", note.category)
                .put("imageUris", note.imageUris))
        }
        return JSONObject().put("schemaVersion", 2).put("app", "MyNotes")
            .put("exportedAt", System.currentTimeMillis()).put("notes", array).toString()
    }

    private fun mergeNotes(local: List<NoteEntity>, remote: List<NoteEntity>): List<NoteEntity> {
        val merged = LinkedHashMap<String, NoteEntity>()
        (remote + local).forEach { incoming ->
            val previous = merged[incoming.id]
            if (previous == null || incoming.updatedAt >= previous.updatedAt) merged[incoming.id] = incoming
        }
        return merged.values.sortedByDescending { it.updatedAt }
    }

    private fun request(method: String, url: String, token: String): JSONObject =
        JSONObject(requestText(method, url, token))

    private fun requestText(
        method: String,
        url: String,
        token: String,
        body: String? = null,
        contentType: String = "application/json; charset=UTF-8"
    ): String {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
        val requestBody = body?.toRequestBody(contentType.toMediaType())
        val request = when (method) {
            "GET" -> builder.get().build()
            "POST" -> builder.post(requireNotNull(requestBody) { "POST requires a body." }).build()
            "PATCH" -> builder.patch(requireNotNull(requestBody) { "PATCH requires a body." }).build()
            else -> throw IllegalArgumentException("Unsupported Drive request method: $method")
        }

        http.newCall(request).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = try {
                    val error = JSONObject(responseText)
                    error.optString("message").ifBlank {
                        error.optJSONObject("error")?.optString("message").orEmpty()
                    }
                } catch (_: Exception) {
                    responseText.take(300)
                }
                throw IOException(
                    "Google Drive request failed (" + response.code + "): " +
                        detail.ifBlank { "Check Drive API access and Google permissions." }
                )
            }
            return responseText
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
    private fun encodePath(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}
