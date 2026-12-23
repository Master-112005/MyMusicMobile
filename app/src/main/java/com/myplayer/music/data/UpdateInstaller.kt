package com.myplayer.music.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Downloads a release APK, checks that it belongs to MyMusic and is signed by
 * the same key, then hands it to Android's package installer.
 */
object UpdateInstaller {
    private val busy = AtomicBoolean(false)

    private class Blocked(val reason: String, message: String) : Exception(message)

    suspend fun install(
        context: Context,
        release: UpdateRelease,
        onProgress: (Int) -> Unit,
    ): InstallOutcome {
        val url = release.apkUrl.trim()
        if (url.isEmpty()) {
            return InstallOutcome(false, "none", "This release has no APK attached.")
        }
        val appContext = context.applicationContext
        if (!appContext.packageManager.canRequestPackageInstalls()) {
            openUnknownSourcesSettings(appContext)
            return InstallOutcome(
                started = false,
                mode = "permission",
                error = "Allow installs from MyMusic in the settings screen, then tap Install update again.",
            )
        }
        if (!busy.compareAndSet(false, true)) {
            return InstallOutcome(false, "native", "An update download is already running.")
        }
        val target = File(updateCache(appContext), apkNameFor(release.apkName, url))
        try {
            return withContext(Dispatchers.IO) {
                try {
                    val stale = updateCache(appContext).listFiles()
                    stale?.forEach { file -> if (file.name != target.name) file.delete() }
                    downloadFile(url, target) { percent -> onProgress(percent) }
                    verifyUpdate(appContext, target)
                    onProgress(100)
                    withContext(Dispatchers.Main) {
                        try {
                            openInstaller(appContext, target)
                            InstallOutcome(started = true, mode = "native", error = null)
                        } catch (error: Exception) {
                            target.delete()
                            InstallOutcome(
                                false,
                                "native",
                                error.message ?: "could not open the installer",
                            )
                        }
                    }
                } catch (blocked: Blocked) {
                    target.delete()
                    InstallOutcome(false, "blocked", blocked.message ?: "Android blocked this update")
                } catch (error: Exception) {
                    target.delete()
                    InstallOutcome(
                        false,
                        "native",
                        error.message ?: "The update download failed. Check your connection and try again.",
                    )
                }
            }
        } finally {
            busy.set(false)
        }
    }

    private fun updateCache(context: Context): File {
        val directory = File(context.cacheDir, "music-updates")
        if (!directory.exists()) directory.mkdirs()
        return directory
    }

    private fun verifyUpdate(context: Context, apk: File) {
        val manager = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installed: PackageInfo = manager.getPackageInfo(context.packageName, flags)
        val archive: PackageInfo? = manager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw Blocked("invalid", "the download is not a valid APK")
        if (context.packageName != archive.packageName) {
            throw Blocked("package", "the downloaded file belongs to a different app, not MyMusic")
        }
        if (versionCodeOf(archive) < versionCodeOf(installed)) {
            throw Blocked("downgrade", "the downloaded build is older than the installed app")
        }
        val current = signerDigests(installed)
        val next = signerDigests(archive)
        if (current.isNotEmpty() && next.isNotEmpty() && current != next) {
            throw Blocked(
                "signature",
                "This update was signed with a different key, so Android will not " +
                    "install it over the current copy. Uninstall MyMusic once, install " +
                    "the APK from GitHub, and later updates will install normally.",
            )
        }
    }

    private fun versionCodeOf(info: PackageInfo): Long = info.longVersionCode

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo?): Set<String> {
        val digests = HashSet<String>()
        if (info == null) return digests
        val signing: SigningInfo? = info.signingInfo
        if (signing == null) return digests
        val signatures: Array<Signature>? = signing.apkContentsSigners
        if (signatures == null) return digests
        val sha256 = MessageDigest.getInstance("SHA-256")
        for (signature in signatures) {
            val digest = sha256.digest(signature.toByteArray())
            val hex = StringBuilder(digest.size * 2)
            for (value in digest) hex.append(String.format(Locale.ROOT, "%02x", value.toInt() and 0xFF))
            digests.add(hex.toString())
        }
        return digests
    }

    private fun openUnknownSourcesSettings(context: Context) {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + context.packageName),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: Exception) {
            // Some OEM builds hide the screen; the installer still prompts.
        }
    }

    private fun openInstaller(context: Context, apk: File) {
        val authority = context.packageName + ".fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun downloadFile(urlString: String, target: File, listener: (Int) -> Unit) {
        val parent = target.parentFile
        if (parent != null) parent.mkdirs()
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "MyMusic-Mobile")
        }
        try {
            connection.connect()
            val status = connection.responseCode
            if (status !in 200..299) throw IllegalStateException("download failed with HTTP $status")
            val total = connection.contentLengthLong
            var read = 0L
            var lastPercent = -1
            val buffer = ByteArray(1 shl 16)
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        output.write(buffer, 0, count)
                        read += count
                        if (total > 0) {
                            val percent = ((read * 100) / total).coerceIn(0L, 100L).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                listener(percent)
                            }
                        }
                    }
                }
            }
            if (read <= 0) throw IllegalStateException("downloaded an empty file")
        } finally {
            connection.disconnect()
        }
    }

    fun apkNameFor(requested: String?, urlString: String): String {
        var candidate = requested?.trim().orEmpty()
        if (candidate.isEmpty()) candidate = urlString
        val query = candidate.indexOf('?')
        if (query >= 0) candidate = candidate.substring(0, query)
        val slash = maxOf(candidate.lastIndexOf('/'), candidate.lastIndexOf('\\'))
        if (slash >= 0) candidate = candidate.substring(slash + 1)
        candidate = candidate.replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (candidate.isEmpty() || !candidate.lowercase(Locale.ROOT).endsWith(".apk")) {
            return "mymusic-update.apk"
        }
        return candidate
    }
}
