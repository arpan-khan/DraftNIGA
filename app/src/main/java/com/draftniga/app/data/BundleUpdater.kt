package com.draftniga.app.data

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest






object BundleUpdater {
    data class Progress(val step: String, val done: Int, val total: Int, val bytes: Long = 0L)

    sealed interface Outcome {
        data class UpToDate(val hash: String, val warning: String? = null) : Outcome
        data class Updated(
            val hash: String,
            val files: Int,
            val bytes: Long,
            val warning: String? = null,
        ) : Outcome
        data class Failed(val message: String) : Outcome
    }

    data class TierListResult(
        val outcome: Outcome,
        val etag: String? = null,
        val lastModified: String? = null,
    )

    fun installedHash(context: Context): String? {
        val text = BundleRepository.readText(context, "version.json") ?: return null
        return runCatching { JSONObject(text).optString("bundleHash", "") }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    suspend fun update(
        context: Context,
        baseUrl: String,
        onProgress: (Progress) -> Unit = {},
    ): Outcome {
        val base = baseUrl.trim().trimEnd('/')
        if (base.isBlank()) return Outcome.Failed("No remote URL")
        val staging = BundleRepository.stagingDir(context)
        fun cleanupStaging() {
            runCatching { if (staging.exists()) staging.deleteRecursively() }
        }
        fun fail(message: String): Outcome {
            cleanupStaging()
            return Outcome.Failed(message)
        }
        return try {
            onProgress(Progress("version", 0, 1))
            val versionText = fetchText("$base/version.json")
            val remoteVersion = JSONObject(versionText)
            val remoteHash = remoteVersion.optString("bundleHash", "")
            if (remoteHash.isBlank()) return fail("version.json has no bundleHash")
            val localHash = installedHash(context)
            if (localHash == remoteHash) {
                return Outcome.UpToDate(remoteHash)
            }

            onProgress(Progress("manifest", 0, 1))
            val manifestText = fetchText("$base/manifest.json")
            val manifest = BundleRepository.parseManifest(manifestText)
            if (manifest.bundleHash.isNotBlank() && manifest.bundleHash != remoteHash) {
                return fail("manifest hash does not match version")
            }
            if (manifest.files.isEmpty()) return fail("manifest has no files")
            if (manifest.files.any { !isSafePackPath(it.path) }) return fail("manifest has an unsafe file path")

            if (staging.exists()) staging.deleteRecursively()
            if (!staging.mkdirs()) return Outcome.Failed("Cannot create staging folder")

            var bytes = 0L
            manifest.files.forEachIndexed { index, file ->
                onProgress(Progress("download", index, manifest.files.size))
                val target = File(staging, file.path)
                target.parentFile?.mkdirs()
                val data = fetchBytes("$base/${file.path.trimStart('/')}")
                if (file.bytes > 0 && data.size.toLong() != file.bytes) {
                    return fail("${file.path}: expected ${file.bytes} bytes, got ${data.size}")
                }
                if (file.sha256.isNotBlank()) {
                    val actual = sha256(data)
                    if (!actual.equals(file.sha256, ignoreCase = true)) {
                        return fail("${file.path}: sha256 mismatch")
                    }
                }
                target.writeBytes(data)
                bytes += data.size
            }
            onProgress(Progress("verify", manifest.files.size, manifest.files.size, bytes))

            
            val stagedVersion = File(staging, "version.json")
            if (!stagedVersion.isFile) {
                stagingVersionFallback(context, staging, remoteVersion)
            }
            if (!BundleRepository.requiredFiles.all { File(staging, it).isFile && File(staging, it).length() > 0 }) {
                return fail("pack incomplete")
            }
            validateStaged(staging, remoteHash)?.let { return fail(it) }

            onProgress(Progress("swap", 0, 1))
            ensureRollbackSnapshot(context)
            if (!swapIn(context, staging)) {
                return fail("new pack failed validation")
            }
            onProgress(Progress("done", 1, 1, bytes))
            Outcome.Updated(remoteHash, manifest.files.size, bytes)
        } catch (t: Throwable) {
            cleanupStaging()
            Outcome.Failed(t.message ?: t.javaClass.simpleName)
        }
    }

    
    internal fun isSafePackPath(path: String): Boolean {
        val p = path.trim().replace('\\', '/')
        if (p.isEmpty() || p.startsWith("/") || p.contains(':') || p.contains("://")) return false
        return p.split('/').none { it.isEmpty() || it == "." || it == ".." }
    }

    
    private fun validateStaged(staging: File, expectedHash: String): String? {
        fun parse(name: String): JSONObject? = runCatching {
            JSONObject(File(staging, name).readText(Charsets.UTF_8))
        }.getOrNull()
        val catalogText = runCatching { File(staging, "catalog.json").readText(Charsets.UTF_8) }.getOrNull()
            ?: return "catalog.json unreadable"
        val catalog = runCatching { JSONObject(catalogText) }.getOrNull() ?: return "catalog.json is invalid"
        val heroes = catalog.optJSONArray("heroes") ?: return "catalog.json has no heroes"
        if (heroes.length() == 0) return "catalog.json has no heroes"
        val known = HashSet<Int>(heroes.length())
        for (i in 0 until heroes.length()) {
            val h = heroes.optJSONObject(i) ?: return "catalog.json has an invalid hero"
            val id = h.optInt("id", -1)
            if (id <= 0) return "catalog.json has an invalid hero id"
            known += id
            val images = h.optJSONObject("images") ?: return "hero $id has no images"
            for (kind in listOf("head", "card")) {
                val path = images.optString(kind, "").trim()
                if (path.isBlank()) return "hero $id has no $kind image"
                if (!isSafePackPath(path)) return "hero $id has an unsafe image path"
                val file = File(staging, path)
                if (!(file.isFile && file.length() > 0)) return "hero $id is missing $kind image"
            }
        }
        val stats = parse("stats.json") ?: return "stats.json is invalid"
        val periods = stats.optJSONObject("periods")
        if (periods == null || periods.length() == 0) return "stats.json has no periods"
        val tierText = runCatching { File(staging, "tierlist.json").readText(Charsets.UTF_8) }.getOrNull()
            ?: return "tierlist.json unreadable"
        BundleRepository.validateTierList(tierText, known)?.let { return "tierlist.json: $it" }
        val version = parse("version.json") ?: return "version.json is invalid"
        val hash = version.optString("bundleHash", "")
        if (hash.isBlank()) return "version.json has no bundleHash"
        if (expectedHash.isNotBlank() && hash != expectedHash) {
            return "version.json hash does not match version"
        }
        return null
    }

    







    suspend fun syncTierList(
        context: Context,
        url: String,
        etag: String? = null,
        lastModified: String? = null,
        onProgress: (Progress) -> Unit = {},
    ): TierListResult {
        val target = TierListSource.normalizeUrl(url)
        if (target.isBlank()) return TierListResult(Outcome.Failed("No tier-list URL"))
        if (!target.startsWith("https://") && !target.startsWith("http://")) {
            return TierListResult(Outcome.Failed("Tier-list URL must be HTTP(S)"))
        }
        return try {
            onProgress(Progress("tierlist", 0, 1))
            val response = fetch(target, etag, lastModified)
            if (response.code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                onProgress(Progress("done", 1, 1))
                return TierListResult(
                    Outcome.UpToDate("editorial"),
                    response.etag ?: etag,
                    response.lastModified ?: lastModified,
                )
            }
            if (response.code !in 200..299) {
                return TierListResult(Outcome.Failed("HTTP ${response.code} for tierlist.json"))
            }
            val text = String(response.bytes, Charsets.UTF_8)
            val problem = BundleRepository.validateTierList(text, knownHeroIds(context))
            if (problem != null) return TierListResult(Outcome.Failed("tierlist.json: $problem"))

            val current = BundleRepository.readText(context, "tierlist.json")
            if (current != null && current == text) {
                onProgress(Progress("done", 1, 1))
                return TierListResult(
                    Outcome.UpToDate("editorial"),
                    response.etag,
                    response.lastModified,
                )
            }

            val file = BundleRepository.editorialFile(context)
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(text, Charsets.UTF_8)
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
            val bytes = response.bytes.size.toLong()
            onProgress(Progress("done", 1, 1, bytes))
            TierListResult(
                Outcome.Updated("editorial", 1, bytes),
                response.etag,
                response.lastModified,
            )
        } catch (t: Throwable) {
            TierListResult(Outcome.Failed(t.message ?: t.javaClass.simpleName))
        }
    }

    
    suspend fun syncEditorial(
        context: Context,
        baseUrl: String,
        onProgress: (Progress) -> Unit = {},
    ): Outcome {
        val base = baseUrl.trim().trimEnd('/')
        if (base.isBlank()) return Outcome.Failed("No remote URL")
        return syncTierList(context, "$base/tierlist.json", onProgress = onProgress).outcome
    }

    private fun knownHeroIds(context: Context): Set<Int> {
        val text = BundleRepository.readText(context, "catalog.json") ?: return emptySet()
        val arr = runCatching { JSONObject(text).optJSONArray("heroes") }.getOrNull() ?: return emptySet()
        val out = HashSet<Int>(arr.length())
        for (i in 0 until arr.length()) {
            val id = arr.optJSONObject(i)?.optInt("id", -1) ?: -1
            if (id > 0) out += id
        }
        return out
    }

    private fun stagingVersionFallback(context: Context, staging: File, remoteVersion: JSONObject) {
        
        if (!File(staging, "version.json").isFile) {
            File(staging, "version.json").writeText(remoteVersion.toString())
        }
    }

    



    fun ensureRollbackSnapshot(context: Context) {
        if (!BundleRepository.hasUpdatedBundle(context)) return
        val current = BundleRepository.currentDir(context)
        val previous = BundleRepository.previousDir(context)
        if (previous.isDirectory) return
        runCatching { current.copyRecursively(previous, overwrite = true) }
    }

    
    internal fun swapIn(context: Context, staging: File): Boolean = swapIn(context.filesDir, staging)

    internal fun swapIn(root: File, staging: File): Boolean {
        val current = BundleRepository.currentDir(root)
        val previous = BundleRepository.previousDir(root)
        return try {
            if (current.exists()) {
                if (previous.exists()) previous.deleteRecursively()
                previous.parentFile?.mkdirs()
                if (!current.renameTo(previous)) {
                    current.copyRecursively(previous, overwrite = true)
                    current.deleteRecursively()
                }
            }
            if (!staging.renameTo(current)) {
                staging.copyRecursively(current, overwrite = true)
                staging.deleteRecursively()
            }
            if (!BundleRepository.hasUpdatedBundle(root)) {
                if (previous.exists()) {
                    current.deleteRecursively()
                    if (!previous.renameTo(current)) {
                        previous.copyRecursively(current, overwrite = true)
                        previous.deleteRecursively()
                    }
                }
                false
            } else {
                BundleRepository.clearEditorialOverride(root)
                true
            }
        } catch (_: Throwable) {
            
            runCatching {
                if (current.exists() && !BundleRepository.hasUpdatedBundle(root)) current.deleteRecursively()
                if (!current.exists() && previous.isDirectory) {
                    if (!previous.renameTo(current)) {
                        previous.copyRecursively(current, overwrite = true)
                        previous.deleteRecursively()
                    }
                }
            }
            false
        }
    }

    fun rollback(context: Context): Boolean {
        val current = BundleRepository.currentDir(context)
        val previous = BundleRepository.previousDir(context)
        if (!previous.isDirectory) return false
        if (!BundleRepository.requiredFiles.all { File(previous, it).isFile }) return false
        return try {
            val failed = File(context.filesDir, "bundle/failed")
            if (failed.exists()) failed.deleteRecursively()
            if (current.exists()) current.renameTo(failed)
            if (!previous.renameTo(current)) {
                previous.copyRecursively(current, overwrite = true)
                previous.deleteRecursively()
            }
            if (failed.exists()) failed.deleteRecursively()
            BundleRepository.hasUpdatedBundle(context)
        } catch (_: Throwable) {
            false
        }
    }

    fun hasRollback(context: Context): Boolean {
        val previous = BundleRepository.previousDir(context)
        return previous.isDirectory && BundleRepository.requiredFiles.all { File(previous, it).isFile }
    }

    private data class FetchResponse(
        val code: Int,
        val bytes: ByteArray,
        val etag: String?,
        val lastModified: String?,
    )

    private fun fetchText(url: String): String = String(fetchBytes(url), Charsets.UTF_8)

    private fun fetchBytes(url: String): ByteArray = fetch(url).bytes

    private fun fetch(
        url: String,
        etag: String? = null,
        lastModified: String? = null,
    ): FetchResponse {
        var current = url
        repeat(6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 45_000
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("User-Agent", "DraftNIGA-Updater/1.1")
                setRequestProperty("Cache-Control", "no-cache")
                if (!etag.isNullOrBlank()) setRequestProperty("If-None-Match", etag)
                if (!lastModified.isNullOrBlank()) setRequestProperty("If-Modified-Since", lastModified)
            }
            try {
                val code = conn.responseCode
                
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    return FetchResponse(
                        code = code,
                        bytes = ByteArray(0),
                        etag = conn.getHeaderField("ETag"),
                        lastModified = conn.getHeaderField("Last-Modified"),
                    )
                }
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    if (location.isNullOrBlank()) {
                        
                        
                        return FetchResponse(
                            code = code,
                            bytes = ByteArray(0),
                            etag = conn.getHeaderField("ETag"),
                            lastModified = conn.getHeaderField("Last-Modified"),
                        )
                    }
                    current = if (location.startsWith("http")) {
                        location
                    } else {
                        URL(URL(current), location).toString()
                    }
                    return@repeat
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.use { it.readBytes() } ?: ByteArray(0)
                return FetchResponse(
                    code = code,
                    bytes = body,
                    etag = conn.getHeaderField("ETag"),
                    lastModified = conn.getHeaderField("Last-Modified"),
                )
            } finally {
                conn.disconnect()
            }
        }
        error("Too many redirects")
    }

    fun sha256(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
