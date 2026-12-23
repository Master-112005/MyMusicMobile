package com.myplayer.music.core

import com.myplayer.music.data.HomeTunesException
import com.myplayer.music.data.ServerRoute
import com.myplayer.music.data.ServerTarget
import com.myplayer.music.data.TailscaleStatus
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/** Pure helpers shared by the client and the JVM unit tests. */
object HomeTunesCore {
    const val DEFAULT_PORT = 8080

    private data class ParsedUrl(val scheme: String, val host: String, val port: Int)

    private fun parseUrl(value: String): ParsedUrl? {
        return try {
            val uri = URI(value)
            val scheme = uri.scheme?.lowercase() ?: return null
            val rawHost = uri.host ?: return null
            val host = rawHost.removePrefix("[").removeSuffix("]")
            if (host.isBlank()) return null
            val port = if (uri.port > 0) uri.port else defaultPort(scheme)
            if (port < 1 || port > 65535) return null
            ParsedUrl(scheme, host, port)
        } catch (_: Exception) {
            null
        }
    }

    private fun defaultPort(scheme: String): Int = when (scheme) {
        "http" -> 80
        "https" -> 443
        else -> -1
    }

    fun bracketHost(host: String): String {
        val value = host.trim()
        return if (value.contains(':') && !value.startsWith("[")) "[$value]" else value
    }

    fun normalizeServerUrl(input: String): String {
        var value = input.trim()
        if (value.isEmpty()) {
            throw HomeTunesException("bad_request", "Enter the HomeTunes address shown on your PC.")
        }
        if (value.startsWith("hometunes://", ignoreCase = true)) {
            value = parsePairingUri(value).serverUrl
        }
        if (!Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE).containsMatchIn(value)) {
            value = "http://$value"
        }
        val parsed = try {
            URI(value)
        } catch (_: Exception) {
            throw HomeTunesException("bad_request", "That does not look like a valid server address.")
        }
        val scheme = parsed.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            throw HomeTunesException("bad_request", "HomeTunes addresses start with http:// or https://.")
        }
        val rawHost = parsed.host
        if (rawHost.isNullOrBlank()) {
            throw HomeTunesException("bad_request", "Enter the server address shown on your PC.")
        }
        val host = rawHost.removePrefix("[").removeSuffix("]")
        val port = when {
            parsed.port > 0 -> parsed.port
            scheme == "http" -> DEFAULT_PORT
            else -> 443
        }
        if (port < 1 || port > 65535) {
            throw HomeTunesException("bad_request", "That does not look like a valid server address.")
        }
        return "$scheme://${bracketHost(host)}:$port"
    }

    fun normalizePairingCode(input: String): String = input.replace(Regex("[\\s-]+"), "")

    fun isValidPairingCode(code: String): Boolean = Regex("^\\d{6}$").matches(normalizePairingCode(code))

    /**
     * Server names reported by `GET /api/v1/status` that this app can pair with.
     * Older servers report "HomeTunes"; MyMusicServer 0.2.0 and later report
     * "MyMusicServer". Both expose the same `/api/v1` contract.
     */
    fun isSupportedServerName(name: String?): Boolean =
        name == "HomeTunes" || name == "MyMusicServer"

    data class PairingLink(val serverUrl: String, val host: String, val port: String, val code: String)

    fun parsePairingUri(input: String): PairingLink {
        val value = input.trim()
        if (value.isEmpty()) {
            throw HomeTunesException("bad_request", "Paste the pairing link shown under the QR code.")
        }
        val uri = try {
            URI(value)
        } catch (_: Exception) {
            throw HomeTunesException("bad_request", "That pairing link is not valid.")
        }
        if (!uri.scheme.equals("hometunes", ignoreCase = true)) {
            throw HomeTunesException("bad_request", "Pairing links start with hometunes://.")
        }
        val params = parseQuery(uri.rawQuery)
        val host = (params["host"] ?: "").trim()
        val portText = (params["port"] ?: DEFAULT_PORT.toString()).trim()
        val code = normalizePairingCode(params["code"] ?: "")
        if (host.isEmpty()) {
            throw HomeTunesException("bad_request", "The pairing link is missing the server address.")
        }
        val port = portText.toIntOrNull()
        if (port == null || port < 1 || port > 65535) {
            throw HomeTunesException("bad_request", "The pairing link has an invalid port.")
        }
        val serverUrl = normalizeServerUrl("http://${bracketHost(host)}:$port")
        return PairingLink(serverUrl, host, port.toString(), code)
    }

    private fun parseQuery(query: String?): Map<String, String> {
        if (query.isNullOrEmpty()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val index = pair.indexOf('=')
            val rawKey = if (index >= 0) pair.substring(0, index) else pair
            val rawValue = if (index >= 0) pair.substring(index + 1) else ""
            val key = decode(rawKey)
            if (!result.containsKey(key)) result[key] = decode(rawValue)
        }
        return result
    }

    private fun decode(value: String): String = try {
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
    } catch (_: Exception) {
        value
    }

    fun hostPort(serverUrl: String): String {
        return try {
            val uri = URI(serverUrl.trim())
            val scheme = uri.scheme?.lowercase()
            if ((scheme != "http" && scheme != "https") || uri.host.isNullOrBlank()) return serverUrl
            val host = uri.host.removePrefix("[").removeSuffix("]")
            val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
            "${bracketHost(host)}:$port"
        } catch (_: Exception) {
            serverUrl
        }
    }

    fun parseServerTarget(serverUrl: String): ServerTarget? {
        val trimmed = serverUrl.trim()
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return null
        }
        val protocol = uri.scheme?.lowercase() ?: return null
        if (protocol != "http" && protocol != "https") return null
        val rawHost = uri.host ?: return null
        val host = rawHost.removePrefix("[").removeSuffix("]")
        if (host.isBlank()) return null
        val port = if (uri.port > 0) uri.port else if (protocol == "https") 443 else 80
        if (port < 1 || port > 65535) return null
        return ServerTarget(
            host = host,
            port = port,
            protocol = protocol,
            origin = "$protocol://${bracketHost(host)}:$port",
        )
    }

    /** Tailscale's CGNAT range, 100.64.0.0/10 (100.64.0.0-100.127.255.255). */
    fun isTailscaleIpv4(host: String): Boolean {
        val value = host.trim()
        val parts = value.split('.')
        if (parts.size != 4) return false
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val part = parts[i]
            if (!Regex("^\\d{1,3}$").matches(part)) return false
            if (part.length > 1 && part.startsWith("0")) return false
            val number = part.toIntOrNull() ?: return false
            if (number > 255) return false
            octets[i] = number
        }
        return octets[0] == 100 && octets[1] in 64..127
    }

    fun relayBaseUrl(port: Int): String = if (port in 1..65535) "http://127.0.0.1:$port" else ""

    fun resolveServerBase(
        serverUrl: String,
        native: Boolean,
        enabled: Boolean,
        status: TailscaleStatus,
    ): ServerRoute {
        val normalized: String
        val target: ServerTarget
        try {
            normalized = normalizeServerUrl(serverUrl)
            target = parseServerTarget(normalized)
                ?: return ServerRoute("", false, false, false, "bad_server")
        } catch (_: Exception) {
            return ServerRoute("", false, false, false, "bad_server")
        }

        if (!native || !enabled || !isTailscaleIpv4(target.host)) {
            return ServerRoute(
                base = normalized,
                relay = false,
                pending = false,
                ready = true,
                reason = if (native && enabled) "lan" else "direct",
                target = target,
            )
        }

        val relayBase = relayBaseUrl(status.relayPort)
        val nodeConnected = status.connected || status.state == "Running"
        val targetMatches = status.targetHost == target.host && status.targetPort == target.port
        val relayReady = status.relayReady && relayBase.isNotEmpty()
        if (nodeConnected && relayReady && targetMatches) {
            return ServerRoute(
                base = relayBase,
                relay = true,
                pending = false,
                ready = true,
                reason = "relay",
                target = target,
                targetMatches = true,
            )
        }

        val reason = when {
            status.state == "NeedsLogin" -> "needs_login"
            status.state == "NeedsMachineAuth" -> "needs_machine_auth"
            nodeConnected && !relayReady -> "relay_unavailable"
            nodeConnected && !targetMatches -> "target_mismatch"
            status.state == "Stopped" && status.error.isNotEmpty() -> "error"
            else -> "starting"
        }
        return ServerRoute(
            base = "",
            relay = true,
            pending = true,
            ready = false,
            reason = reason,
            target = target,
            targetMatches = targetMatches,
            nodeConnected = nodeConnected,
            relayReady = relayReady,
        )
    }

    fun parseErrorBody(status: Int, text: String, retryAfterHeader: String?): HomeTunesException {
        var code = ""
        var message = ""
        try {
            val body = JSONObject(text)
            code = body.optString("error", "")
            message = body.optString("message", "")
        } catch (_: Exception) {
        }
        val retryAfter = retryAfterHeader?.trim()?.toIntOrNull() ?: 0
        if (code.isEmpty()) {
            code = when (status) {
                401 -> "unauthorized"
                403 -> "forbidden"
                404 -> "not_found"
                else -> "http_error"
            }
        }
        if (message.isEmpty()) {
            message = when {
                code == "forbidden" -> "HomeTunes only accepts phones on the same Wi-Fi or Tailscale network."
                code == "network" -> "Could not reach HomeTunes. Check that the PC is awake and on the same Wi-Fi or Tailscale network."
                status >= 500 -> "HomeTunes ran into a problem. Check the HomeTunes window on your PC."
                else -> "HomeTunes returned an error ($status)."
            }
        }
        return HomeTunesException(code, message, status, retryAfter.coerceAtLeast(0))
    }

    fun friendlyPairingError(error: Throwable): String {
        val code = (error as? HomeTunesException)?.code
        return when (code) {
            "network", "timeout" -> "Could not reach HomeTunes. Make sure the server is started, the address is right, and this phone is on the same Wi-Fi or Tailscale network."
            "forbidden" -> "This phone is not on the home Wi-Fi or Tailscale network that HomeTunes accepts."
            "already_paired" -> "HomeTunes is already paired with another phone. Press Remove Phone in the HomeTunes window, then try again with the new code."
            "invalid_code" -> "That pairing code is incorrect. Check the 6-digit code shown in the HomeTunes window."
            "too_many_attempts" -> {
                val retryAfter = (error as HomeTunesException).retryAfter
                val wait = if (retryAfter > 0) " Try again in $retryAfter seconds with the new code shown in HomeTunes." else " Wait for the new code shown in HomeTunes and try again."
                "Too many wrong codes.$wait"
            }
            "bad_request" -> error.message ?: "Check the server address, code, and phone name."
            "unauthorized" -> "HomeTunes does not recognize this phone anymore. Press Remove Phone on the PC, then pair again with the new code."
            else -> error.message ?: "Could not pair with HomeTunes."
        }
    }

    private fun segments(version: String): List<Long> =
        version.trim().replace(Regex("^v", RegexOption.IGNORE_CASE), "")
            .split(Regex("[^0-9]+"))
            .filter { it.isNotEmpty() }
            .map { it.toLongOrNull() ?: 0L }

    fun compareVersions(a: String, b: String): Int {
        val left = segments(a)
        val right = segments(b)
        val length = maxOf(left.size, right.size)
        for (index in 0 until length) {
            val x = left.getOrElse(index) { 0L }
            val y = right.getOrElse(index) { 0L }
            if (x != y) return if (x > y) 1 else -1
        }
        return 0
    }

    fun cleanVersion(value: String?): String =
        (value ?: "").trim().replace(Regex("^v", RegexOption.IGNORE_CASE), "").trim()

    fun isNewer(version: String?, than: String): Boolean =
        !version.isNullOrBlank() && compareVersions(version, than) > 0

    fun defaultDeviceName(model: String?): String {
        val name = model?.trim().orEmpty()
        return if (name.isNotEmpty() && !name.equals("wv", ignoreCase = true) && name.length <= 40) name else "Android phone"
    }
}
