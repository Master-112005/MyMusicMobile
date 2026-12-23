package com.myplayer.music.data

import android.content.Context
import com.myplayer.music.BuildConfig
import com.myplayer.music.core.HomeTunesCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/**
 * Update checks against the GitHub release feed, with update.json as a
 * fallback and an optional custom feed. This is the only network call in the
 * app outside HomeTunes, sends no identifiers, and can be switched off.
 */
class UpdateRepository(private val context: Context, private val store: Store) {
    private val appContext = context.applicationContext
    private val mutex = Mutex()

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    fun cachedRelease(): UpdateRelease? {
        val state = store.readUpdateCache() ?: return null
        val release = UpdateFeed.normalise(state.optJSONObject("release")) ?: return null
        return release.copy(checkedAt = state.optLong("checkedAt", 0L))
    }

    fun isDismissed(version: String?): Boolean {
        val dismissed = store.dismissedVersion()
        if (dismissed.isEmpty()) return false
        return HomeTunesCore.compareVersions(version ?: "", dismissed) == 0
    }

    fun dismiss(version: String?) {
        store.dismissVersion(version ?: "")
    }

    fun isAutoCheckEnabled(): Boolean = store.isAutoUpdateEnabled()

    fun setAutoCheckEnabled(enabled: Boolean) = store.setAutoUpdateEnabled(enabled)

    suspend fun checkForUpdates(force: Boolean = false): UpdateResult = withContext(Dispatchers.IO) {
        val state = store.readUpdateCache()
        val checkedAt = state?.optLong("checkedAt", 0L) ?: 0L
        val fresh = checkedAt > 0 && System.currentTimeMillis() - checkedAt < UpdateFeed.CACHE_WINDOW_MS
        if (!force && fresh && state != null) {
            val release = UpdateFeed.normalise(state.optJSONObject("release"))
            val error = state.optString("error", "").takeIf { state.has("error") && !state.isNull("error") }
            return@withContext UpdateResult(
                ok = error.isNullOrEmpty(),
                release = release,
                available = release != null && HomeTunesCore.isNewer(release.version, currentVersion),
                current = currentVersion,
                error = error,
                fromCache = true,
            )
        }

        mutex.withLock {
            val current = store.readUpdateCache() ?: state
            val previousRelease = UpdateFeed.normalise(current?.optJSONObject("release"))
            val previousCheckedAt = current?.optLong("checkedAt", 0L) ?: 0L
            try {
                val release = readFeed()
                store.writeUpdateState(System.currentTimeMillis(), release, null)
                UpdateResult(
                    ok = true,
                    release = release,
                    available = release != null && HomeTunesCore.isNewer(release.version, currentVersion),
                    current = currentVersion,
                    error = null,
                    fromCache = false,
                )
            } catch (error: Exception) {
                val message = if (isTimeout(error)) {
                    "The update server took too long to answer."
                } else {
                    "Could not reach the update server."
                }
                // Do not start the six-hour window on a failure: an offline
                // launch should not hide a new build until tomorrow.
                store.writeUpdateState(previousCheckedAt, previousRelease, message)
                UpdateResult(
                    ok = false,
                    release = previousRelease,
                    available = false,
                    current = currentVersion,
                    error = message,
                    fromCache = false,
                )
            }
        }
    }

    private fun isTimeout(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current is SocketTimeoutException) return true
            if (current.message?.contains("timed out", ignoreCase = true) == true) return true
            current = current.cause
        }
        return false
    }

    private fun readFeed(): UpdateRelease? {
        val custom = store.customUpdateFeed()
        if (custom.isNotEmpty()) {
            return UpdateFeed.normalise(fetchJson(custom, "application/json"))
        }

        var firstError: Exception? = null
        try {
            val api = fetchJson(UpdateFeed.DEFAULT_API, "application/vnd.github+json")
            val release = UpdateFeed.normalise(api)
            if (release != null) return release
        } catch (error: Exception) {
            firstError = error
        }
        try {
            val manifest = fetchJson(UpdateFeed.DEFAULT_FEED, "application/json")
            val release = UpdateFeed.normalise(manifest)
            if (release != null) return release
        } catch (error: Exception) {
            if (firstError == null) firstError = error
        }
        if (firstError != null) throw firstError
        return null
    }

    private fun fetchJson(url: String, accept: String): JSONObject? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 9000
            readTimeout = 9000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("Accept", accept)
            setRequestProperty("Cache-Control", "no-store")
        }
        try {
            val status = connection.responseCode
            if (status == 404) return null
            if (status !in 200..299) throw IOException("HTTP $status")
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            if (text.isBlank()) return null
            return JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }
}
