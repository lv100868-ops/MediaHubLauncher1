package com.mediahub.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class InstalledStatus(
    val installedPackage: String?,
    val versionName: String?
)

object AppLauncherHelper {

    fun checkInstalled(context: Context, packageNames: List<String>): InstalledStatus {
        val pm = context.packageManager
        for (pkg in packageNames) {
            if (pkg.isBlank()) continue
            try {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                return InstalledStatus(pkg, info.versionName ?: "已安装")
            } catch (_: PackageManager.NameNotFoundException) {
                // Continue checking fallback candidates
            }
        }
        return InstalledStatus(null, null)
    }

    fun launchApp(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    fun hasBundledApk(context: Context, assetName: String): Boolean {
        if (assetName.isBlank()) return false
        return try {
            val list = context.assets.list("apks") ?: emptyArray()
            list.contains(assetName)
        } catch (_: Exception) {
            false
        }
    }

    suspend fun extractBundledApk(context: Context, assetName: String): File = withContext(Dispatchers.IO) {
        val outDir = File(context.cacheDir, "apks").apply { mkdirs() }
        val outFile = File(outDir, assetName)
        context.assets.open("apks/$assetName").use { input ->
            FileOutputStream(outFile).use { output ->
                input.copyTo(output)
            }
        }
        outFile
    }

    suspend fun fetchLatestRelease(repo: String, keyword: String): ReleaseInfo = withContext(Dispatchers.IO) {
        val apiUrl = "https://api.github.com/repos/$repo/releases/latest"
        val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 15000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "MediaHubLauncher-Android")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("GitHub API 返回 HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "latest")
            val htmlUrl = json.optString("html_url", "https://github.com/$repo/releases")
            val assets = json.optJSONArray("assets")

            val apkCandidates = mutableListOf<Pair<String, String>>()
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val item = assets.getJSONObject(i)
                    val name = item.optString("name", "")
                    val url = item.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                        apkCandidates.add(name to url)
                    }
                }
            }

            val preferredAbi = if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) "arm64" else "armeabi"
            val matched = apkCandidates.firstOrNull { (name, _) ->
                keyword.isNotBlank() && name.contains(keyword, ignoreCase = true)
            } ?: apkCandidates.firstOrNull { (name, _) ->
                name.contains(preferredAbi, ignoreCase = true)
            } ?: apkCandidates.firstOrNull()

            if (matched == null) {
                throw IllegalStateException("未在 $repo 最新版本中找到 APK 文件")
            }

            ReleaseInfo(
                tagName = tagName,
                assetName = matched.first,
                downloadUrl = matched.second,
                htmlUrl = htmlUrl
            )
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadApk(
        context: Context,
        rawUrl: String,
        mirrorPrefix: String,
        fileName: String,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val finalUrl = if (mirrorPrefix.isNotBlank()) {
            val cleanPrefix = if (mirrorPrefix.endsWith("/")) mirrorPrefix else "$mirrorPrefix/"
            cleanPrefix + rawUrl
        } else {
            rawUrl
        }

        val outDir = File(context.cacheDir, "apks").apply { mkdirs() }
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val outFile = File(outDir, safeName)

        var currentUrl = finalUrl
        var redirects = 0
        while (redirects < 5) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("User-Agent", "MediaHubLauncher-Android")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("下载重定向失败")
                currentUrl = loc
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("下载失败：HTTP $code")
            }

            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(8192)
                    var downloaded = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0) {
                            onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            conn.disconnect()
            onProgress(1f)
            return@withContext outFile
        }
        throw IllegalStateException("下载重定向次数过多")
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun installApk(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    fun openUrl(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
