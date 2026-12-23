package com.myplayer.music

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.myplayer.music.core.HomeTunesCore
import com.myplayer.music.data.HomeTunesException
import com.myplayer.music.data.ServerRoute
import com.myplayer.music.data.ServerTarget
import com.myplayer.music.data.Store
import com.myplayer.music.data.TailscaleStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Coordinates the built-in Tailscale node, the loopback relay and the single
 * address-switching decision used by every API request, cover and audio URL.
 * The native node itself lives in [BuiltInTailscaleManager].
 */
class TailscaleCoordinator(
    context: Context,
    private val store: Store,
    private val scope: CoroutineScope,
) {
    private val manager = BuiltInTailscaleManager.get(context.applicationContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val syncMutex = Mutex()
    private val waiters = ArrayList<Waiter>()

    @Volatile var enabled: Boolean = store.isTailscaleEnabled()
        private set
    @Volatile var status: TailscaleStatus = TailscaleStatus()
        private set
    @Volatile var busy: Boolean = false
        private set

    val supported: Boolean = true

    var getServerUrl: () -> String? = { null }
    var onStatusApplied: (() -> Unit)? = null
    var onEffectiveRouteChanged: ((previousBase: String, base: String, relay: Boolean) -> Unit)? = null
    var onTailscaleChanged: (() -> Unit)? = null

    private var lastEffectiveBase = ""
    private var listenerRegistered = false
    private var initialised = false

    private class Waiter(val serverUrl: String) {
        val result = CompletableDeferred<ServerRoute>()
        var timer: Job? = null
    }

    private fun postMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    private fun convert(raw: BuiltInTailscaleManager.Status): TailscaleStatus {
        val state = raw.state.ifBlank { "Stopped" }
        return TailscaleStatus(
            state = state,
            running = raw.running,
            connected = raw.connected || state == "Running",
            signedIn = raw.signedIn,
            authUrl = raw.authUrl ?: "",
            error = raw.error ?: "",
            relayError = raw.relayError ?: "",
            relayReady = raw.relayReady,
            relayPort = if (raw.relayPort in 1..65535) raw.relayPort else 0,
            targetHost = raw.targetHost ?: "",
            targetPort = if (raw.targetPort in 1..65535) raw.targetPort else 0,
            ips = raw.ips?.filter { it.isNotEmpty() } ?: emptyList(),
        )
    }

    fun init() {
        if (initialised) return
        initialised = true
        if (!listenerRegistered) {
            listenerRegistered = true
            manager.addListener { raw -> postMain { applyStatus(convert(raw)) } }
        }
        scope.launch(Dispatchers.Main.immediate) {
            try {
                val raw = call { handler -> manager.status(handler) }
                applyStatus(raw)
            } catch (error: Throwable) {
                applyStatus(status.copy(error = error.message ?: "Tailscale status failed"))
            }
            if (enabled) {
                try {
                    syncTailscaleForServer(getServerUrl() ?: "")
                } catch (_: Throwable) {
                }
            }
        }
    }

    private suspend fun call(block: (BuiltInTailscaleManager.StatusHandler) -> Unit): TailscaleStatus {
        return suspendCancellableCoroutine { cont ->
            block { raw ->
                postMain {
                    val converted = convert(raw)
                    applyStatus(converted)
                    if (cont.isActive) cont.resume(converted)
                }
            }
        }
    }

    private fun applyStatus(next: TailscaleStatus) {
        status = next
        resolveTailscaleWaiters()
        refreshEffectiveRoute()
        onStatusApplied?.invoke()
    }

    private suspend fun invoke(block: (BuiltInTailscaleManager.StatusHandler) -> Unit): TailscaleStatus {
        return try {
            call(block)
        } catch (error: Throwable) {
            val message = error.message ?: "Tailscale request failed"
            applyStatus(status.copy(error = message))
            throw HomeTunesException("tailscale_unavailable", message, 0)
        }
    }

    fun route(serverUrl: String? = null): ServerRoute {
        val target = serverUrl ?: getServerUrl()
        return HomeTunesCore.resolveServerBase(
            serverUrl = target ?: "",
            native = true,
            enabled = enabled,
            status = status,
        )
    }

    fun tailscaleRouteError(route: ServerRoute): HomeTunesException {
        val reason = route.reason
        return when {
            reason == "needs_login" -> HomeTunesException(
                "tailscale_login",
                "Sign in to Tailscale to reach HomeTunes through the built-in Tailscale connection.",
                0,
            )
            reason == "needs_machine_auth" -> HomeTunesException(
                "tailscale_login",
                "Approve this phone in Tailscale, then try again.",
                0,
            )
            reason == "error" && status.error.isNotEmpty() -> HomeTunesException(
                "tailscale_unavailable",
                "Built-in Tailscale could not connect: ${status.error}",
                0,
            )
            reason == "relay_unavailable" && status.relayError.isNotEmpty() -> HomeTunesException(
                "tailscale_unavailable",
                "Built-in Tailscale is connected, but the local relay is unavailable: ${status.relayError}",
                0,
            )
            reason == "bad_server" -> HomeTunesException(
                "bad_request",
                "Enter the HomeTunes address shown on your PC.",
            )
            else -> HomeTunesException(
                "tailscale_unavailable",
                "Built-in Tailscale is still connecting. Wait a moment and try again.",
                0,
            )
        }
    }

    fun targetForServer(serverUrl: String?): ServerTarget? {
        if (serverUrl.isNullOrBlank()) return null
        return try {
            val normalized = HomeTunesCore.normalizeServerUrl(serverUrl)
            val target = HomeTunesCore.parseServerTarget(normalized)
            if (target != null && HomeTunesCore.isTailscaleIpv4(target.host)) target else null
        } catch (_: Exception) {
            null
        }
    }

    fun isTailscaleServer(serverUrl: String?): Boolean = targetForServer(serverUrl) != null

    private fun isTerminalRoute(route: ServerRoute): Boolean {
        if (route.ready) return false
        if (!route.relay) return true
        if (route.reason == "needs_login" || route.reason == "needs_machine_auth" || route.reason == "error") return true
        if (route.reason == "relay_unavailable" && status.relayError.isNotEmpty()) return true
        if (status.state == "Stopped" && !status.running && status.error.isEmpty()) return true
        return false
    }

    private fun resolveTailscaleWaiters() {
        if (waiters.isEmpty()) return
        for (waiter in waiters.toList()) {
            val route = route(waiter.serverUrl)
            if (route.ready) {
                waiter.timer?.cancel()
                waiters.remove(waiter)
                waiter.result.complete(route)
            } else if (isTerminalRoute(route)) {
                waiter.timer?.cancel()
                waiters.remove(waiter)
                waiter.result.completeExceptionally(tailscaleRouteError(route))
            }
        }
    }

    private suspend fun waitForTailscaleRoute(serverUrl: String, timeoutMs: Long): ServerRoute {
        val route = route(serverUrl)
        if (route.ready) return route
        if (isTerminalRoute(route)) throw tailscaleRouteError(route)
        val waiter = withContext(Dispatchers.Main.immediate) {
            val next = Waiter(serverUrl)
            next.timer = scope.launch(Dispatchers.Main.immediate) {
                delay(timeoutMs.coerceAtLeast(1000L))
                if (waiters.remove(next)) {
                    next.result.completeExceptionally(
                        HomeTunesException(
                            "tailscale_unavailable",
                            "Built-in Tailscale did not connect in time. Open Settings to check its status.",
                            0,
                        ),
                    )
                }
            }
            waiters.add(next)
            next
        }
        return waiter.result.await()
    }

    /** Serialises start/setTarget calls; always starts the node before setting a target. */
    private suspend fun syncTailscaleForServer(serverUrl: String?) {
        syncMutex.withLock {
            if (!enabled) return
            val current = status
            if (!current.running || current.state == "Stopped") {
                invoke { handler -> manager.start(false, handler) }
            }
            val target = targetForServer(serverUrl)
            if (target != null) {
                val latest = status
                val matches = latest.targetHost == target.host &&
                    latest.targetPort == target.port &&
                    latest.relayReady &&
                    latest.relayError.isEmpty()
                if (!matches) {
                    invoke { handler -> manager.setTarget(target.host, target.port, handler) }
                }
            }
        }
    }

    suspend fun prepareRoute(serverUrl: String?): ServerRoute {
        val targetUrl = serverUrl ?: getServerUrl()
        if (targetUrl.isNullOrBlank()) {
            throw HomeTunesException("no_server", "Connect to HomeTunes first.")
        }
        var current = route(targetUrl)
        if (current.ready) return current
        if (current.reason == "bad_server") throw tailscaleRouteError(current)
        if (!current.relay) {
            throw HomeTunesException(
                "network",
                "Could not reach HomeTunes. Check that the PC is awake and connected.",
                0,
            )
        }
        try {
            withContext(Dispatchers.Main.immediate) { syncTailscaleForServer(targetUrl) }
        } catch (error: HomeTunesException) {
            // Surface the readable Tailscale failure if the route is terminal;
            // otherwise fall through and wait for the relay briefly.
            if (isTerminalRoute(route(targetUrl))) throw error
        }
        current = route(targetUrl)
        if (current.ready) return current
        return waitForTailscaleRoute(targetUrl, 30_000L)
    }

    fun refreshEffectiveRoute() {
        val serverUrl = getServerUrl()
        if (serverUrl.isNullOrBlank()) {
            if (lastEffectiveBase.isNotEmpty()) {
                lastEffectiveBase = ""
            }
            return
        }
        val current = route(serverUrl)
        if (!current.ready) {
            if (lastEffectiveBase.isNotEmpty()) lastEffectiveBase = ""
            return
        }
        if (current.base == lastEffectiveBase) return
        val previous = lastEffectiveBase
        lastEffectiveBase = current.base
        onEffectiveRouteChanged?.invoke(previous, current.base, current.relay)
    }

    fun setEnabled(next: Boolean, openLogin: Boolean = false) {
        if (busy) return
        busy = true
        enabled = next
        store.saveTailscaleEnabled(next)
        onTailscaleChanged?.invoke()
        onStatusApplied?.invoke()
        runGuarded {
            try {
                if (!next) {
                    resolveTailscaleWaiters()
                    refreshEffectiveRoute()
                    try {
                        invoke { handler -> manager.stop(handler) }
                    } catch (_: Throwable) {
                    }
                    refreshEffectiveRoute()
                    // Requests waiting on the relay can now use the saved address directly.
                    resolveTailscaleWaiters()
                    return@runGuarded
                }
                try {
                    invoke { handler -> manager.start(openLogin, handler) }
                    withContext(Dispatchers.Main.immediate) {
                        syncTailscaleForServer(getServerUrl() ?: "")
                    }
                } catch (_: Throwable) {
                }
                resolveTailscaleWaiters()
                refreshEffectiveRoute()
                onStatusApplied?.invoke()
            } finally {
                busy = false
                onStatusApplied?.invoke()
            }
        }
    }

    fun signIn() {
        if (busy) return
        if (!enabled) {
            setEnabled(true, openLogin = true)
            return
        }
        busy = true
        onStatusApplied?.invoke()
        runGuarded {
            try {
                invoke { handler -> manager.start(true, handler) }
                withContext(Dispatchers.Main.immediate) {
                    syncTailscaleForServer(getServerUrl() ?: "")
                }
            } catch (_: Throwable) {
            } finally {
                busy = false
                resolveTailscaleWaiters()
                refreshEffectiveRoute()
                onStatusApplied?.invoke()
            }
        }
    }

    fun signOut() {
        if (busy) return
        busy = true
        enabled = false
        store.saveTailscaleEnabled(false)
        onTailscaleChanged?.invoke()
        resolveTailscaleWaiters()
        onStatusApplied?.invoke()
        runGuarded {
            try {
                try {
                    invoke { handler -> manager.signOut(handler) }
                } catch (_: Throwable) {
                }
                refreshEffectiveRoute()
            } finally {
                busy = false
                onStatusApplied?.invoke()
            }
        }
    }

    private fun runGuarded(block: suspend () -> Unit) {
        scope.launch(Dispatchers.Main.immediate) { block() }
    }

    fun clearTailscaleTarget() {
        scope.launch(Dispatchers.Main.immediate) {
            try {
                invoke { handler -> manager.setTarget("", 0, handler) }
            } catch (_: Throwable) {
            }
        }
    }

    fun refreshStatus() {
        scope.launch(Dispatchers.Main.immediate) {
            try {
                invoke { handler -> manager.status(handler) }
            } catch (_: Throwable) {
            }
            if (enabled) {
                try {
                    syncTailscaleForServer(getServerUrl() ?: "")
                } catch (_: Throwable) {
                }
            }
        }
    }

    suspend fun prepareTailscaleForPairing(serverUrl: String) {
        withContext(Dispatchers.Main.immediate) {
            if (!isTailscaleServer(serverUrl)) return@withContext
            var loginRequested = false
            if (!enabled) {
                loginRequested = true
                setEnabledForPairing(true)
            }
            val current = status
            if (current.error.isNotEmpty()) {
                throw HomeTunesException("tailscale_unavailable", current.error)
            }
            val signedIn = current.connected || current.state == "Running" || current.signedIn
            if (signedIn) return@withContext
            if (!loginRequested) signIn()
            throw HomeTunesException(
                "tailscale_login",
                "Sign in to Tailscale in the browser, then tap Pair & connect again.",
            )
        }
    }

    private suspend fun setEnabledForPairing(next: Boolean) {
        if (busy) return
        busy = true
        enabled = next
        store.saveTailscaleEnabled(next)
        onTailscaleChanged?.invoke()
        onStatusApplied?.invoke()
        try {
            try {
                invoke { handler -> manager.start(true, handler) }
                withContext(Dispatchers.Main.immediate) {
                    syncTailscaleForServer(getServerUrl() ?: "")
                }
            } catch (_: Throwable) {
            }
            resolveTailscaleWaiters()
            refreshEffectiveRoute()
        } finally {
            busy = false
            onStatusApplied?.invoke()
        }
    }

    // ------------------------------------------------------------ UI strings

    fun statusText(connection: com.myplayer.music.data.Connection?): String {
        if (!enabled) return "Off"
        val current = status
        if (current.state == "NeedsLogin") return "Sign in required"
        if (current.state == "NeedsMachineAuth") return "Waiting for approval in Tailscale"
        if (current.error.isNotEmpty()) return current.error
        if (current.relayError.isNotEmpty()) return current.relayError
        if (current.connected || current.state == "Running") {
            val target = connection?.let { targetForServer(it.serverUrl) }
            if (target != null) {
                val matches = current.relayReady &&
                    current.targetHost == target.host &&
                    current.targetPort == target.port
                if (!matches) return "Connected \u00b7 relay starting"
            }
            return if (current.ips.isNotEmpty()) "Connected \u00b7 ${current.ips[0]}" else "Connected"
        }
        if (current.state == "Stopped" && !current.running && !current.signedIn) return "Not signed in"
        return "Connecting\u2026"
    }

    fun authText(): String {
        val current = status
        if (current.state == "NeedsLogin") return "Sign in required"
        if (current.state == "NeedsMachineAuth") return "Waiting for Tailscale approval"
        if (current.connected && current.signedIn) {
            return if (current.ips.isNotEmpty()) "Signed in \u00b7 ${current.ips[0]}" else "Signed in"
        }
        if (current.signedIn) return "Signed in"
        if (enabled && (current.state == "Starting" || current.state == "NoState")) return "Checking\u2026"
        return "Not signed in"
    }

    data class PairingTailscaleUi(val text: String, val action: String, val disabled: Boolean)

    fun pairingUi(pairingBusy: Boolean): PairingTailscaleUi {
        val current = status
        val isBusy = busy || pairingBusy
        val connected = enabled && (current.connected || current.state == "Running") && current.signedIn
        var text = "Sign in to reach HomeTunes away from home"
        var action = "Sign in"
        var disabled = false
        if (connected) {
            text = if (current.ips.isNotEmpty()) "Signed in \u00b7 ${current.ips[0]}" else "Signed in"
            action = "Connected"
            disabled = true
        } else if (current.state == "NeedsMachineAuth") {
            text = "Waiting for approval in Tailscale"
            action = "Waiting\u2026"
            disabled = true
        } else if (isBusy) {
            text = "Opening Tailscale\u2026"
            action = "Connecting\u2026"
            disabled = true
        } else if (current.state == "NeedsLogin") {
            text = "Sign in required"
            action = "Sign in"
        } else if (current.error.isNotEmpty()) {
            text = current.error
            action = "Try again"
        } else if (enabled && (current.state == "Starting" || current.state == "NoState")) {
            text = if (current.signedIn) "Connecting\u2026" else "Sign in required"
            action = if (current.signedIn) "Connect" else "Sign in"
        } else if (current.signedIn) {
            text = "Signed in \u00b7 tap to connect"
            action = "Connect"
        }
        return PairingTailscaleUi(text, action, disabled)
    }
}
