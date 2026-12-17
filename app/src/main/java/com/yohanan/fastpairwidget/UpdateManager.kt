package com.yohanan.fastpairwidget

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class AppRelease(val versionName: String, val apkUrl: String)

object UpdateManager {
    private const val RELEASE_API = "https://api.github.com/repos/yoymnr2009-commits/earbuds-battery-widget2/releases/latest"
    private const val APK_MIME = "application/vnd.android.package-archive"
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun checkForUpdate(callback: (Result<AppRelease?>) -> Unit) {
        executor.execute {
            val result = runCatching {
                val connection = (URL(RELEASE_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 12000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "FastPairBatteryWidget")
                }
                try {
                    if (connection.responseCode !in 200..299) {
                        error("GitHub החזיר קוד ${connection.responseCode}")
                    }
                    val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val tag = json.optString("tag_name").removePrefix("v")
                    val apkAssets = json.optJSONArray("assets") ?: error("לא נמצא קובץ עדכון")
                    var apkUrl: String? = null
                    for (i in 0 until apkAssets.length()) {
                        val asset = apkAssets.getJSONObject(i)
                        if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url")
                            break
                        }
                    }
                    val url = apkUrl ?: error("הגרסה האחרונה לא כוללת APK")
                    if (compareVersions(tag, BuildConfig.VERSION_NAME) <= 0) null else AppRelease(tag, url)
                } finally {
                    connection.disconnect()
                }
            }
            mainHandler.post { callback(result) }
        }
    }

    fun download(context: Context, release: AppRelease): Long {
        return runCatching {
            val request = DownloadManager.Request(Uri.parse(release.apkUrl))
                .setTitle("עדכון סוללת אוזניות")
                .setDescription("מוריד גרסה ${release.versionName}")
                .setMimeType(APK_MIME)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setDestinationInExternalFilesDir(
                    context, Environment.DIRECTORY_DOWNLOADS,
                    "FastPairBatteryWidget-${release.versionName}.apk"
                )
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
        }.getOrDefault(-1L)
    }

    private fun compareVersions(remote: String, local: String): Int {
        val a = remote.split('.').map { it.toIntOrNull() ?: 0 }
        val b = local.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(i) { 0 }
            val right = b.getOrElse(i) { 0 }
            if (left != right) return left.compareTo(right)
        }
        return 0
    }
}
