package com.myplayer.music.data

import org.json.JSONArray
import org.json.JSONObject

data class Connection(
    val serverUrl: String,
    val key: String,
    val deviceName: String,
    val pairedAt: Long,
)

data class Track(
    val id: String,
    val path: String,
    val filename: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String = "",
    val composer: String = "",
    val trackNumber: Int? = null,
    val disc: Int? = null,
    val year: Int? = null,
    val genre: String = "",
    val duration: Double = 0.0,
    val durationMs: Long = 0L,
    val mime: String = "audio/mpeg",
    val size: Long = 0L,
    val hasCover: Boolean = false,
    val addedAt: Long = 0L,
) {
    val displayTitle: String get() = title.ifBlank { filename.substringBeforeLast('.') }
    val displayArtist: String get() = artist.ifBlank { "Unknown artist" }
}

data class Playlist(
    val id: String,
    val name: String,
    val tracks: List<String>,
    val cover: String = "",
)

data class PlaybackSource(
    val type: String, // all | favorites | recommendations | playlist
    val id: String? = null,
)

data class ServerInfo(
    val name: String = "",
    val version: String = "",
    val paired: Boolean = false,
)

data class PendingResume(val path: String, val time: Double)

data class LastPosition(val path: String, val time: Double)

data class UpdateRelease(
    val version: String,
    val tag: String,
    val notes: String,
    val publishedAt: String,
    val page: String,
    val apkUrl: String,
    val apkName: String,
    val size: Long,
    val source: String,
    val checkedAt: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("version", version)
        .put("tag", tag)
        .put("notes", notes)
        .put("publishedAt", publishedAt)
        .put("page", page)
        .put("apkUrl", apkUrl)
        .put("apkName", apkName)
        .put("size", size)
        .put("source", source)

    companion object {
        fun fromJson(obj: JSONObject?): UpdateRelease? {
            if (obj == null) return null
            val version = obj.optString("version").takeIf { it.isNotBlank() } ?: return null
            return UpdateRelease(
                version = version,
                tag = obj.optString("tag", "v$version"),
                notes = obj.optString("notes"),
                publishedAt = obj.optString("publishedAt"),
                page = obj.optString("page"),
                apkUrl = obj.optString("apkUrl"),
                apkName = obj.optString("apkName"),
                size = obj.optLong("size", 0L),
                source = obj.optString("source", "manifest"),
                checkedAt = obj.optLong("checkedAt", 0L),
            )
        }
    }
}

data class UpdateResult(
    val ok: Boolean,
    val release: UpdateRelease?,
    val available: Boolean,
    val current: String,
    val error: String?,
    val fromCache: Boolean,
)

data class InstallOutcome(
    val started: Boolean,
    val mode: String, // native | permission | blocked | none | error
    val error: String? = null,
)

data class TailscaleStatus(
    val state: String = "Stopped",
    val running: Boolean = false,
    val connected: Boolean = false,
    val signedIn: Boolean = false,
    val authUrl: String = "",
    val error: String = "",
    val relayError: String = "",
    val relayReady: Boolean = false,
    val relayPort: Int = 0,
    val targetHost: String = "",
    val targetPort: Int = 0,
    val ips: List<String> = emptyList(),
)

data class ServerRoute(
    val base: String,
    val relay: Boolean,
    val pending: Boolean,
    val ready: Boolean,
    val reason: String,
    val target: ServerTarget? = null,
    val targetMatches: Boolean = false,
    val nodeConnected: Boolean = false,
    val relayReady: Boolean = false,
)

data class ServerTarget(val host: String, val port: Int, val protocol: String, val origin: String)

class HomeTunesException(
    val code: String,
    message: String,
    val status: Int = 0,
    val retryAfter: Int = 0,
) : Exception(message.ifBlank { "HomeTunes request failed." })

object PlaylistCovers {
    val keys = listOf("aurora", "ember", "tide", "grove", "violet", "sunset", "gold", "mono")
    val labels = listOf("Aurora", "Ember", "Tide", "Grove", "Violet", "Sunset", "Gold", "Mono")

    fun defaultKey(playlist: Playlist): String {
        val seed = "${playlist.id}\u0001${playlist.name}"
        var hash = 0
        for (ch in seed) hash = hash * 31 + ch.code
        return keys[((hash.toLong() and 0xFFFFFFFFL) % keys.size).toInt()]
    }

    fun key(playlist: Playlist): String =
        if (playlist.cover in keys) playlist.cover else defaultKey(playlist)
}

fun JSONArray.toStringList(): List<String> {
    val out = ArrayList<String>(length())
    for (i in 0 until length()) {
        val value = optString(i, "")
        if (value.isNotEmpty()) out.add(value)
    }
    return out
}
