package com.draftniga.app.update

import com.draftniga.app.data.TierListSource
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tag: String,
    val releaseUrl: String,
    val apkUrl: String?,
)

sealed interface UpdateCheckResult {
    data class Available(val version: String, val releaseUrl: String, val downloadUrl: String) : UpdateCheckResult
    data class UpToDate(val version: String) : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

object UpdateChecker {
    val API_URL: String =
        "https://api.github.com/repos/${TierListSource.OWNER}/${TierListSource.REPOSITORY}/releases/latest"

    private val VERSION_PATTERN = Regex("""^[vV]?(\d+)(?:\.(\d+))?(?:\.(\d+))?""")

    private fun versionParts(tag: String): List<Int>? {
        val match = VERSION_PATTERN.find(tag.trim()) ?: return null
        return (1..3).map { index -> match.groupValues[index].toIntOrNull() ?: 0 }
    }

    fun compareVersions(a: String, b: String): Int? {
        val left = versionParts(a) ?: return null
        val right = versionParts(b) ?: return null
        for (index in 0 until 3) {
            val diff = left[index].compareTo(right[index])
            if (diff != 0) return diff
        }
        return 0
    }

    fun isNewerVersion(latestTag: String, currentVersion: String): Boolean =
        (compareVersions(latestTag, currentVersion) ?: 0) > 0

    fun parseLatestRelease(json: String): ReleaseInfo? = runCatching {
        val root = JSONObject(json)
        val rawTag = root.optString("tag_name", "").trim()
        if (rawTag.isEmpty()) return@runCatching null
        val version = rawTag.removePrefix("v").removePrefix("V")
        val fallbackUrl = "https://github.com/${TierListSource.OWNER}/${TierListSource.REPOSITORY}/releases/latest"
        val releaseUrl = root.optString("html_url", "").ifBlank { fallbackUrl }
        var apkUrl: String? = null
        root.optJSONArray("assets")?.let { assets ->
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                    apkUrl = url
                    break
                }
            }
        }
        ReleaseInfo(version, releaseUrl, apkUrl)
    }.getOrNull()

    fun check(currentVersion: String): UpdateCheckResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "release-check")
            }
            val code = connection.responseCode
            when {
                code == 404 -> return UpdateCheckResult.Failed("No releases published")
                code == 403 || code == 429 -> return UpdateCheckResult.Failed("GitHub rate limit; try later")
                code !in 200..299 -> return UpdateCheckResult.Failed("GitHub returned $code")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val release = parseLatestRelease(body)
                ?: return UpdateCheckResult.Failed("Unexpected release response")
            if (isNewerVersion(release.tag, currentVersion)) {
                UpdateCheckResult.Available(
                    version = release.tag,
                    releaseUrl = release.releaseUrl,
                    downloadUrl = release.apkUrl ?: release.releaseUrl,
                )
            } else {
                UpdateCheckResult.UpToDate(release.tag)
            }
        } catch (_: Exception) {
            UpdateCheckResult.Failed("Offline or GitHub unreachable")
        } finally {
            connection?.disconnect()
        }
    }
}
