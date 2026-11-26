package com.anand.notes.drive

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import com.anand.notes.data.NoteEntity
import com.anand.notes.data.NoteSyncMerger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class DriveBackupResult(val notes: List<NoteEntity>, val createdNewBackup: Boolean)

private data class BackupSnapshot(
    val notes: List<NoteEntity>,
    val supportsPhotoAttachments: Boolean
)

/** Stores a versioned ZIP snapshot, including attached photo bytes, in Drive's private appDataFolder. */
object DriveBackupClient {
    const val APP_DATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val BACKUP_FILE_NAME = "arins_notes_backup.zip"
    private const val LEGACY_BACKUP_FILE_NAME = "arins_notes_backup.json"
    private const val MAX_IMAGE_BYTES = 75L * 1024L * 1024L
    private const val MAX_TOTAL_IMAGE_BYTES = 300L * 1024L * 1024L

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun backupAndMerge(
        context: Context,
        localNotes: List<NoteEntity>,
        accessToken: String
    ): DriveBackupResult = withContext(Dispatchers.IO) {
        require(accessToken.isNotBlank()) { "Google Drive did not return an access token." }

        val appContext = context.applicationContext
        val archiveId = findBackupFile(BACKUP_FILE_NAME, accessToken)
        val legacyId = if (archiveId == null) {
            findBackupFile(LEGACY_BACKUP_FILE_NAME, accessToken)
        } else null
        val sourceId = archiveId ?: legacyId
        val remote = sourceId?.let { downloadBackup(appContext, it, accessToken) }
            ?: BackupSnapshot(emptyList(), supportsPhotoAttachments = true)

        val merged = mergeNotes(
            local = localNotes,
            remote = remote.notes,
            remoteSupportsPhotoAttachments = remote.supportsPhotoAttachments
        )

        val archive = buildBackupArchive(appContext, merged)
        try {
            if (archiveId == null) createBackup(archive, accessToken)
            else updateBackup(archiveId, archive, accessToken)
        } finally {
            archive.delete()
        }

        DriveBackupResult(merged, archiveId == null)
    }

    private fun findBackupFile(fileName: String, token: String): String? {
        val q = "name = '" + fileName + "' and trashed = false"
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=" +
            encode(q) + "&fields=files(id,name,modifiedTime)&orderBy=modifiedTime desc&pageSize=10"
        val files = request("GET", url, token).optJSONArray("files") ?: JSONArray()
        if (files.length() == 0) return null
        return files.getJSONObject(0).optString("id").takeIf { it.isNotBlank() }
    }

    private fun downloadBackup(context: Context, fileId: String, token: String): BackupSnapshot {
        val download = File.createTempFile("my-notes-drive-", ".backup", context.cacheDir)
        try {
            downloadToFile(fileId, token, download)
            return if (isZipArchive(download)) decodeZipBackup(context, download)
            else decodeLegacyJsonBackup(download)
        } finally {
            download.delete()
        }
    }

    private fun downloadToFile(fileId: String, token: String, destination: File) {
        val url = "https://www.googleapis.com/drive/v3/files/" + encodePath(fileId) + "?alt=media"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer " + token)
            .header("Accept", "application/octet-stream")
            .get()
            .build()

        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException(driveErrorMessage(response.code, response.body?.string().orEmpty()))
            }
            val body = response.body ?: throw IOException("Google Drive returned an empty backup.")
            body.byteStream().use { input ->
                FileOutputStream(destination).use { output -> input.copyTo(output) }
            }
        }
    }

    private fun decodeLegacyJsonBackup(file: File): BackupSnapshot {
        val root = try {
            JSONObject(file.readText(Charsets.UTF_8))
        } catch (error: Exception) {
            throw IOException("The Drive backup is not valid JSON. Local notes were not changed.", error)
        }
        val notes = root.optJSONArray("notes") ?: JSONArray()
        val decoded = buildList {
            for (i in 0 until notes.length()) {
                val item = notes.optJSONObject(i) ?: continue
                val id = item.optString("id")
                if (id.isBlank()) continue
                val updatedAt = item.optLong("updatedAt")
                val isDeleted = item.optBoolean("isDeleted", false)
                val deletedAt = item.optLong("deletedAt").takeIf { it > 0L }
                    ?: if (isDeleted) updatedAt else 0L
                add(NoteEntity(
                    id = id,
                    title = item.optString("title"),
                    content = item.optString("content"),
                    createdAt = item.optLong("createdAt"),
                    updatedAt = updatedAt,
                    isDeleted = isDeleted,
                    deletedAt = deletedAt,
                    isArchived = item.optBoolean("isArchived", false),
                    isPermanentlyDeleted = item.optBoolean("isPermanentlyDeleted", false),
                    isPinned = item.optBoolean("isPinned", false),
                    isStarred = item.optBoolean("isStarred", false),
                    category = item.optString("category", "General"),
                    imageUris = "[]"
                ))
            }
        }
        // Previous JSON backups omitted photo bytes. Preserve local photos during this migration.
        return BackupSnapshot(decoded, supportsPhotoAttachments = false)
    }

    private fun decodeZipBackup(context: Context, archive: File): BackupSnapshot {
        val restoredNotes = mutableListOf<NoteEntity>()
        var totalRestoredBytes = 0L

        ZipFile(archive).use { zip ->
            val manifestEntry = zip.getEntry("backup.json")
                ?: throw IOException("The Drive photo backup is missing its manifest.")
            val root = try {
                zip.getInputStream(manifestEntry).bufferedReader(Charsets.UTF_8).use {
                    JSONObject(it.readText())
                }
            } catch (error: Exception) {
                throw IOException("The Drive photo backup could not be read. Local notes were not changed.", error)
            }

            val notes = root.optJSONArray("notes") ?: JSONArray()
            val photoDirectory = File(context.filesDir, "drive_backup_photos")
            if (!photoDirectory.exists() && !photoDirectory.mkdirs()) {
                throw IOException("My Notes could not create local storage for restored photos.")
            }

            for (i in 0 until notes.length()) {
                val item = notes.optJSONObject(i) ?: continue
                val id = item.optString("id")
                if (id.isBlank()) continue
                val updatedAt = item.optLong("updatedAt")
                val isDeleted = item.optBoolean("isDeleted", false)
                val deletedAt = item.optLong("deletedAt").takeIf { it > 0L }
                    ?: if (isDeleted) updatedAt else 0L

                val restoredUris = JSONArray()
                val imageFiles = item.optJSONArray("imageFiles") ?: JSONArray()
                for (photoIndex in 0 until imageFiles.length()) {
                    val path = imageFiles.optString(photoIndex)
                    if (!isSafePhotoPath(path)) {
                        throw IOException("The Drive backup contains an invalid photo reference.")
                    }
                    val entry = zip.getEntry(path)
                        ?: throw IOException("A photo is missing from the Drive backup for note \"" +
                            item.optString("title", "Untitled note") + "\".")
                    if (entry.size > MAX_IMAGE_BYTES) {
                        throw IOException("A photo in the Drive backup is larger than the supported 75 MB limit.")
                    }

                    val extension = path.substringAfterLast('.', "img")
                        .filter { it.isLetterOrDigit() }.take(10).ifBlank { "img" }
                    val destination = File(photoDirectory, sha256(path) + "." + extension)
                    val temporary = File.createTempFile("restore-", ".part", photoDirectory)
                    try {
                        val copied = zip.getInputStream(entry).use { input ->
                            FileOutputStream(temporary).use { output ->
                                copyWithLimit(input, output, MAX_IMAGE_BYTES)
                            }
                        }
                        totalRestoredBytes += copied
                        if (totalRestoredBytes > MAX_TOTAL_IMAGE_BYTES) {
                            throw IOException("The photo backup is larger than the supported 300 MB restore limit.")
                        }
                        if (!temporary.renameTo(destination)) {
                            temporary.copyTo(destination, overwrite = true)
                            temporary.delete()
                        }
                        restoredUris.put(Uri.fromFile(destination).toString())
                    } finally {
                        temporary.delete()
                    }
                }

                restoredNotes += NoteEntity(
                    id = id,
                    title = item.optString("title"),
                    content = item.optString("content"),
                    createdAt = item.optLong("createdAt"),
                    updatedAt = updatedAt,
                    isDeleted = isDeleted,
                    deletedAt = deletedAt,
                    isArchived = item.optBoolean("isArchived", false),
                    isPermanentlyDeleted = item.optBoolean("isPermanentlyDeleted", false),
                    isPinned = item.optBoolean("isPinned", false),
                    isStarred = item.optBoolean("isStarred", false),
                    category = item.optString("category", "General"),
                    imageUris = restoredUris.toString()
                )
            }
        }

        return BackupSnapshot(restoredNotes, supportsPhotoAttachments = true)
    }

    private fun buildBackupArchive(context: Context, notes: List<NoteEntity>): File {
        val archive = File.createTempFile("my-notes-backup-", ".zip", context.cacheDir)
        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(archive))).use { zip ->
                zip.setLevel(Deflater.BEST_SPEED)
                val noteArray = JSONArray()
                var totalPhotoBytes = 0L

                notes.forEach { note ->
                    val imageFiles = JSONArray()
                    val uris = parseImageUris(note.imageUris)

                    uris.forEachIndexed { index, uriText ->
                        val uri = Uri.parse(uriText)
                        val input = try {
                            context.contentResolver.openInputStream(uri)
                        } catch (error: Exception) {
                            throw photoAccessError(note, error)
                        } ?: throw photoAccessError(note, null)

                        val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                        val extension = MimeTypeMap.getSingleton()
                            .getExtensionFromMimeType(mimeType)?.lowercase()
                            ?.filter { it.isLetterOrDigit() }?.take(10)
                            ?.ifBlank { "img" } ?: "img"
                        val photoPath = "photos/" + safePathSegment(note.id) + "/" + index + "." + extension

                        zip.putNextEntry(ZipEntry(photoPath))
                        val copied = input.use { copyWithLimit(it, zip, MAX_IMAGE_BYTES) }
                        totalPhotoBytes += copied
                        if (totalPhotoBytes > MAX_TOTAL_IMAGE_BYTES) {
                            throw IOException("The photo backup is larger than the supported 300 MB limit.")
                        }
                        zip.closeEntry()
                        imageFiles.put(photoPath)
                    }

                    noteArray.put(JSONObject()
                        .put("id", note.id)
                        .put("title", note.title)
                        .put("content", note.content)
                        .put("createdAt", note.createdAt)
                        .put("updatedAt", note.updatedAt)
                        .put("isDeleted", note.isDeleted)
                        .put("deletedAt", note.deletedAt)
                        .put("isArchived", note.isArchived)
                        .put("isPermanentlyDeleted", note.isPermanentlyDeleted)
                        .put("isPinned", note.isPinned)
                        .put("isStarred", note.isStarred)
                        .put("category", note.category)
                        .put("imageFiles", imageFiles))
                }

                val manifest = JSONObject()
                    .put("schemaVersion", 4)
                    .put("app", "MyNotes")
                    .put("exportedAt", System.currentTimeMillis())
                    .put("notes", noteArray)

                zip.putNextEntry(ZipEntry("backup.json"))
                zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            return archive
        } catch (error: Exception) {
            archive.delete()
            if (error is IOException) throw error
            throw IOException("Could not prepare the Google Drive backup.", error)
        }
    }

    private fun photoAccessError(note: NoteEntity, cause: Exception?): IOException =
        IOException(
            "My Notes could not access a photo attached to \"" + note.title +
                "\". Open that note, reattach the photo, and try the backup again.",
            cause
        )

    private fun mergeNotes(
        local: List<NoteEntity>,
        remote: List<NoteEntity>,
        remoteSupportsPhotoAttachments: Boolean
    ): List<NoteEntity> = NoteSyncMerger.merge(
        local = local,
        remote = remote,
        remoteSupportsPhotoAttachments = remoteSupportsPhotoAttachments
    )

    private fun parseImageUris(value: String): List<String> = runCatching {
        val array = JSONArray(value)
        List(array.length()) { index -> array.getString(index) }
    }.getOrDefault(emptyList())

    private fun isZipArchive(file: File): Boolean =
        file.inputStream().use { input ->
            input.read() == 0x50 && input.read() == 0x4B
        }

    private fun isSafePhotoPath(path: String): Boolean =
        path.startsWith("photos/") &&
            !path.startsWith("/") &&
            !path.contains("..") &&
            !path.contains("\\") &&
            path.length <= 240

    private fun safePathSegment(value: String): String =
        value.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80).ifBlank { "note" }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte ->
                (byte.toInt() and 0xff).toString(16).padStart(2, '0')
            }

    private fun copyWithLimit(input: InputStream, output: OutputStream, limit: Long): Long {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) throw IOException("An attached photo is larger than the supported 75 MB limit.")
            output.write(buffer, 0, read)
        }
        return total
    }

    private fun createBackup(archive: File, token: String) {
        val metadata = JSONObject()
            .put("name", BACKUP_FILE_NAME)
            .put("mimeType", "application/zip")
            .put("parents", JSONArray().put("appDataFolder"))

        val multipart = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            // OkHttp derives each part's Content-Type from its RequestBody.
            // Supplying Content-Type in part headers throws "Unexpected header: Content-Type".
            .addPart(
                metadata.toString().toRequestBody("application/json; charset=UTF-8".toMediaType())
            )
            .addPart(
                archive.asRequestBody("application/zip".toMediaType())
            )
            .build()

        val request = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name")
            .header("Authorization", "Bearer " + token)
            .header("Accept", "application/json")
            .post(multipart)
            .build()
        executeText(request)
    }

    private fun updateBackup(fileId: String, archive: File, token: String) {
        val url = "https://www.googleapis.com/upload/drive/v3/files/" +
            encodePath(fileId) + "?uploadType=media"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer " + token)
            .header("Accept", "application/json")
            .patch(archive.asRequestBody("application/zip".toMediaType()))
            .build()
        executeText(request)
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
            .header("Authorization", "Bearer " + token)
            .header("Accept", "application/json")
        val requestBody = body?.toRequestBody(contentType.toMediaType())
        val request = when (method) {
            "GET" -> builder.get().build()
            "POST" -> builder.post(requireNotNull(requestBody) { "POST requires a body." }).build()
            "PATCH" -> builder.patch(requireNotNull(requestBody) { "PATCH requires a body." }).build()
            else -> throw IllegalArgumentException("Unsupported Drive request method: " + method)
        }
        return executeText(request)
    }

    private fun executeText(request: Request): String {
        http.newCall(request).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(driveErrorMessage(response.code, responseText))
            }
            return responseText
        }
    }

    private fun driveErrorMessage(code: Int, responseText: String): String {
        val detail = try {
            val error = JSONObject(responseText)
            error.optString("message").ifBlank {
                error.optJSONObject("error")?.optString("message").orEmpty()
            }
        } catch (_: Exception) {
            responseText.take(300)
        }
        return "Google Drive request failed (" + code + "): " +
            detail.ifBlank { "Check Drive API access and Google permissions." }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
    private fun encodePath(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}
