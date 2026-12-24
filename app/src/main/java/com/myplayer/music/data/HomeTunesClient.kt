package com.myplayer.music.data

import com.myplayer.music.TailscaleCoordinator
import com.myplayer.music.core.HomeTunesCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class PairResult(
    val serverUrl: String,
    val key: String,
    val deviceName: String,
    val pairedAt: Long,
    val serverInfo: ServerInfo,
)

class LibraryResult(
    val total: Int,
    val libraryVersion: Int,
    val tracks: List<Track>,
)

/** HomeTunes HTTP client: pairing, verification, library sync, media URLs and covers. */
class HomeTunesClient(
    private val tailscale: TailscaleCoordinator,
) {
    var getConnection: () -> Connection? = { null }
    var onPairingLoginNeeded: (() -> Unit)? = null

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private suspend fun execute(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: JSONObject?,
        timeoutMs: Int,
    ): HttpResponse {
        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    useCaches = false
                    instanceFollowRedirects = true
                    for ((name, value) in headers) setRequestProperty(name, value)
                }
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    val bytes = body.toString().toByteArray(StandardCharsets.UTF_8)
                    connection.setFixedLengthStreamingMode(bytes.size)
                    connection.outputStream.use { it.write(bytes) }
                }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() } ?: ""
                val retryAfter = connection.getHeaderField("Retry-After")
                HttpResponse(status, text, retryAfter)
            } catch (error: SocketTimeoutException) {
                throw HomeTunesException(
                    "timeout",
                    "HomeTunes took too long to answer. Check that the PC is awake and the server is running.",
                    0,
                )
            } catch (error: HomeTunesException) {
                throw error
            } catch (error: IOException) {
                throw HomeTunesException(
                    "network",
                    "Could not reach HomeTunes. Check that the PC is awake and on the same Wi-Fi or Tailscale network.",
                    0,
                )
            } finally {
                connection?.disconnect()
            }
        }
    }

    private data class HttpResponse(val status: Int, val text: String, val retryAfter: String?)

    suspend fun request(
        serverUrl: String? = null,
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        auth: Boolean = true,
        key: String? = null,
        timeoutMs: Int = 12000,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JSONObject? {
        val connection = getConnection()
        val targetUrl = serverUrl ?: connection?.serverUrl
        if (targetUrl.isNullOrBlank()) {
            throw HomeTunesException("no_server", "Connect to HomeTunes first.")
        }
        val effectiveKey = when {
            !auth -> ""
            key != null -> key
            else -> connection?.key ?: ""
        }
        if (auth && effectiveKey.isEmpty()) {
            throw HomeTunesException("unauthorized", "This phone is not paired with HomeTunes.", 401)
        }
        val route = tailscale.prepareRoute(targetUrl)
        val base = route.base
        val headers = LinkedHashMap<String, String>()
        headers["Accept"] = "application/json"
        headers.putAll(extraHeaders)
        if (auth && effectiveKey.isNotEmpty()) headers["Authorization"] = "Bearer $effectiveKey"
        if (body != null) headers["Content-Type"] = "application/json"

        val response = execute("$base/api/v1$path", method, headers, body, timeoutMs)
        if (response.status !in 200..299) {
            throw HomeTunesCore.parseErrorBody(response.status, response.text, response.retryAfter)
        }
        if (response.status == 204 || response.text.isBlank()) return null
        return try {
            JSONObject(response.text)
        } catch (_: Exception) {
            throw HomeTunesException(
                "bad_response",
                "That address answered, but not like HomeTunes.",
                response.status,
            )
        }
    }

    suspend fun fetchStatus(serverUrl: String, timeoutMs: Int = 8000): JSONObject? =
        request(serverUrl, "/status", auth = false, timeoutMs = timeoutMs)

    private fun parseServerInfo(status: JSONObject): ServerInfo = ServerInfo(
        name = status.optString("name", ""),
        version = status.optString("version", ""),
        paired = status.optBoolean("paired", false),
    )

    /**
     * Pairs with HomeTunes. The caller is responsible for saving the returned
     * connection, updating settings UI and emitting connected.
     */
    suspend fun pairAndConnect(serverUrl: String, code: String, deviceName: String): PairResult {
        val normalizedServer = HomeTunesCore.normalizeServerUrl(serverUrl)
        val normalizedCode = HomeTunesCore.normalizePairingCode(code)
        val name = deviceName.trim().take(80).ifEmpty { "MyMusic Mobile" }
        if (!HomeTunesCore.isValidPairingCode(normalizedCode)) {
            throw HomeTunesException(
                "bad_request",
                "Enter the 6-digit pairing code shown in the HomeTunes window.",
            )
        }
        tailscale.prepareTailscaleForPairing(normalizedServer)
        val status = try {
            fetchStatus(normalizedServer, timeoutMs = 8000)
        } catch (error: HomeTunesException) {
            if (error.code == "tailscale_login") {
                onPairingLoginNeeded?.invoke()
                throw HomeTunesException(
                    "tailscale_login",
                    "Sign in to Tailscale in the browser, then tap Pair & connect again.",
                )
            }
            throw error
        }
        if (status == null || !HomeTunesCore.isSupportedServerName(status.optString("name", ""))) {
            throw HomeTunesException(
                "bad_response",
                "That address answered, but it is not HomeTunes or MyMusicServer. Check the address and port on your PC.",
            )
        }
        // `status.paired` only means that at least one phone is paired. The
        // server accepts up to two phones, so always attempt POST /pair and let
        // it answer 409 already_paired after both slots are full.
        val result = request(
            normalizedServer,
            "/pair",
            method = "POST",
            body = JSONObject()
                .put("code", normalizedCode)
                .put("device_name", name),
            auth = false,
            timeoutMs = 10000,
        )
        val key = result?.optString("key", "") ?: ""
        if (key.length < 16) {
            throw HomeTunesException("bad_response", "HomeTunes did not return a pairing key.")
        }
        val previous = getConnection()
        if (previous != null) {
            // Release the previous key: on another PC this stops it staying
            // stuck on "Paired" with this phone, and on the same PC it replaces
            // this phone's old pairing so the phone never takes both slots.
            try {
                request(
                    previous.serverUrl,
                    "/pair",
                    method = "DELETE",
                    auth = true,
                    key = previous.key,
                    timeoutMs = 4000,
                )
            } catch (_: Exception) {
            }
        }
        return PairResult(
            serverUrl = normalizedServer,
            key = key,
            deviceName = name,
            pairedAt = System.currentTimeMillis(),
            serverInfo = parseServerInfo(status).copy(paired = true),
        )
    }

    /** Verifies the saved key against the server; throws a classified exception on failure. */
    suspend fun verifyConnection(connection: Connection): ServerInfo {
        val status = request(connection.serverUrl, "/status", auth = false, timeoutMs = 6500)
        if (status == null || !HomeTunesCore.isSupportedServerName(status.optString("name", ""))) {
            throw HomeTunesException(
                "bad_response",
                "That address answered, but it is not HomeTunes or MyMusicServer. Check that HomeTunes or MyMusicServer is running on your PC.",
                0,
            )
        }
        val info = parseServerInfo(status)
        if (!info.paired) {
            throw HomeTunesException("unpaired", "HomeTunes is waiting for a phone to pair.", 409)
        }
        request(connection.serverUrl, "/songs?offset=0&limit=1", auth = true, timeoutMs = 8000)
        return info
    }

    suspend fun unpairRemote(connection: Connection, timeoutMs: Int = 5000) {
        request(
            connection.serverUrl,
            "/pair",
            method = "DELETE",
            auth = true,
            key = connection.key,
            timeoutMs = timeoutMs,
        )
    }

    suspend fun syncLibrary(connection: Connection): LibraryResult {
        val limit = 1000
        val songs = ArrayList<JSONObject>()
        var total = 0
        var version = 0
        var offset = 0
        while (true) {
            val page = request(connection.serverUrl, "/songs?offset=$offset&limit=$limit")
            val pageSongs = page?.optJSONArray("songs")
                ?: throw HomeTunesException("bad_response", "HomeTunes sent an unexpected library response.")
            total = page?.optInt("total", 0) ?: 0
            val pageVersion = page?.optInt("library_version", 0) ?: 0
            if (pageVersion > 0) version = pageVersion
            for (index in 0 until pageSongs.length()) {
                val song = pageSongs.optJSONObject(index) ?: continue
                if (song.optString("id", "").isBlank()) continue
                songs.add(song)
            }
            offset += pageSongs.length()
            if (pageSongs.length() == 0 || offset >= total) break
            if (offset > 1_000_000) break
        }
        val tracks = songs.mapNotNull { song ->
            val id = song.optString("id", "")
            if (id.isBlank()) null else trackFromSong(id, song)
        }
        return LibraryResult(total = tracks.size, libraryVersion = version, tracks = tracks)
    }

    private fun nullableInt(song: JSONObject, key: String): Int? {
        if (!song.has(key) || song.isNull(key)) return null
        val value = song.optInt(key, Int.MIN_VALUE)
        return if (value == Int.MIN_VALUE) null else value
    }

    private fun trackFromSong(id: String, song: JSONObject): Track {
        val title = song.optString("title", "").ifBlank { "Untitled" }
        val mime = song.optString("mime", "").ifBlank { "audio/mpeg" }
        val extension = if (mime == "audio/mp4") "m4a" else "mp3"
        val durationMs = song.optLong("duration_ms", 0L).coerceAtLeast(0L)
        return Track(
            id = id,
            path = id,
            filename = "$title.$extension",
            title = title,
            artist = song.optString("artist", "").ifBlank { "Unknown artist" },
            album = song.optString("album", ""),
            albumArtist = song.optString("album_artist", ""),
            composer = song.optString("composer", ""),
            trackNumber = nullableInt(song, "track"),
            disc = nullableInt(song, "disc"),
            year = nullableInt(song, "year"),
            genre = song.optString("genre", ""),
            duration = if (durationMs > 0) durationMs / 1000.0 else 0.0,
            durationMs = durationMs,
            mime = mime,
            size = song.optLong("size", 0L).coerceAtLeast(0L),
            hasCover = song.optBoolean("has_cover", false),
            addedAt = 0L,
        )
    }

    suspend fun searchSongs(query: String, offset: Int = 0, limit: Int = 100): JSONObject? {
        val q = encode(query)
        return request(path = "/search?q=$q&offset=$offset&limit=$limit")
    }

    fun mediaUrlForRoute(route: ServerRoute?, path: String): String {
        val connection = getConnection()
        if (connection == null || connection.key.isEmpty()) {
            throw HomeTunesException("unauthorized", "This phone is not paired with HomeTunes.", 401)
        }
        if (route == null || !route.ready || route.base.isEmpty()) {
            throw tailscale.tailscaleRouteError(route ?: ServerRoute("", false, false, false, "bad_server"))
        }
        val separator = if (path.contains('?')) '&' else '?'
        return "${route.base}/api/v1$path${separator}key=${encode(connection.key)}"
    }

    fun mediaUrl(path: String): String {
        val connection = getConnection()
            ?: throw HomeTunesException("unauthorized", "This phone is not paired with HomeTunes.", 401)
        return mediaUrlForRoute(tailscale.route(connection.serverUrl), path)
    }

    fun coverUrlForRoute(route: ServerRoute?, songId: String): String? {
        return try {
            val media = mediaUrlForRoute(route, "/songs/${encode(songId)}/cover")
            val separator = if (media.contains('?')) '&' else '?'
            "$media${separator}size=512"
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getStreamUrl(songId: String): String {
        val connection = getConnection()
            ?: throw HomeTunesException("unauthorized", "This phone is not paired with HomeTunes.", 401)
        val route = tailscale.prepareRoute(connection.serverUrl)
        return mediaUrlForRoute(route, "/songs/${encode(songId)}/stream")
    }

    /** Finds out why the player could not load a stream by asking for the first bytes. */
    suspend fun explainStreamError(songId: String): String {
        return try {
            val url = getStreamUrl(songId)
            val status = withContext(Dispatchers.IO) {
                var connection: HttpURLConnection? = null
                try {
                    connection = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 15000
                        setRequestProperty("Range", "bytes=0-1")
                        useCaches = false
                    }
                    connection.responseCode
                } catch (error: Exception) {
                    throw error
                } finally {
                    connection?.disconnect()
                }
            }
            when (status) {
                200, 206 -> "The server sent this song, but the phone player could not play it"
                401 -> "HomeTunes refused the song key. Rebuild and restart HomeTunes.exe, or pair again"
                404 -> "HomeTunes cannot find this song. Press Rescan on the PC"
                else -> "HomeTunes could not send this song (error $status)"
            }
        } catch (error: Exception) {
            error.message ?: "Could not reach HomeTunes to play this song"
        }
    }

    /** Fetches cover bytes. Returns null on any error or non-2xx response. */
    suspend fun fetchCover(url: String): ByteArray? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 15000
                useCaches = true
            }
            if (connection.responseCode !in 200..299) return@withContext null
            val bytes = connection.inputStream.use { it.readBytes() }
            if (bytes.isEmpty()) null else bytes
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
