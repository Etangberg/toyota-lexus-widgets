package se.toyotalexuswidget.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

object AppUpdateDownloader {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        assetName: String,
    ): File = withContext(Dispatchers.IO) {
        if (!AppUpdateChecker.isAllowedDownloadUrl(downloadUrl)) {
            throw IOException("Blocked untrusted download URL")
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.filter { it.extension.equals("apk", ignoreCase = true) }?.forEach {
            it.delete()
        }

        val safeName = assetName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "ToyotaLexusWidget-update.apk" }
        val targetFile = File(updatesDir, safeName)

        val request = Request.Builder()
            .url(downloadUrl)
            .header("Accept", "application/octet-stream")
            .get()
            .build()

        client.newCall(request).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            if (!AppUpdateChecker.isAllowedDownloadUrl(finalUrl)) {
                throw IOException("Blocked untrusted redirect host")
            }
            if (!resp.isSuccessful) {
                throw IOException("Download failed (HTTP ${resp.code})")
            }
            val body = resp.body ?: throw IOException("Empty APK response")
            body.byteStream().use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }

        if (!targetFile.exists() || targetFile.length() < 100_000L) {
            targetFile.delete()
            throw IOException("Downloaded APK is incomplete")
        }
        targetFile
    }

    fun buildInstallIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
