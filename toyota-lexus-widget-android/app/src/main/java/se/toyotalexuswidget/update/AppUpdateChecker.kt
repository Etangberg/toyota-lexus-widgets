package se.toyotalexuswidget.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import se.toyotalexuswidget.api.VehicleConstants
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val versionName: String,
    val assetName: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val releaseNotes: String,
)

data class UpdateCheckResult(
    val appUpdate: AppUpdateInfo?,
    val upstreamClientVersion: String?,
    val upstreamClientVersionNewer: Boolean,
    val error: String? = null,
)

object AppUpdateChecker {

    const val RELEASES_LATEST_URL =
        "https://api.github.com/repos/${VehicleConstants.GITHUB_OWNER}/${VehicleConstants.GITHUB_REPO}/releases/latest"
    const val PYTOYODA_CONST_URL =
        "https://raw.githubusercontent.com/pytoyoda/pytoyoda/main/pytoyoda/const.py"

    private val SEMVER_REGEX = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)$")
    private val PYTOYODA_VERSION_REGEX = Regex("""CLIENT_VERSION\s*=\s*["'](\d+\.\d+\.\d+)["']""")

    private val defaultClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    suspend fun checkForUpdates(
        currentAppVersion: String,
        activeClientVersion: String,
        releasesUrl: String = RELEASES_LATEST_URL,
        pytoyodaConstUrl: String = PYTOYODA_CONST_URL,
        assetPrefix: String = VehicleConstants.RELEASE_ASSET_PREFIX,
        httpClient: OkHttpClient = defaultClient,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        var appUpdate: AppUpdateInfo? = null
        var upstreamVersion: String? = null
        val errors = mutableListOf<String>()

        try {
            val req = Request.Builder()
                .url(releasesUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "ToyotaLexusWidget/$currentAppVersion")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    appUpdate = parseReleaseForAsset(body, assetPrefix, currentAppVersion)
                } else if (resp.code != 404) {
                    errors.add("Releases HTTP ${resp.code}")
                }
            }
        } catch (e: Exception) {
            errors.add("Releases: ${e.message ?: "network error"}")
        }

        try {
            val req = Request.Builder()
                .url(pytoyodaConstUrl)
                .header("User-Agent", "ToyotaLexusWidget/$currentAppVersion")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    upstreamVersion = parsePytoyodaClientVersion(body)
                } else {
                    errors.add("Upstream HTTP ${resp.code}")
                }
            }
        } catch (e: Exception) {
            errors.add("Upstream: ${e.message ?: "network error"}")
        }

        val upstreamNewer = upstreamVersion != null &&
            compareSemver(upstreamVersion!!, activeClientVersion) > 0

        UpdateCheckResult(
            appUpdate = appUpdate,
            upstreamClientVersion = upstreamVersion,
            upstreamClientVersionNewer = upstreamNewer,
            error = errors.takeIf { it.isNotEmpty() }?.joinToString("; "),
        )
    }

    fun isValidSemver(value: String): Boolean = SEMVER_REGEX.matches(value.trim())

    fun compareSemver(a: String, b: String): Int {
        val pa = parseSemverParts(a) ?: return 0
        val pb = parseSemverParts(b) ?: return 0
        for (i in 0..2) {
            if (pa[i] != pb[i]) return pa[i].compareTo(pb[i])
        }
        return 0
    }

    private fun parseSemverParts(version: String): IntArray? {
        val m = SEMVER_REGEX.matchEntire(version.trim().removePrefix("v")) ?: return null
        return intArrayOf(
            m.groupValues[1].toInt(),
            m.groupValues[2].toInt(),
            m.groupValues[3].toInt(),
        )
    }

    fun parsePytoyodaClientVersion(constPyContent: String): String? =
        PYTOYODA_VERSION_REGEX.find(constPyContent)?.groupValues?.getOrNull(1)

    fun parseReleaseForAsset(
        releaseJson: String,
        assetPrefix: String,
        currentAppVersion: String,
    ): AppUpdateInfo? {
        if (releaseJson.isBlank()) return null
        val root = JSONObject(releaseJson)
        if (root.optBoolean("draft", false)) return null

        val releasePageUrl = root.optString("html_url", "")
        val notes = root.optString("body", "").trim().take(400)
        val assets = root.optJSONArray("assets") ?: return null
        val pattern = Regex("^${Regex.escape(assetPrefix)}(\\d+\\.\\d+\\.\\d+)\\.apk$")

        var best: AppUpdateInfo? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            val match = pattern.matchEntire(name) ?: continue
            val assetVersion = match.groupValues[1]
            val downloadUrl = asset.optString("browser_download_url", "")
            if (downloadUrl.isBlank() || !isAllowedDownloadUrl(downloadUrl)) continue
            if (compareSemver(assetVersion, currentAppVersion) <= 0) continue

            if (best == null || compareSemver(assetVersion, best.versionName) > 0) {
                best = AppUpdateInfo(
                    versionName = assetVersion,
                    assetName = name,
                    downloadUrl = downloadUrl,
                    releasePageUrl = releasePageUrl,
                    releaseNotes = notes,
                )
            }
        }
        return best
    }

    fun isAllowedDownloadUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps) return false
        val host = parsed.host.lowercase()
        return host == "github.com" || host.endsWith(".githubusercontent.com")
    }
}
