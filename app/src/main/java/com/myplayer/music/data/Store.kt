package com.myplayer.music.data

import android.content.Context
import android.content.SharedPreferences
import com.myplayer.music.core.HomeTunesCore
import org.json.JSONArray
import org.json.JSONObject

/** Persistent key/value storage used by the recommender as well. */
interface KeyValueStorage {
    fun getItem(key: String): String?
    fun setItem(key: String, value: String)
    fun removeItem(key: String)
}

/**
 * Local persistence. The key names mirror the previous WebView localStorage
 * keys so the semantics (and the recommender's desktop-compatible keys) stay
 * the same even though the values now live in SharedPreferences.
 */
class Store(context: Context) : KeyValueStorage {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("mymusic", Context.MODE_PRIVATE)

    override fun getItem(key: String): String? = prefs.getString(key, null)

    override fun setItem(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun removeItem(key: String) {
        prefs.edit().remove(key).apply()
    }

    // ------------------------------------------------------------ connection

    fun readConnection(): Connection? {
        val raw = getItem(KEY_CONNECTION) ?: return null
        return runCatching {
            val saved = JSONObject(raw)
            val serverUrl = saved.optString("serverUrl")
            val key = saved.optString("key")
            if (serverUrl.isBlank() || key.isBlank()) return null
            val validKey = Regex("^[a-f0-9]{64}$", RegexOption.IGNORE_CASE).matches(key) || key.length >= 16
            if (!validKey) return null
            Connection(
                serverUrl = HomeTunesCore.normalizeServerUrl(serverUrl),
                key = key,
                deviceName = saved.optString("deviceName", "MyMusic Mobile").ifBlank { "MyMusic Mobile" },
                pairedAt = saved.optLong("pairedAt", System.currentTimeMillis()).takeIf { it > 0 } ?: System.currentTimeMillis(),
            )
        }.getOrNull()
    }

    fun saveConnection(next: Connection?) {
        if (next == null) {
            removeItem(KEY_CONNECTION)
            return
        }
        setItem(
            KEY_CONNECTION,
            JSONObject()
                .put("serverUrl", next.serverUrl)
                .put("key", next.key)
                .put("deviceName", next.deviceName)
                .put("pairedAt", next.pairedAt)
                .toString(),
        )
    }

    fun readDeviceName(fallback: String): String = getItem(KEY_DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: fallback

    fun saveDeviceName(name: String) = setItem(KEY_DEVICE_NAME, name)

    // ------------------------------------------------------------ tailscale

    fun isTailscaleEnabled(): Boolean = getItem(KEY_TAILSCALE_ENABLED) == "true"

    fun saveTailscaleEnabled(enabled: Boolean) {
        if (enabled) setItem(KEY_TAILSCALE_ENABLED, "true") else removeItem(KEY_TAILSCALE_ENABLED)
    }

    // ------------------------------------------------------------ collection state

    fun readFavorites(): Set<String> = runCatching {
        val array = JSONArray(getItem(KEY_FAVORITES) ?: "[]")
        array.toStringList().toSet()
    }.getOrDefault(emptySet())

    fun saveFavorites(favorites: Set<String>) = setItem(KEY_FAVORITES, JSONArray(favorites.toList()).toString())

    fun readPlaylists(): List<Playlist> = runCatching {
        val array = JSONArray(getItem(KEY_PLAYLISTS) ?: "[]")
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id")
            val name = item.optString("name")
            val tracks = item.optJSONArray("tracks") ?: return@mapNotNull null
            if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
            Playlist(
                id = id,
                name = name,
                tracks = tracks.toStringList(),
                cover = item.optString("cover"),
            )
        }
    }.getOrDefault(emptyList())

    fun savePlaylists(playlists: List<Playlist>) {
        val array = JSONArray()
        for (playlist in playlists) {
            array.put(
                JSONObject()
                    .put("id", playlist.id)
                    .put("name", playlist.name)
                    .put("tracks", JSONArray(playlist.tracks))
                    .put("cover", playlist.cover),
            )
        }
        setItem(KEY_PLAYLISTS, array.toString())
    }

    fun readSortMode(): String {
        val saved = getItem(KEY_SORT_MODE)
        return if (saved == "title" || saved == "date-added") saved else "manual"
    }

    fun saveSortMode(mode: String) = setItem(KEY_SORT_MODE, mode)

    fun readShuffle(): Boolean = getItem(KEY_SHUFFLE) == "true"

    fun saveShuffle(value: Boolean) = setItem(KEY_SHUFFLE, value.toString())

    fun readRepeatMode(): String {
        val saved = getItem(KEY_REPEAT_MODE)
        return if (saved == "off" || saved == "all" || saved == "one") saved else "all"
    }

    fun saveRepeatMode(mode: String) = setItem(KEY_REPEAT_MODE, mode)

    fun readMuted(): Boolean = getItem(KEY_MUTED) == "true"

    fun saveMuted(muted: Boolean) = setItem(KEY_MUTED, muted.toString())

    fun readVolume(): Int? = getItem(KEY_VOLUME)?.toFloatOrNull()?.toInt()?.coerceIn(0, 100)

    fun saveVolume(volume: Int) = setItem(KEY_VOLUME, volume.toString())

    fun readLastPlayedTrack(): String? = getItem(KEY_LAST_TRACK)?.takeIf { it.isNotBlank() }

    fun saveLastPlayedTrack(path: String?) {
        if (path == null) removeItem(KEY_LAST_TRACK) else setItem(KEY_LAST_TRACK, path)
    }

    fun readLastPosition(): LastPosition? = runCatching {
        val obj = JSONObject(getItem(KEY_LAST_POSITION) ?: "null")
        val path = obj.optString("path")
        if (path.isEmpty()) return null
        val time = obj.optDouble("time", 0.0)
        if (!time.isFinite() || time < 0) return null
        LastPosition(path, time)
    }.getOrNull()

    fun saveLastPosition(position: LastPosition?) {
        if (position == null) removeItem(KEY_LAST_POSITION)
        else setItem(KEY_LAST_POSITION, JSONObject().put("path", position.path).put("time", position.time).toString())
    }

    fun readPlaybackSource(): PlaybackSource? = runCatching {
        val obj = JSONObject(getItem(KEY_PLAYBACK_SOURCE) ?: "null")
        when (obj.optString("type")) {
            "playlist" -> obj.optString("id").takeIf { it.isNotBlank() }?.let { PlaybackSource("playlist", it) }
            "favorites", "recommendations", "all" -> PlaybackSource(obj.optString("type"))
            else -> null
        }
    }.getOrNull()

    fun savePlaybackSource(source: PlaybackSource?) {
        if (source == null) {
            removeItem(KEY_PLAYBACK_SOURCE)
            return
        }
        val obj = JSONObject().put("type", source.type)
        if (source.type == "playlist" && source.id != null) obj.put("id", source.id)
        setItem(KEY_PLAYBACK_SOURCE, obj.toString())
    }

    // ------------------------------------------------------------ library metadata

    fun readOrder(): List<String> = runCatching {
        JSONArray(getItem(KEY_ORDER) ?: "[]").toStringList()
    }.getOrDefault(emptyList())

    fun saveOrder(paths: List<String>) = setItem(KEY_ORDER, JSONArray(paths).toString())

    fun readAddedDates(): MutableMap<String, Long> = runCatching {
        val obj = JSONObject(getItem(KEY_ADDED) ?: "{}")
        val result = LinkedHashMap<String, Long>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.optLong(key, -1L)
            if (value > 0) result[key] = value
        }
        result
    }.getOrDefault(LinkedHashMap())

    fun saveAddedDates(added: Map<String, Long>) {
        val obj = JSONObject()
        for ((key, value) in added) obj.put(key, value)
        setItem(KEY_ADDED, obj.toString())
    }

    // ------------------------------------------------------------ update state

    fun readUpdateCache(): JSONObject? = getItem(KEY_UPDATE_STATE)?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun writeUpdateState(checkedAt: Long, release: UpdateRelease?, error: String?) {
        setItem(
            KEY_UPDATE_STATE,
            JSONObject()
                .put("checkedAt", checkedAt)
                .put("release", release?.toJson() ?: JSONObject.NULL)
                .put("error", error ?: JSONObject.NULL)
                .toString(),
        )
    }

    fun dismissedVersion(): String = HomeTunesCore.cleanVersion(getItem(KEY_UPDATE_DISMISSED) ?: "")

    fun dismissVersion(version: String) = setItem(KEY_UPDATE_DISMISSED, HomeTunesCore.cleanVersion(version))

    fun isAutoUpdateEnabled(): Boolean = getItem(KEY_UPDATE_AUTO) != "off"

    fun setAutoUpdateEnabled(enabled: Boolean) {
        if (enabled) removeItem(KEY_UPDATE_AUTO) else setItem(KEY_UPDATE_AUTO, "off")
    }

    fun customUpdateFeed(): String = getItem(KEY_UPDATE_FEED)?.trim().orEmpty()

    companion object {
        const val KEY_CONNECTION = "mymusic.connection.v1"
        const val KEY_DEVICE_NAME = "mymusic.deviceName"
        const val KEY_TAILSCALE_ENABLED = "mymusic.builtinTailscaleEnabled"
        const val KEY_FAVORITES = "favorites"
        const val KEY_PLAYLISTS = "playlists"
        const val KEY_SORT_MODE = "musicSortMode"
        const val KEY_SHUFFLE = "shuffle"
        const val KEY_REPEAT_MODE = "repeatMode"
        const val KEY_MUTED = "muted"
        const val KEY_VOLUME = "volume"
        const val KEY_LAST_TRACK = "lastPlayedTrack"
        const val KEY_LAST_POSITION = "lastPlayedPosition"
        const val KEY_PLAYBACK_SOURCE = "playbackSource"
        const val KEY_ORDER = "music-order:hometunes"
        const val KEY_ADDED = "music-added:hometunes"
        const val KEY_UPDATE_STATE = "mymusic.update.state.v1"
        const val KEY_UPDATE_DISMISSED = "mymusic.update.dismissed.v1"
        const val KEY_UPDATE_AUTO = "mymusic.update.auto.v1"
        const val KEY_UPDATE_FEED = "mymusic.updateFeed"
    }
}
