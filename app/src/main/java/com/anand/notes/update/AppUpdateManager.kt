package com.anand.notes.update

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppUpdate(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val releaseNotes: String
)

object AppUpdateManager {
    private const val MANIFEST_URL =
        "https://yjlnvdyydwdmylyzccbs.supabase.co/storage/v1/object/public/app-updates/version.json"

    private val client = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate(installedVersionCode: Int): AppUpdate? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("$MANIFEST_URL?nocache=${System.currentTimeMillis()}").header("Cache-Control", "no-cache, no-store").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Update check failed (HTTP ${response.code}).")
            val json = JSONObject(response.body?.string() ?: throw IllegalStateException("Empty update manifest."))
            val versionCode = json.getInt("versionCode")
            if (versionCode <= installedVersionCode) return@withContext null
            val apkUrl = json.getString("apkUrl")
            require(apkUrl.startsWith("https://")) { "The update download URL is not secure." }
            AppUpdate(
                versionCode = versionCode,
                versionName = json.getString("versionName"),
                apkUrl = apkUrl,
                releaseNotes = json.optString("releaseNotes", "Performance and stability improvements.")
            )
        }
    }

    fun download(context: Context, apkUrl: String): Long {
        val request = DownloadManager.Request(Uri.parse(apkUrl))
            .setTitle("My Notes update")
            .setDescription("Downloading the latest version")
            .setMimeType("application/vnd.android.package-archive")
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "my-notes-update.apk")
        return (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
    }
}
