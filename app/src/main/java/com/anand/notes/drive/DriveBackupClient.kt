package com.anand.notes.drive
import com.anand.notes.data.NoteEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class DriveBackupResult(val notes: List<NoteEntity>, val createdNewBackup: Boolean)

/** Stores a versioned JSON snapshot in the private Google Drive appDataFolder. */
object DriveBackupClient {
    const val APP_DATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val BACKUP_FILE_NAME = "arins_notes_backup.json"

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
                    isDeleted = item.optBoolean("isDeleted", false)
                ))
            }
        }
    }

    private fun createBackup(payload: String, token: String) {
        val boundary = "ArinsNotes" + UUID.randomUUID().toString().replace("-", "")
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
        requestText("POST",
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name",
            token, multipart, "multipart/related; boundary=$boundary")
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
                .put("isDeleted", note.isDeleted))
        }
        return JSONObject().put("schemaVersion", 1).put("app", "ArinsNotes")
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
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", contentType)
            }
        }
        try {
            if (body != null) connection.outputStream.use {
                it.write(body.toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = try {
                    val error = JSONObject(response)
                    error.optString("message").ifBlank {
                        error.optJSONObject("error")?.optString("message").orEmpty()
                    }
                } catch (_: Exception) { response.take(300) }
                throw IOException("Google Drive request failed ($code): " +
                    detail.ifBlank { "Check Drive API access and Google permissions." })
            }
            return response
        } finally { connection.disconnect() }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
    private fun encodePath(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}
