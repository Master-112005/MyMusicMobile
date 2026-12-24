package com.myplayer.music

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myplayer.music.core.HomeTunesCore
import com.myplayer.music.core.Search
import com.myplayer.music.data.Connection
import com.myplayer.music.data.HomeTunesException
import com.myplayer.music.data.InstallOutcome
import com.myplayer.music.data.LastPosition
import com.myplayer.music.data.PendingResume
import com.myplayer.music.data.PlaybackSource
import com.myplayer.music.data.Playlist
import com.myplayer.music.data.PlaylistCovers
import com.myplayer.music.data.ServerInfo
import com.myplayer.music.data.Track
import com.myplayer.music.data.UpdateRelease
import com.myplayer.music.data.UpdateInstaller
import com.myplayer.music.data.UpdateRepository
import com.myplayer.music.playback.PlaybackCommandRouter
import com.myplayer.music.playback.PlaybackService
import com.myplayer.music.util.VolumeScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

data class PairingState(
    val visible: Boolean = false,
    val offline: Boolean = false,
    val allowBack: Boolean = false,
    val kicker: String = "HOMETUNES",
    val title: String = "Connect to your music",
    val message: String = "Start HomeTunes on your PC, then scan the QR code in its window \u2014 or enter the address and 6-digit pairing code.",
    val serverUrl: String = "",
    val code: String = "",
    val uri: String = "",
    val deviceName: String = "",
    val error: String = "",
    val busy: Boolean = false,
    val retryBusy: Boolean = false,
    val cooldownLeft: Int = 0,
) {
    val errorText: String
        get() = if (cooldownLeft > 0) {
            "Too many wrong codes. A new code was generated. Wait ${cooldownLeft}s, then enter the new code shown in HomeTunes."
        } else error

    val submitLabel: String
        get() = when {
            cooldownLeft > 0 -> "Try again in ${cooldownLeft}s"
            busy -> "Pairing\u2026"
            else -> "Pair & connect"
        }

    val submitEnabled: Boolean get() = !busy && cooldownLeft <= 0
    val retryLabel: String get() = if (retryBusy) "Checking\u2026" else "Try again"
}

data class AddPlaylistDialogState(
    val visible: Boolean = false,
    val trackPath: String = "",
    val promote: Boolean = false,
    val selected: Set<String> = emptySet(),
    val initialMembership: Set<String> = emptySet(),
)

enum class ConfirmAction { NONE, DELETE_PLAYLIST, UNPAIR, SIGN_OUT_TAILSCALE }

data class ConfirmDialogState(
    val visible: Boolean = false,
    val title: String = "Remove playlist?",
    val message: String = "",
    val confirmLabel: String = "Remove",
    val action: ConfirmAction = ConfirmAction.NONE,
    val playlistId: String? = null,
)

data class PlaylistMenuState(
    val visible: Boolean = false,
    val playlistId: String? = null,
    val name: String = "",
    val cover: String = "",
)

class MusicViewModel(application: Application) : AndroidViewModel(application) {
    private val app: MusicApplication get() = getApplication()
    private val store get() = app.store
    private val client get() = app.client
    private val tailscale get() = app.tailscale
    private val engine get() = app.engine
    private val updates: UpdateRepository get() = app.updates
    private val recommender get() = app.recommender
    private val scope get() = viewModelScope

    private val collator: Collator = Collator.getInstance().apply { strength = Collator.SECONDARY }

    // ------------------------------------------------------------ connection
    var connection by mutableStateOf<Connection?>(app.connection())
        private set
    var connected by mutableStateOf(false)
        private set
    var connecting by mutableStateOf(false)
        private set
    var serverInfo by mutableStateOf<ServerInfo?>(null)
        private set
    var libraryVersion by mutableStateOf(0)
        private set
    var libraryTotal by mutableStateOf(0)
        private set
    private var libraryLoadedMarker = ""
    private var libraryLoading = false
    private var rescanning = false
    private var autoReconnectScheduled = false

    var pairing by mutableStateOf(
        PairingState(deviceName = store.readDeviceName(HomeTunesCore.defaultDeviceName(Build.MODEL))),
    )
        private set
    private var cooldownJob: Job? = null
    var pairingTailscaleBusy by mutableStateOf(false)
        private set
    var tailscaleRevision by mutableStateOf(0)
        private set
    var tailscaleToggleBusy by mutableStateOf(false)
        private set

    // ------------------------------------------------------------ library / collections
    var tracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var favorites by mutableStateOf(store.readFavorites())
        private set
    var playlists by mutableStateOf(store.readPlaylists())
        private set
    @set:JvmName("assignSortMode")
    var sortMode by mutableStateOf(store.readSortMode())
        private set
    var shuffle by mutableStateOf(store.readShuffle())
        private set
    var repeatMode by mutableStateOf(store.readRepeatMode())
        private set
    private val audioManager: AudioManager = app.getSystemService(AudioManager::class.java)
    private val streamMin = audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
    private val streamMax = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    private var lastAudibleVolume = 50

    // These mirror the phone's real media volume, so the player bar stays in
    // sync with the hardware volume buttons and other apps.
    var muted by mutableStateOf(false)
        private set
    @set:JvmName("assignVolume")
    var volume by mutableStateOf(75)
        private set
    var dataRevision by mutableStateOf(0)
        private set

    // ------------------------------------------------------------ navigation
    var playerOpen by mutableStateOf(false)
        private set
    var homeView by mutableStateOf("home")
        private set
    var selectedPlaylistId by mutableStateOf<String?>(null)
        private set
    var queueReturnToPlayer by mutableStateOf(false)
        private set
    private var playerReturnView = "home"
    private var playerReturnPlaylistId: String? = null
    private var playerReturnToPlayer = false
    private var playerReturnSearch = ""
    private var searchReturnView = "home"
    private var searchReturnPlaylistId: String? = null

    @set:JvmName("assignSearchQuery")
    var searchQuery by mutableStateOf("")
        private set
    var searchResults by mutableStateOf<List<Track>>(emptyList())
        private set
    var searchIndexing by mutableStateOf(false)
        private set
    private var searchJob: Job? = null

    // ------------------------------------------------------------ dialogs
    var createPlaylistOpen by mutableStateOf(false)
        private set
    @set:JvmName("assignCreatePlaylistName")
    var createPlaylistName by mutableStateOf("")
        private set
    var addPlaylistDialog by mutableStateOf(AddPlaylistDialogState())
        private set
    var confirmDialog by mutableStateOf(ConfirmDialogState())
        private set
    var playlistMenu by mutableStateOf(PlaylistMenuState())
        private set

    // ------------------------------------------------------------ playback
    var currentIndex by mutableStateOf(-1)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var trackLoading by mutableStateOf(false)
        private set
    var playbackPositionMs by mutableStateOf(0L)
        private set
    var playbackDurationMs by mutableStateOf(0L)
        private set
    var playbackEnded by mutableStateOf(false)
        private set
    var playerNoticeTitle by mutableStateOf("Not Playing")
        private set
    var playerNoticeArtist by mutableStateOf("Connect HomeTunes to get started")
        private set

    var playbackSource by mutableStateOf<PlaybackSource?>(null)
        private set
    var playbackPaths by mutableStateOf<List<String>?>(null)
        private set
    var playNextPaths by mutableStateOf<List<String>>(emptyList())
        private set
    var playbackResumePath by mutableStateOf("")
        private set
    var playbackResumeActive by mutableStateOf(false)
        private set
    private var pendingResume: PendingResume? = null
    private var loadedTrackPath = ""
    private var trackRequest = 0
    private var errorRequest = 0
    private var wasPlaying = false
    private var playbackEndedAtEnd = false
    private var lastPositionSavedAt = 0L
    private var recommendationSessionPosition = 0.0
    private var notificationSyncAt = 0L

    // ------------------------------------------------------------ covers
    val covers = mutableStateMapOf<String, ImageBitmap>()
    private val coverBitmaps = HashMap<String, Bitmap>()
    private val coverAttempted = HashSet<String>()
    private var artworkGeneration = 0

    // ------------------------------------------------------------ updates
    var updateRelease by mutableStateOf<UpdateRelease?>(null)
        private set
    var updateChecked by mutableStateOf(false)
        private set
    var updateError by mutableStateOf<String?>(null)
        private set
    var checkingUpdate by mutableStateOf(false)
        private set
    var updateSheetOpen by mutableStateOf(false)
        private set
    var installingUpdate by mutableStateOf(false)
        private set
    var updateProgress by mutableStateOf<Int?>(null)
        private set
    var updateProgressText by mutableStateOf<String?>(null)
        private set
    var updateNote by mutableStateOf<String?>(null)
        private set
    var autoUpdateEnabled by mutableStateOf(updates.isAutoCheckEnabled())
        private set
    var dismissedVersion by mutableStateOf(store.dismissedVersion())
        private set

    // ------------------------------------------------------------ toast
    var toastMessage by mutableStateOf<String?>(null)
        private set
    private var toastJob: Job? = null

    init {
        tracksProviderBridge()
        refreshDeviceVolume()
        installEngineCallbacks()
        registerMediaCommands()
        observeAppEvents()
        initUpdates()
        initConnection()
        startTicker()
    }

    private fun tracksProviderBridge() {
        app.tracksProvider = { tracks }
        app.favoritesProvider = { favorites }
        app.playlistsProvider = { playlists }
    }

    private fun observeAppEvents() {
        scope.launch {
            app.events.statusChanged.collect {
                tailscaleRevision++
                maybeAutoReconnect()
            }
        }
        scope.launch {
            app.events.tailscaleChanged.collect {
                tailscaleRevision++
                syncNotification()
                maybeAutoReconnect()
            }
        }
        scope.launch {
            app.events.routeChanged.collect { handleMediaRouteChange() }
        }
        scope.launch {
            app.events.pairingLoginNeeded.collect { signInTailscaleFromPairing() }
        }
    }

    private fun initConnection() {
        val saved = connection
        if (saved == null) {
            openPairing(mode = "pair", allowBack = false, title = "Connect to your music")
            return
        }
        scope.launch { verifyConnection(resolving = true) }
    }

    // ------------------------------------------------------------ helpers / formatting

    fun currentTrack(): Track? = tracks.getOrNull(currentIndex)

    fun isFavorite(path: String): Boolean = favorites.contains(path)

    fun formatTime(ms: Long): String {
        val total = max(0L, ms) / 1000L
        return "%d:%02d".format(total / 60L, total % 60L)
    }

    fun durationMs(): Long {
        val reported = playbackDurationMs
        if (reported > 0) return reported
        val track = currentTrack() ?: return 0L
        return if (track.durationMs > 0) track.durationMs else (track.duration * 1000).toLong()
    }

    fun coverFor(path: String): ImageBitmap? = covers[path]

    fun showToast(message: String, durationMs: Long = 2600) {
        toastJob?.cancel()
        toastMessage = message
        toastJob = scope.launch {
            delay(durationMs)
            if (toastMessage == message) toastMessage = null
        }
    }

    private fun savePlaylistsToStore() {
        store.savePlaylists(playlists)
    }

    private fun bumpData() {
        dataRevision++
    }

    private fun compareNames(left: String, right: String): Int = collator.compare(left, right)

    private fun applySortOrder(list: List<Track>): List<Track> {
        return when (sortMode) {
            "title" -> list.sortedWith { a, b -> compareNames(a.displayTitle, b.displayTitle) }
            "date-added" -> list.sortedWith { a, b ->
                val byDate = b.addedAt.compareTo(a.addedAt)
                if (byDate != 0) byDate else compareNames(a.filename, b.filename)
            }
            else -> list
        }
    }

    // ------------------------------------------------------------ connection / pairing

    private fun stopPairCooldown() {
        cooldownJob?.cancel()
        cooldownJob = null
        if (pairing.cooldownLeft != 0) pairing = pairing.copy(cooldownLeft = 0)
    }

    private fun startPairCooldown(seconds: Int) {
        stopPairCooldown()
        val initial = max(1, seconds)
        pairing = pairing.copy(cooldownLeft = initial, busy = false, code = "", error = "")
        cooldownJob = scope.launch {
            var left = initial
            while (left > 0 && isActive) {
                pairing = pairing.copy(cooldownLeft = left)
                delay(1000)
                left--
            }
            if (isActive) {
                pairing = pairing.copy(cooldownLeft = 0, error = "")
                cooldownJob = null
            }
        }
    }

    fun openPairing(
        mode: String = "pair",
        allowBack: Boolean = false,
        title: String? = null,
        message: String? = null,
        kicker: String? = null,
        serverUrl: String? = null,
        code: String? = null,
    ) {
        stopPairCooldown()
        val offline = mode == "offline"
        val device = store.readDeviceName(HomeTunesCore.defaultDeviceName(Build.MODEL))
        val builtServer = serverUrl ?: pairing.serverUrl.ifEmpty { connection?.serverUrl ?: "" }
        pairing = PairingState(
            visible = true,
            offline = offline,
            allowBack = allowBack,
            kicker = kicker ?: if (offline) "CONNECTION LOST" else "HOMETUNES",
            title = title ?: if (offline) "HomeTunes is out of reach" else "Connect to your music",
            message = message ?: if (offline) {
                "This phone is still paired, but it could not reach HomeTunes. Make sure the PC is awake, HomeTunes is running, and this phone is on the same Wi-Fi or Tailscale network."
            } else {
                "Start HomeTunes on your PC, then scan the QR code in its window \u2014 or enter the address and 6-digit pairing code."
            },
            serverUrl = if (offline) "" else builtServer,
            code = if (offline) "" else (code ?: ""),
            uri = "",
            deviceName = device,
            error = "",
            busy = false,
            retryBusy = false,
            cooldownLeft = 0,
        )
    }

    fun closePairing() {
        if (!pairing.visible) return
        stopPairCooldown()
        pairing = pairing.copy(visible = false, error = "", busy = false, retryBusy = false, cooldownLeft = 0)
    }

    fun openConnectPairing() {
        openPairing(
            mode = "pair",
            allowBack = true,
            title = "Connect to HomeTunes",
            message = "Pair with the HomeTunes server on your PC to load its music library.",
            serverUrl = connection?.serverUrl ?: "",
        )
    }

    fun setPairingServerUrl(value: String) {
        pairing = pairing.copy(serverUrl = value, error = "")
    }

    fun setPairingCode(value: String) {
        val cleaned = value.filter { it.isDigit() || it.isWhitespace() }
            .replace(Regex("\\s+"), " ")
            .take(7)
        pairing = pairing.copy(code = cleaned, error = "")
    }

    fun setPairingDeviceName(value: String) {
        pairing = pairing.copy(deviceName = value)
    }

    fun setPairingUri(value: String) {
        pairing = pairing.copy(uri = value)
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            pairing = pairing.copy(error = "")
            return
        }
        try {
            val parsed = HomeTunesCore.parsePairingUri(trimmed)
            pairing = pairing.copy(
                serverUrl = parsed.serverUrl,
                code = if (parsed.code.isNotEmpty()) parsed.code else pairing.code,
                error = "",
            )
        } catch (error: Exception) {
            pairing = pairing.copy(error = error.message ?: "That pairing link is not valid.")
        }
    }

    /**
     * Applies the text decoded from the desktop pairing QR
     * (`hometunes://pair?host=...&port=...&code=...`) and starts pairing.
     * Returns null when the code was accepted, or a message for the scanner
     * to show while it keeps looking.
     */
    fun pairWithQr(text: String): String? {
        val parsed = try {
            HomeTunesCore.parsePairingUri(text)
        } catch (error: Exception) {
            return error.message ?: "That QR code is not a valid HomeTunes pairing link."
        }
        if (!HomeTunesCore.isValidPairingCode(parsed.code)) {
            return "That QR code does not contain a 6-digit pairing code. Show the QR in the HomeTunes window again."
        }
        if (pairing.busy) return "Already pairing. Give it a moment."
        pairing = pairing.copy(
            serverUrl = parsed.serverUrl,
            code = parsed.code,
            uri = "",
            error = "",
        )
        submitPairing()
        return null
    }

    fun handleDeepLink(uri: String?) {
        if (uri.isNullOrBlank()) return
        val parsed = try {
            HomeTunesCore.parsePairingUri(uri)
        } catch (_: Exception) {
            return
        }
        val hasSaved = connection != null
        openPairing(
            mode = "pair",
            allowBack = hasSaved,
            title = if (hasSaved) "Connect to HomeTunes" else "Connect to your music",
            message = if (hasSaved) {
                "A pairing link was received. Enter the new 6-digit code, or confirm the details below, to pair with this PC. Pairing a different PC replaces this connection on your phone."
            } else null,
            serverUrl = parsed.serverUrl,
            code = parsed.code,
        )
        if (hasSaved && !connected && !connecting) {
            scope.launch { verifyConnection(keepPairingOpen = true) }
        }
    }

    fun submitPairing() {
        val state = pairing
        if (state.cooldownLeft > 0 || state.busy) return
        val serverInput = state.serverUrl
        val codeInput = state.code
        var serverUrl: String
        try {
            val uriValue = state.uri.trim()
            if (uriValue.isNotEmpty() && serverInput.trim().isEmpty()) {
                val parsed = HomeTunesCore.parsePairingUri(uriValue)
                serverUrl = parsed.serverUrl
                if (codeInput.trim().isEmpty()) {
                    pairing = pairing.copy(code = parsed.code)
                }
            } else {
                serverUrl = HomeTunesCore.normalizeServerUrl(serverInput.ifEmpty { uriValue })
            }
        } catch (error: Exception) {
            pairing = pairing.copy(error = error.message ?: "Enter the HomeTunes address shown on your PC.")
            return
        }
        val codeToUse = if (pairing.code.isNotEmpty()) pairing.code else codeInput
        pairing = pairing.copy(error = "", busy = true, serverUrl = serverUrl)
        scope.launch {
            try {
                val deviceName = pairing.deviceName.trim().ifEmpty {
                    store.readDeviceName(HomeTunesCore.defaultDeviceName(Build.MODEL))
                }
                val result = client.pairAndConnect(serverUrl, codeToUse, deviceName)
                store.saveDeviceName(result.deviceName)
                val next = Connection(
                    serverUrl = result.serverUrl,
                    key = result.key,
                    deviceName = result.deviceName,
                    pairedAt = result.pairedAt,
                )
                connection = next
                store.saveConnection(next)
                serverInfo = result.serverInfo
                connected = true
                connecting = false
                libraryVersion = 0
                libraryTotal = 0
                libraryLoadedMarker = ""
                pairing = pairing.copy(busy = false)
                closePairing()
                tailscale.refreshEffectiveRoute()
                bumpData()
                ensureLibraryLoaded()
            } catch (error: Exception) {
                if (error is HomeTunesException && error.code == "too_many_attempts") {
                    startPairCooldown(error.retryAfter.takeIf { it > 0 } ?: 60)
                } else {
                    pairing = pairing.copy(busy = false, error = HomeTunesCore.friendlyPairingError(error))
                }
            }
        }
    }

    fun retryConnection() {
        if (connection == null) {
            openPairing(mode = "pair", allowBack = false)
            return
        }
        if (pairing.retryBusy) return
        pairing = pairing.copy(retryBusy = true)
        scope.launch {
            verifyConnection()
            if (pairing.visible) pairing = pairing.copy(retryBusy = false)
        }
    }

    private suspend fun verifyConnection(resolving: Boolean = false, keepPairingOpen: Boolean = false): Boolean {
        val current = connection ?: return false
        connecting = true
        val wasConnected = connected
        try {
            val info = client.verifyConnection(current)
            serverInfo = info
            connected = true
            connecting = false
            tailscale.refreshEffectiveRoute()
            if (!keepPairingOpen && pairing.visible) closePairing()
            ensureLibraryLoaded()
            return true
        } catch (error: Exception) {
            connecting = false
            connected = false
            serverInfo = null
            if (wasConnected) handleDisconnected()
            val code = (error as? HomeTunesException)?.code
            if (code == "unauthorized" || code == "unpaired") {
                stopPairCooldown()
                openPairing(
                    mode = "pair",
                    allowBack = false,
                    kicker = "PAIR AGAIN",
                    title = if (code == "unpaired") "HomeTunes is waiting for a phone" else "Pair this phone again",
                    message = if (code == "unpaired") {
                        "This phone is not paired with HomeTunes anymore. Enter the new 6-digit code shown in the HomeTunes window on your PC."
                    } else {
                        "HomeTunes does not recognize this phone anymore. Press Remove Phone in the HomeTunes window, then enter the new 6-digit code shown there."
                    },
                    serverUrl = current.serverUrl,
                )
                return false
            }
            val tailscaleIssue = code == "tailscale_login" || code == "tailscale_unavailable"
            openPairing(
                mode = "offline",
                allowBack = true,
                title = if (tailscaleIssue) {
                    if (code == "tailscale_login") "Sign in to Tailscale" else "Built-in Tailscale is not ready"
                } else "HomeTunes is out of reach",
                message = if (tailscaleIssue) {
                    error.message
                } else if (code == "bad_response") {
                    "That address answered, but it is not HomeTunes. Check the server address in Settings, or start HomeTunes on your PC."
                } else {
                    "This phone is still paired, but it could not reach HomeTunes. Make sure the PC is awake, HomeTunes is running, and this phone is on the same Wi-Fi or Tailscale network."
                },
            )
            return false
        }
    }

    private fun onAuthLost(message: String?) {
        val current = connection ?: return
        val wasConnected = connected
        connected = false
        connecting = false
        serverInfo = null
        if (wasConnected) handleDisconnected()
        stopPairCooldown()
        openPairing(
            mode = "pair",
            allowBack = false,
            kicker = "PAIR AGAIN",
            title = "Pair this phone again",
            message = message ?: "HomeTunes does not recognize this phone anymore. Press Remove Phone in the HomeTunes window, then enter the new 6-digit code shown there.",
            serverUrl = current.serverUrl,
        )
    }

    private fun handleDisconnected() {
        libraryLoadedMarker = ""
        trackRequest++
        loadedTrackPath = ""
        trackLoading = false
        pendingResume = null
        engine.pause()
        engine.stop()
        isPlaying = false
        isBuffering = false
        wasPlaying = false
        playbackPositionMs = 0
        syncNotification()
    }

    private fun maybeAutoReconnect() {
        val current = connection ?: return
        if (!connected && !connecting && !autoReconnectScheduled) {
            if (pairing.visible && !pairing.offline) return
            if (!tailscale.route(current.serverUrl).ready) return
            autoReconnectScheduled = true
            scope.launch {
                try {
                    verifyConnection()
                } finally {
                    autoReconnectScheduled = false
                }
            }
        }
    }

    fun settingsConnectionAction() {
        if (connected) {
            openPairing(
                mode = "pair",
                allowBack = true,
                title = "Connect to HomeTunes",
                message = "Enter the address and 6-digit code from the HomeTunes window on your PC. Pairing a different PC replaces this connection on your phone.",
                serverUrl = connection?.serverUrl ?: "",
            )
        } else if (connection != null) {
            retryConnection()
        } else {
            openPairing(mode = "pair", allowBack = true, title = "Connect to your music", serverUrl = "")
        }
    }

    fun settingsPairAction() {
        val current = connection
        if (current == null) {
            openPairing(mode = "pair", allowBack = true, title = "Connect to your music", serverUrl = "")
            return
        }
        confirmDialog = ConfirmDialogState(
            visible = true,
            title = "Unpair phone?",
            message = "Unpair this phone from HomeTunes? You will need a new 6-digit code from the PC to connect again.",
            confirmLabel = "Unpair",
            action = ConfirmAction.UNPAIR,
        )
    }

    private fun launchUnpair() {
        val previous = connection ?: return
        scope.launch {
            connection = null
            store.saveConnection(null)
            val wasConnected = connected
            connected = false
            connecting = false
            serverInfo = null
            libraryVersion = 0
            libraryTotal = 0
            libraryLoadedMarker = ""
            clearCovers()
            if (wasConnected) handleDisconnected()
            bumpData()
            var remoteOk = true
            try {
                client.unpairRemote(previous)
            } catch (_: Exception) {
                remoteOk = false
            }
            tailscale.clearTailscaleTarget()
            openPairing(
                mode = "pair",
                allowBack = true,
                kicker = "UNPAIRED",
                title = "This phone was unpaired",
                message = if (remoteOk) {
                    "HomeTunes generated a new 6-digit code. Enter it above to pair again."
                } else {
                    "This phone forgot the connection. If HomeTunes still shows it as paired, press Remove Phone on the PC, then enter the new code here."
                },
                serverUrl = previous.serverUrl,
            )
        }
    }

    // ------------------------------------------------------------ Tailscale

    val tailscaleEnabled: Boolean
        get() {
            tailscaleRevision
            return tailscale.enabled
        }

    val tailscaleBusy: Boolean
        get() {
            tailscaleRevision
            return tailscale.busy
        }

    val tailscaleToggleDisabled: Boolean
        get() {
            tailscaleRevision
            return tailscale.busy || tailscaleToggleBusy
        }

    fun tailscaleStatusText(): String {
        tailscaleRevision
        return tailscale.statusText(connection)
    }

    fun tailscaleAuthText(): String {
        tailscaleRevision
        return tailscale.authText()
    }

    fun tailscaleSignInDisabled(): Boolean {
        tailscaleRevision
        val status = tailscale.status
        return tailscale.busy || tailscaleToggleBusy || (tailscale.enabled && status.connected && status.signedIn)
    }

    fun tailscaleSignOutDisabled(): Boolean {
        tailscaleRevision
        return tailscale.busy || tailscaleToggleBusy || !tailscale.enabled
    }

    fun pairingTailscaleUi(): TailscaleCoordinator.PairingTailscaleUi {
        tailscaleRevision
        return tailscale.pairingUi(pairing.busy || pairingTailscaleBusy)
    }

    fun toggleTailscale() {
        val next = !tailscaleEnabled
        tailscale.setEnabled(next, openLogin = true)
        tailscaleRevision++
    }

    fun signInTailscale() {
        tailscale.signIn()
        tailscaleRevision++
    }

    fun signOutTailscale() {
        tailscale.signOut()
        tailscaleRevision++
    }

    fun requestTailscaleSignOut() {
        confirmDialog = ConfirmDialogState(
            visible = true,
            title = "Sign out of Tailscale?",
            message = "Sign out of Tailscale on this phone? You will need to sign in again to reach HomeTunes away from home.",
            confirmLabel = "Sign out",
            action = ConfirmAction.SIGN_OUT_TAILSCALE,
        )
    }

    private fun signInTailscaleFromPairing() {
        pairingTailscaleBusy = true
        pairing = pairing.copy(error = "")
        try {
            if (!tailscale.enabled) tailscale.setEnabled(true, openLogin = true) else tailscale.signIn()
        } finally {
            pairingTailscaleBusy = false
            tailscaleRevision++
        }
    }

    fun signInTailscaleFromPairingClick() {
        if (pairingTailscaleBusy || tailscale.busy) return
        pairingTailscaleBusy = true
        tailscaleRevision++
        try {
            if (!tailscale.enabled) tailscale.setEnabled(true, openLogin = true) else tailscale.signIn()
        } finally {
            pairingTailscaleBusy = false
            tailscaleRevision++
        }
    }

    // ------------------------------------------------------------ settings text

    fun settingsServerStatus(): String {
        if (connecting) return "Connecting\u2026"
        val current = connection
        val address = current?.let { HomeTunesCore.hostPort(it.serverUrl) } ?: ""
        return if (connected) {
            val version = serverInfo?.version?.takeIf { it.isNotEmpty() }?.let { " \u00b7 HomeTunes $it" } ?: ""
            "Connected to $address$version"
        } else {
            if (current != null) "Not connected \u00b7 $address" else "Not connected"
        }
    }

    fun settingsLibraryStatus(): String {
        return if (libraryTotal > 0) {
            val songs = if (libraryTotal == 1) "song" else "songs"
            val lib = if (libraryVersion > 0) " \u00b7 library v$libraryVersion" else ""
            "$libraryTotal $songs on HomeTunes$lib"
        } else {
            "Check HomeTunes for new or removed songs"
        }
    }

    fun settingsPairingStatus(): String {
        return when {
            connected -> "Paired as ${connection?.deviceName.orEmpty()}"
            connection != null -> "Not connected to the paired server"
            else -> "Not paired with a server"
        }
    }

    fun settingsFolderAction(): String = if (connected) "Change" else "Connect"
    fun settingsPairActionLabel(): String = if (connected) "Unpair" else "Pair"
    fun settingsTailscaleToggleLabel(): String = if (tailscaleEnabled) "Turn off" else "Turn on"
    fun settingsTailscaleSignInLabel(): String = if (tailscaleEnabled && tailscale.status.connected && tailscale.status.signedIn) "Signed in" else "Sign in"
    fun settingsTailscaleSignOutLabel(): String = "Sign out"
    fun aboutVersion(): String = "v${updates.currentVersion}"

    // ------------------------------------------------------------ library

    private fun connectionMarker(): String = connection?.let { "${it.serverUrl}|${it.pairedAt}" } ?: ""

    private fun ensureLibraryLoaded() {
        if (!connected || connection == null) return
        val marker = connectionMarker()
        if (libraryLoading || marker == libraryLoadedMarker) return
        libraryLoading = true
        scope.launch {
            try {
                loadLibrary(resume = true, announce = false)
            } finally {
                libraryLoading = false
            }
        }
    }

    private suspend fun syncLibraryAndMeta(): List<Track> {
        val current = connection ?: throw HomeTunesException("no_server", "Connect to HomeTunes first.")
        if (!connected) throw HomeTunesException("network", "HomeTunes is not connected right now.", 0)
        val result = client.syncLibrary(current)
        libraryTotal = result.total
        libraryVersion = result.libraryVersion
        return result.tracks
    }

    private suspend fun loadLibrary(resume: Boolean, announce: Boolean) {
        if (!connected) return
        try {
            val found = syncLibraryAndMeta()
            reconcileLibraryScan(found, null)
            if (tracks.isEmpty()) {
                playerNoticeTitle = "No songs yet"
                playerNoticeArtist = "Add music in HomeTunes on your PC, then refresh"
            }
            libraryLoadedMarker = connectionMarker()
            if (resume) restoreLastSession()
            if (announce) {
                showToast(
                    if (tracks.isNotEmpty()) {
                        "${tracks.size} ${if (tracks.size == 1) "song" else "songs"} loaded from HomeTunes"
                    } else "HomeTunes has no songs yet",
                )
            }
        } catch (error: HomeTunesException) {
            if (error.code == "unauthorized") {
                onAuthLost(error.message)
                return
            }
            if (announce) showToast(error.message ?: "Could not load your HomeTunes library")
        } catch (error: Exception) {
            if (announce) showToast(error.message ?: "Could not load your HomeTunes library")
        }
    }

    fun refreshLibrary() {
        if (connected) rescan() else openConnectPairing()
    }

    fun rescan() {
        if (!connected) {
            openConnectPairing()
            return
        }
        if (rescanning) return
        rescanning = true
        scope.launch {
            try {
                val oldTrack = currentTrack()?.path
                val found = syncLibraryAndMeta()
                val removedCurrent = reconcileLibraryScan(found, oldTrack)
                showToast(
                    if (removedCurrent) "Current song is no longer in your HomeTunes library"
                    else "${tracks.size} ${if (tracks.size == 1) "song" else "songs"} in your HomeTunes library",
                )
            } catch (error: HomeTunesException) {
                if (error.code == "unauthorized") {
                    onAuthLost(error.message)
                } else {
                    showToast(error.message ?: "Could not reach HomeTunes to refresh your library")
                }
            } catch (error: Exception) {
                showToast(error.message ?: "Could not reach HomeTunes to refresh your library")
            } finally {
                rescanning = false
            }
        }
    }

    /**
     * Reconciles the freshly scanned library with saved playlists, favorites,
     * order, added dates and the currently playing song.
     */
    private fun reconcileLibraryScan(found: List<Track>, previousTrackPath: String?): Boolean {
        val lower: (String) -> String = { it.lowercase(Locale.ROOT) }
        val available = found.map { lower(it.path) }.toSet()
        val keepReference: (String) -> Boolean = { available.contains(lower(it)) }

        recommender.prune { available.contains(lower(it)) }

        val lastPlayedPath = store.readLastPlayedTrack()
        if (lastPlayedPath != null && !available.contains(lower(lastPlayedPath))) {
            store.saveLastPlayedTrack(null)
            val savedPosition = store.readLastPosition()
            if (savedPosition != null && savedPosition.path.equals(lastPlayedPath, ignoreCase = true)) {
                store.saveLastPosition(null)
            }
        }

        var playlistsChanged = false
        var nextPlaylists = playlists
        val updatedPlaylists = playlists.map { playlist ->
            val kept = playlist.tracks.filter(keepReference)
            if (kept.size != playlist.tracks.size) {
                playlistsChanged = true
                playlist.copy(tracks = kept)
            } else playlist
        }
        if (playlistsChanged) {
            playlists = updatedPlaylists
            store.savePlaylists(updatedPlaylists)
        }

        val keptFavorites = favorites.filter(keepReference).toSet()
        val favoritesChanged = keptFavorites.size != favorites.size
        if (favoritesChanged) {
            favorites = keptFavorites
            store.saveFavorites(keptFavorites)
        }

        val added = store.readAddedDates()
        val prunedAdded = LinkedHashMap<String, Long>()
        for ((savedPath, value) in added) {
            if (available.contains(lower(savedPath))) prunedAdded[savedPath] = value
        }
        val now = System.currentTimeMillis()
        var addedChanged = prunedAdded.size != added.size
        val withDates = found.map { item ->
            val existingStamp = prunedAdded[item.path] ?: prunedAdded.entries.firstOrNull { it.key.equals(item.path, ignoreCase = true) }?.value
            if (existingStamp != null) {
                item.copy(addedAt = existingStamp)
            } else {
                addedChanged = true
                prunedAdded[item.path] = now
                item.copy(addedAt = now)
            }
        }
        if (addedChanged) store.saveAddedDates(prunedAdded)

        val previousTracks = tracks
        val known = previousTracks.associateBy { lower(it.path) }
        var merged = withDates.map { item ->
            val existing = known[lower(item.path)]
            if (existing == null) item
            else existing.copy(
                id = item.id,
                path = item.path,
                filename = item.filename,
                title = item.title,
                artist = item.artist,
                album = item.album,
                albumArtist = item.albumArtist,
                composer = item.composer,
                trackNumber = item.trackNumber,
                disc = item.disc,
                year = item.year,
                genre = item.genre,
                duration = item.duration,
                durationMs = item.durationMs,
                mime = item.mime,
                size = item.size,
                hasCover = item.hasCover,
                addedAt = item.addedAt,
            )
        }

        // Restore the user's manual order for songs that already had one.
        val savedOrder = store.readOrder()
        if (savedOrder.isNotEmpty()) {
            val orderIndex = HashMap<String, Int>()
            savedOrder.forEachIndexed { index, path -> orderIndex.putIfAbsent(lower(path), index) }
            merged = merged.sortedWith { a, b ->
                val left = orderIndex[lower(a.path)] ?: Int.MAX_VALUE
                val right = orderIndex[lower(b.path)] ?: Int.MAX_VALUE
                if (left != right) left.compareTo(right) else compareNames(a.filename, b.filename)
            }
        }
        tracks = merged

        val previousKey = previousTrackPath?.lowercase(Locale.ROOT).orEmpty()
        currentIndex = if (previousKey.isNotEmpty()) {
            merged.indexOfFirst { lower(it.path) == previousKey }
        } else -1
        if (playbackPaths != null) {
            playbackPaths = playbackPaths!!.filter(keepReference)
        }
        val currentWasRemoved = previousKey.isNotEmpty() && currentIndex < 0
        if (currentWasRemoved) {
            trackRequest++
            currentIndex = -1
            loadedTrackPath = ""
            trackLoading = false
            engine.pause()
            engine.stop()
            pendingResume = null
            val last = store.readLastPlayedTrack()
            if (last != null && lower(last) == previousKey) {
                store.saveLastPlayedTrack(null)
                val savedPosition = store.readLastPosition()
                if (savedPosition != null && lower(savedPosition.path) == previousKey) store.saveLastPosition(null)
            }
            playerNoticeTitle = if (tracks.isNotEmpty()) "Track unavailable" else "No music found"
            playerNoticeArtist = if (tracks.isNotEmpty()) "Removed from your HomeTunes library" else "HomeTunes has no songs yet"
            playbackPositionMs = 0
            playbackDurationMs = 0
            isPlaying = false
            wasPlaying = false
            playbackEnded = false
            syncNotification()
        }
        if (playbackSource?.type == "playlist" && playlists.none { it.id == playbackSource?.id }) {
            playbackSource = PlaybackSource("all")
            playbackPaths = null
            store.savePlaybackSource(playbackSource)
        }
        bumpData()
        syncNotification()
        return currentWasRemoved
    }

    private fun restoreLastSession() {
        if (tracks.isEmpty() || currentIndex >= 0) return
        val lastPath = store.readLastPlayedTrack() ?: return
        val lastIndex = tracks.indexOfFirst { it.path.equals(lastPath, ignoreCase = true) }
        if (lastIndex < 0) return
        val track = tracks[lastIndex]

        var source = store.readPlaybackSource() ?: PlaybackSource("all")
        if (source.type == "playlist" && playlists.none { it.id == source.id }) source = PlaybackSource("all")
        playbackSource = source
        setPlaybackPaths(sourceTrackPaths(), track.path)

        // The Activity may have been recreated while the process-wide player
        // kept this exact stream loaded. Re-attach to it instead of reloading.
        if (engine.currentUrl != null && loadedTrackPath.isEmpty()) {
            currentIndex = lastIndex
            loadedTrackPath = track.path
            pendingResume = null
            isPlaying = engine.isPlaying()
            wasPlaying = isPlaying
            isBuffering = engine.isBuffering()
            playbackPositionMs = engine.currentPosition()
            playbackDurationMs = if (engine.duration() > 0) engine.duration() else track.durationMs
            loadCover(track)
            bumpData()
            syncNotification()
            return
        }

        val saved = store.readLastPosition()
        if (saved != null && saved.path.equals(track.path, ignoreCase = true) && saved.time >= 0) {
            pendingResume = PendingResume(track.path, saved.time)
        }
        playTrack(lastIndex, autoplay = false)
    }

    // ------------------------------------------------------------ sort / playback context

    fun setSortMode(mode: String) {
        if (mode != "manual" && mode != "title" && mode != "date-added") return
        sortMode = mode
        store.saveSortMode(mode)
        if (!shuffle && playbackSource != null) refreshPlaybackContext()
        bumpData()
    }

    private fun trackForPath(path: String): Track? = tracks.firstOrNull { it.path == path }

    private fun sourceTrackPaths(): List<String> {
        return when (playbackSource?.type) {
            "playlist" -> {
                val playlist = playlists.firstOrNull { it.id == playbackSource?.id }
                applySortOrder((playlist?.tracks ?: emptyList()).mapNotNull { trackForPath(it) }).map { it.path }
            }
            "favorites" -> applySortOrder(tracks.filter { favorites.contains(it.path) }).map { it.path }
            "recommendations" -> playbackPaths ?: recommender.recommend(currentIndex)
            else -> applySortOrder(tracks).map { it.path }
        }
    }

    private fun setPlaybackPaths(paths: List<String>, firstPath: String? = currentTrack()?.path) {
        playNextPaths = emptyList()
        playbackResumePath = ""
        playbackResumeActive = false
        val seen = HashSet<String>()
        val available = ArrayList<String>()
        for (path in paths) {
            if (seen.contains(path) || trackForPath(path) == null) continue
            seen.add(path)
            available.add(path)
        }
        if (shuffle && available.size > 1) {
            for (i in available.lastIndex downTo 1) {
                val j = Random.nextInt(i + 1)
                val temp = available[i]
                available[i] = available[j]
                available[j] = temp
            }
            val first = if (firstPath != null) available.indexOf(firstPath) else -1
            if (first > 0) {
                val item = available.removeAt(first)
                available.add(0, item)
            }
        }
        playbackPaths = available
    }

    private fun syncPlaybackQueueFromPlaylist(playlist: Playlist) {
        val source = playbackSource
        if (source?.type != "playlist" || source.id != playlist.id) return
        val available = playlist.tracks.filter { path -> tracks.any { it.path == path } }
        val availableSet = available.toSet()
        val previous = (playbackPaths ?: emptyList()).filter { path -> tracks.any { it.path == path } }
        val kept = previous.filter { availableSet.contains(it) }.toMutableList()
        for (index in available.indices) {
            val path = available[index]
            if (kept.contains(path)) continue
            var insertAt = kept.size
            for (earlier in index - 1 downTo 0) {
                val position = kept.indexOf(available[earlier])
                if (position >= 0) {
                    insertAt = position + 1
                    break
                }
            }
            kept.add(insertAt, path)
        }
        val currentPath = currentTrack()?.path
        if (currentPath != null && !playbackResumeActive && !availableSet.contains(currentPath) && !kept.contains(currentPath)) {
            kept.add(0, currentPath)
        }
        if (playbackResumePath.isNotEmpty() && !availableSet.contains(playbackResumePath)) {
            playbackResumePath = ""
            playbackResumeActive = false
        }
        playbackPaths = kept.distinct()
    }

    private fun playbackAnchorIndex(sequence: List<String>): Int {
        if (playbackResumeActive && playbackResumePath.isNotEmpty()) {
            val resumePosition = sequence.indexOf(playbackResumePath)
            if (resumePosition >= 0) return resumePosition
        }
        val currentPath = currentTrack()?.path ?: return -1
        return sequence.indexOf(currentPath)
    }

    private fun refreshPlaybackContext() {
        val queued = playNextPaths
        val resumePath = playbackResumePath
        val resumeActive = playbackResumeActive
        val firstPath = if (resumeActive && resumePath.isNotEmpty()) resumePath else currentTrack()?.path
        setPlaybackPaths(sourceTrackPaths(), firstPath)
        if (resumeActive && resumePath.isNotEmpty() && playbackPaths?.contains(resumePath) == true) {
            playbackResumePath = resumePath
            playbackResumeActive = true
        }
        playNextPaths = queued.filter { path -> tracks.any { it.path == path } }
    }

    fun toggleShuffle() {
        shuffle = !shuffle
        if (shuffle) repeatMode = "off"
        store.saveShuffle(shuffle)
        store.saveRepeatMode(repeatMode)
        if (playbackSource != null) refreshPlaybackContext()
        showToast(if (shuffle) "Shuffle is on" else "Shuffle is off")
    }

    fun selectRepeat(target: String) {
        if (target != "all" && target != "one") return
        val ended = playbackEnded
        val wasShuffle = shuffle
        val next = if (repeatMode == target) "off" else target
        repeatMode = next
        shuffle = false
        store.saveShuffle(false)
        store.saveRepeatMode(next)
        if (wasShuffle && playbackSource != null) refreshPlaybackContext()
        if (next == "one" && ended && currentIndex >= 0) playTrack(currentIndex)
        showToast(
            when (next) {
                "all" -> "Repeat all is on"
                "one" -> "Repeat one is on"
                else -> "Repeat is off"
            },
        )
    }

    // ------------------------------------------------------------ playback

    private fun installEngineCallbacks() {
        engine.onPlaybackState = { handleEngineState() }
        engine.onEnded = { handleTrackEnded() }
        engine.onError = {
            val track = currentTrack()
            if (track != null) {
                val request = trackRequest
                scope.launch { handleTrackPlaybackError(track, request) }
            } else {
                isPlaying = false
                wasPlaying = false
            }
        }
    }

    private fun registerMediaCommands() {
        PlaybackCommandRouter.onToggle = { playPause() }
        PlaybackCommandRouter.onPlay = { mediaPlay() }
        PlaybackCommandRouter.onPause = { mediaPause() }
        PlaybackCommandRouter.onNext = { mediaNext() }
        PlaybackCommandRouter.onPrevious = { mediaPrevious() }
        PlaybackCommandRouter.onSeek = { position -> mediaSeek(position) }
    }

    private fun mediaPlay() {
        if (currentIndex < 0) {
            if (tracks.isNotEmpty()) playTrack(0)
            return
        }
        if (engine.hasError()) playTrack(currentIndex) else if (!engine.isPlaying()) engine.play()
    }

    private fun mediaPause() {
        if (engine.isPlaying()) engine.pause()
    }

    private fun mediaNext() {
        if (repeatMode == "one") restartCurrentTrack() else moveTrack(1)
    }

    private fun mediaPrevious() {
        if (repeatMode == "one") {
            restartCurrentTrack()
            return
        }
        if (engine.currentPosition() > 3000 && currentIndex >= 0) {
            engine.seekTo(0)
            playbackPositionMs = 0
            syncNotification()
            return
        }
        moveTrack(-1)
    }

    private fun mediaSeek(positionMs: Long) {
        if (currentIndex < 0 || loadedTrackPath.isEmpty()) return
        val maxPosition = if (engine.duration() > 0) engine.duration() else durationMs()
        val clamped = positionMs.coerceIn(0L, if (maxPosition > 0) maxPosition else positionMs.coerceAtLeast(0L))
        engine.seekTo(clamped)
        playbackPositionMs = clamped
        recommendationSessionPosition = clamped / 1000.0
        syncNotification()
    }

    private fun handleEngineState() {
        val playingNow = engine.isPlaying()
        if (playingNow && !wasPlaying) {
            val track = currentTrack()
            if (track != null) {
                recommender.start(track.path)
                recommendationSessionPosition = engine.currentPosition() / 1000.0
            }
        } else if (!playingNow && wasPlaying) {
            savePlaybackPosition(true)
            recommender.flush()
        }
        wasPlaying = playingNow
        isPlaying = playingNow
        isBuffering = engine.isBuffering()
        val reported = engine.duration()
        if (reported > 0) playbackDurationMs = reported
        syncNotification()
    }

    private fun startTicker() {
        scope.launch {
            while (isActive) {
                delay(250)
                tick()
            }
        }
    }

    private fun tick() {
        val track = currentTrack()
        if (track != null && loadedTrackPath == track.path) {
            val position = engine.currentPosition()
            val duration = engine.duration().takeIf { it > 0 } ?: track.durationMs
            playbackPositionMs = position
            if (duration > 0) playbackDurationMs = duration
            val playingNow = engine.isPlaying()
            if (playingNow != isPlaying) handleEngineState()
            if (playingNow) {
                savePlaybackPosition(false)
                val seconds = position / 1000.0
                val delta = seconds - recommendationSessionPosition
                if (recommender.isTracking(track.path)) {
                    recommender.recordProgress(track.path, delta)
                }
                recommendationSessionPosition = seconds
                val now = System.currentTimeMillis()
                if (now - notificationSyncAt >= 1000) {
                    notificationSyncAt = now
                    syncNotification()
                }
            }
        }
    }

    private fun savePlaybackPosition(force: Boolean = false) {
        val track = currentTrack() ?: return
        if (loadedTrackPath != track.path) return
        val now = System.currentTimeMillis()
        if (!force && now - lastPositionSavedAt < 3000) return
        lastPositionSavedAt = now
        val position = engine.currentPosition().coerceAtLeast(0L)
        store.saveLastPosition(LastPosition(track.path, position / 1000.0))
    }

    fun toggleFavorite() {
        val track = currentTrack()
        if (track == null) {
            showToast("Play a song to save it as a favorite")
            return
        }
        toggleFavoriteForTrack(track.path)
    }

    fun toggleFavoriteForTrack(path: String) {
        val next = if (favorites.contains(path)) favorites - path else favorites + path
        favorites = next
        store.saveFavorites(next)
        recommender.invalidate(trackForPath(path))
        bumpData()
    }

    private fun resetArtwork() {
        val track = currentTrack()
        if (track != null) loadCover(track)
    }

    fun playTrack(index: Int, autoplay: Boolean = true, oneOff: Boolean = false) {
        if (tracks.isEmpty()) {
            showToast("Connect to HomeTunes and load your library first")
            return
        }
        val count = tracks.size
        val normalized = ((index % count) + count) % count
        val nextTrack = tracks[normalized]
        val oldTrack = currentTrack()
        if (!recommender.isTracking(nextTrack.path)) {
            recommender.finish(completed = false, skipped = true, duration = durationMs() / 1000.0)
        }
        if (playbackSource == null) playbackSource = PlaybackSource("all")
        store.savePlaybackSource(playbackSource)
        if (playbackPaths == null && shuffle) setPlaybackPaths(sourceTrackPaths(), nextTrack.path)
        savePlaybackPosition(true)

        if (oneOff && !playbackResumeActive) {
            val previousPath = oldTrack?.path
            val contextPaths = playbackPaths?.takeIf { it.isNotEmpty() } ?: sourceTrackPaths()
            if (previousPath != null && contextPaths.contains(previousPath)) {
                playbackResumePath = previousPath
                playbackResumeActive = true
            }
        }

        currentIndex = normalized
        val track = tracks[currentIndex]
        if (!oneOff && playbackPaths?.contains(track.path) == true) playbackResumeActive = false
        store.saveLastPlayedTrack(track.path)
        if (!pendingResume?.path.equals(track.path, ignoreCase = true)) {
            pendingResume = null
            store.saveLastPosition(LastPosition(track.path, 0.0))
        }
        val request = ++trackRequest
        playbackEnded = false
        trackLoading = true
        isPlaying = false
        wasPlaying = false
        isBuffering = false
        playbackPositionMs = 0
        playbackDurationMs = track.durationMs
        loadCover(track)
        bumpData()
        syncNotification()

        scope.launch {
            val streamUrl = try {
                client.getStreamUrl(track.path)
            } catch (error: Exception) {
                if (request != trackRequest) return@launch
                trackLoading = false
                isPlaying = false
                wasPlaying = false
                showToast(error.message ?: "Could not load this song from HomeTunes")
                if (error is HomeTunesException && error.code == "not_found") {
                    handleTrackPlaybackError(track, request)
                }
                syncNotification()
                return@launch
            }
            if (request != trackRequest) return@launch
            val saved = pendingResume
            val resumeMs = if (saved != null && saved.path.equals(track.path, ignoreCase = true)) {
                pendingResume = null
                val duration = track.durationMs
                val seconds = if (duration > 0) {
                    min(saved.time, max(0.0, duration / 1000.0 - 0.25))
                } else saved.time
                (seconds * 1000.0).toLong().coerceAtLeast(0L)
            } else {
                pendingResume = null
                0L
            }
            loadedTrackPath = track.path
            trackLoading = false
            playbackPositionMs = resumeMs
            lastRecPositionFor(track, resumeMs)
            store.saveLastPosition(LastPosition(track.path, resumeMs / 1000.0))
            engine.load(streamUrl, resumeMs, autoplay)
            if (!autoplay) {
                isPlaying = false
                wasPlaying = false
            } else {
                isPlaying = engine.isPlaying()
                wasPlaying = isPlaying
                isBuffering = engine.isBuffering()
            }
            syncNotification()
        }
    }

    private fun lastRecPositionFor(track: Track, resumeMs: Long) {
        if (recommender.isTracking(track.path)) {
            recommendationSessionPosition = resumeMs / 1000.0
        }
    }

    fun playPause() {
        if (tracks.isEmpty()) {
            openConnectPairing()
            return
        }
        if (currentIndex < 0) {
            playTrack(0)
            return
        }
        if (engine.isPlaying()) {
            engine.pause()
        } else if (engine.hasError()) {
            playTrack(currentIndex)
        } else {
            engine.play()
        }
    }

    fun restartCurrentTrack() {
        if (currentIndex >= 0) playTrack(currentIndex) else playTrack(0)
    }

    private fun stopPlaybackAtQueueEnd() {
        engine.pause()
        engine.seekTo(0)
        isPlaying = false
        wasPlaying = false
        playbackPositionMs = 0
        playbackEnded = true
        syncNotification()
    }

    private fun moveTrack(direction: Int) {
        if (tracks.isEmpty()) {
            showToast("Connect to HomeTunes and load your library first")
            return
        }
        if (currentIndex < 0) {
            playTrack(0)
            return
        }
        if (direction > 0 && playNextPaths.isNotEmpty()) {
            val nextPath = playNextPaths.firstOrNull { path -> tracks.any { it.path == path } }
            if (nextPath != null) {
                playNextPaths = playNextPaths.filter { it != nextPath }
                val index = tracks.indexOfFirst { it.path == nextPath }
                if (index >= 0) {
                    playTrack(index, autoplay = true, oneOff = true)
                    return
                }
            }
        }
        if (playbackPaths == null) {
            val resumePath = playbackResumePath
            val resumeActive = playbackResumeActive
            setPlaybackPaths(sourceTrackPaths())
            playbackResumePath = resumePath
            playbackResumeActive = resumeActive
        }
        val sequence = (playbackPaths ?: emptyList()).filter { path -> tracks.any { it.path == path } }
        val anchor = playbackAnchorIndex(sequence)
        if (anchor < 0) {
            playTrack(0)
            return
        }
        fun playAt(position: Int) {
            val path = sequence[position]
            val index = tracks.indexOfFirst { it.path == path }
            if (index >= 0) playTrack(index) else playTrack(0)
        }
        if (playbackResumeActive) {
            playbackResumeActive = false
            val position = if (direction < 0) anchor else anchor + 1
            if (position < sequence.size) {
                playAt(position)
                return
            }
            if (repeatMode == "all") {
                playAt(0)
                return
            }
            stopPlaybackAtQueueEnd()
            return
        }
        val position = anchor + direction
        if (position >= sequence.size) {
            if (repeatMode == "all") {
                playAt(0)
                return
            }
            stopPlaybackAtQueueEnd()
            return
        }
        if (position < 0) {
            if (repeatMode == "all") {
                playAt(sequence.size - 1)
                return
            }
            playAt(anchor)
            return
        }
        playAt(position)
    }

    fun previousTrack() {
        if (repeatMode == "one") {
            restartCurrentTrack()
            return
        }
        if (engine.currentPosition() > 3000 && currentIndex >= 0) {
            engine.seekTo(0)
            playbackPositionMs = 0
            recommendationSessionPosition = 0.0
            syncNotification()
            return
        }
        moveTrack(-1)
    }

    fun nextTrack() {
        if (repeatMode == "one") {
            restartCurrentTrack()
            return
        }
        moveTrack(1)
    }

    private fun handleTrackEnded() {
        val finished = currentTrack()
        recommender.finish(completed = true, skipped = false, duration = durationMs() / 1000.0)
        isPlaying = false
        wasPlaying = false
        playbackPositionMs = durationMs()
        playbackEnded = true
        if (repeatMode == "one") {
            if (currentIndex >= 0) playTrack(currentIndex)
            return
        }
        if (playNextPaths.isNotEmpty()) {
            moveTrack(1)
            return
        }
        val sequence = (playbackPaths ?: sourceTrackPaths()).filter { path -> tracks.any { it.path == path } }
        val anchor = playbackAnchorIndex(sequence)
        if (anchor >= 0 && anchor < sequence.size - 1) {
            moveTrack(1)
            return
        }
        if (repeatMode == "all" && sequence.isNotEmpty()) {
            moveTrack(1)
            return
        }
        stopPlaybackAtQueueEnd()
    }

    private suspend fun handleTrackPlaybackError(track: Track, request: Int) {
        if (request != trackRequest || errorRequest == request) return
        errorRequest = request
        isPlaying = false
        wasPlaying = false
        isBuffering = false
        if (!connected) {
            showToast("HomeTunes is not connected right now")
            return
        }
        try {
            val found = syncLibraryAndMeta()
            if (request != trackRequest) return
            val stillAvailable = found.any { it.path.equals(track.path, ignoreCase = true) }
            val removed = reconcileLibraryScan(found, track.path)
            showToast(
                if (removed || !stillAvailable) "Song is no longer in your HomeTunes library"
                else client.explainStreamError(track.path),
            )
        } catch (_: Exception) {
            showToast("Could not check HomeTunes for this song")
        }
    }

    // ------------------------------------------------------------ volume / seek

    fun seekTo(positionMs: Long) {
        if (currentIndex < 0 || loadedTrackPath.isEmpty()) return
        val total = durationMs()
        val clamped = positionMs.coerceIn(0L, if (total > 0) total else positionMs.coerceAtLeast(0L))
        engine.seekTo(clamped)
        playbackPositionMs = clamped
        recommendationSessionPosition = clamped / 1000.0
        syncNotification()
    }

    fun seekToFraction(fraction: Float) {
        val total = durationMs()
        if (total <= 0) return
        seekTo((total * fraction.coerceIn(0f, 1f)).toLong())
    }

    /** Reads the phone's actual media volume so the bar follows the hardware keys. */
    fun refreshDeviceVolume() {
        val actual = runCatching { audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) }
            .getOrNull()
            ?.coerceIn(streamMin, streamMax)
            ?: return
        applyDeviceVolume(VolumeScale.percent(actual, streamMin, streamMax))
    }

    private fun applyDeviceVolume(percent: Int) {
        volume = percent
        muted = percent == 0
        if (percent > 0) lastAudibleVolume = percent
    }

    /** Sets the phone's real media volume; the bar snaps to the device's steps. */
    fun setVolume(value: Int) {
        val index = VolumeScale.index(value.coerceIn(0, 100), streamMin, streamMax)
        val ok = runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        }.isSuccess
        if (!ok) return
        applyDeviceVolume(VolumeScale.percent(index, streamMin, streamMax))
    }

    fun toggleMute() {
        setVolume(if (muted) lastAudibleVolume.coerceAtLeast(1) else 0)
        showToast(if (muted) "Muted" else "Unmuted", 1400)
    }

    // ------------------------------------------------------------ queue operations

    fun queuePlayNext(track: Track) {
        val index = tracks.indexOfFirst { it.path == track.path }
        if (index < 0) return
        if (index == currentIndex) {
            showToast("That song is already playing", 1400)
            return
        }
        if (currentIndex < 0 || loadedTrackPath.isEmpty()) {
            showPlayer()
            playTrack(index)
            return
        }
        playNextPaths = listOf(track.path) + playNextPaths.filter { it != track.path }
        showToast("Playing next: ${track.displayTitle}", 1400)
    }

    fun removeFromQueue(path: String) {
        val fromQueueView = homeView == "queue"
        playNextPaths = playNextPaths.filter { it != path }
        if (playbackResumePath == path) playbackResumePath = ""
        if (fromQueueView) {
            val sequence = playbackPaths?.takeIf { it.isNotEmpty() } ?: tracks.map { it.path }
            playbackPaths = sequence.filter { it != path }
        }
        showToast("Removed from queue", 1400)
    }

    fun playFromRow(track: Track) {
        val index = tracks.indexOfFirst { it.path == track.path }
        if (index < 0) return
        val queueRow = homeView == "queue"
        val playlist = if (homeView == "playlist") playlists.firstOrNull { it.id == selectedPlaylistId } else null
        if (!queueRow) {
            playbackSource = when {
                playlist != null -> PlaybackSource("playlist", playlist.id)
                homeView == "favorites" -> PlaybackSource("favorites")
                homeView == "recommendations" -> PlaybackSource("recommendations")
                else -> PlaybackSource("all")
            }
        }
        val queuedOneOff = queueRow && playNextPaths.contains(track.path)
        if (queueRow) playNextPaths = playNextPaths.filter { it != track.path }
        val paths = if (homeView == "recommendations") queueTracks().map { it.path } else sourceTrackPaths()
        if (!queueRow || playbackPaths.isNullOrEmpty()) setPlaybackPaths(paths, track.path)
        playTrack(index, autoplay = true, oneOff = queuedOneOff)
    }

    fun playRecommendedTrack(path: String) {
        val index = tracks.indexOfFirst { it.path == path }
        if (index < 0) return
        playbackSource = PlaybackSource("recommendations")
        setPlaybackPaths(recommender.recommend(currentIndex).take(10), path)
        playTrack(index)
    }

    private fun upcomingQueuePaths(): List<String> {
        val current = currentTrack() ?: return emptyList()
        val known = tracks.map { it.path }.toSet()
        val sequence = (playbackPaths?.takeIf { it.isNotEmpty() } ?: tracks.map { it.path }).filter { known.contains(it) }
        val anchor = playbackAnchorIndex(sequence)
        var upcoming = if (anchor >= 0) sequence.drop(anchor + 1) else sequence
        if (repeatMode == "all" && anchor > 0) upcoming = upcoming + sequence.take(anchor)
        val queued = playNextPaths.filter { it != current.path && known.contains(it) }
        return (queued + upcoming).distinct().filter { it != current.path }
    }

    fun recommendedTracks(limit: Int = 10): List<Track> {
        if (tracks.isEmpty()) return emptyList()
        dataRevision
        return recommender.recommend(currentIndex).take(limit).mapNotNull { trackForPath(it) }
    }

    fun recommendationCountLabel(): String {
        return when {
            tracks.isEmpty() -> "Connect HomeTunes to load your library"
            else -> "Picked from your library"
        }
    }

    fun queueTracks(): List<Track> {
        val list: List<Track> = when (homeView) {
            "queue" -> {
                val currentPath = currentTrack()?.path
                val known = tracks.map { it.path }.toSet()
                val queued = playNextPaths.filter { it != currentPath && known.contains(it) }
                val sequence = (playbackPaths?.takeIf { it.isNotEmpty() } ?: tracks.map { it.path }).filter { known.contains(it) }
                val anchor = playbackAnchorIndex(sequence)
                val upcoming = if (anchor >= 0) sequence.drop(anchor + 1) else emptyList()
                val ordered = listOfNotNull(currentPath) + queued + upcoming
                ordered.distinct().mapNotNull { trackForPath(it) }
            }
            "playlist" -> {
                val playlist = playlists.firstOrNull { it.id == selectedPlaylistId }
                applySortOrder((playlist?.tracks ?: emptyList()).mapNotNull { trackForPath(it) })
            }
            "favorites" -> applySortOrder(tracks.filter { favorites.contains(it.path) })
            "recommendations" -> recommendedTracks(Int.MAX_VALUE)
            "search" -> searchResults
            else -> applySortOrder(tracks)
        }
        return list
    }

    fun queueEmptyMessage(): String {
        return when {
            homeView == "queue" -> "Nothing in the queue. Swipe left on a song to add it to the queue."
            homeView == "search" && searchQuery.isBlank() -> "Search by song, artist, album, or genre"
            homeView == "search" && searchIndexing -> "Checking song details\u2026"
            homeView == "search" && Search.parse(searchQuery).isNotEmpty() -> "No matching songs"
            homeView == "favorites" -> "Your favorite songs will appear here"
            homeView == "recommendations" -> "Play and favorite songs to personalize your recommendations."
            tracks.isEmpty() -> "No songs on HomeTunes yet"
            homeView == "playlist" -> "This playlist is empty. Add songs from All Songs."
            else -> "No songs on HomeTunes yet"
        }
    }

    fun upcomingCount(): Int = upcomingQueuePaths().size

    fun isQueuedNext(path: String): Boolean = playNextPaths.contains(path)

    fun canReorderTrack(track: Track): Boolean {
        val inQueue = homeView == "queue" && track.path != currentTrack()?.path
        val inLibrary = (homeView == "all" || homeView == "playlist") && !queueReturnToPlayer && !shuffle && sortMode == "manual"
        return inQueue || inLibrary
    }

    fun canRemoveTrack(track: Track): Boolean {
        val queueView = homeView == "queue"
        val currentPath = currentTrack()?.path
        return playNextPaths.contains(track.path) || homeView == "playlist" ||
            (queueView && track.path != currentPath)
    }

    fun canRemoveFromQueue(track: Track): Boolean {
        val currentPath = currentTrack()?.path
        if (homeView == "queue") return track.path != currentPath
        return playNextPaths.contains(track.path)
    }

    fun reorderTrackUp(track: Track) {
        moveTrackInList(track, -1)
    }

    fun reorderTrackDown(track: Track) {
        moveTrackInList(track, 1)
    }

    private fun moveTrackInList(track: Track, direction: Int) {
        if (homeView == "queue") {
            val visible = queueTracks().map { it.path }
            val from = visible.indexOf(track.path)
            val to = from + direction
            if (from < 0 || to !in visible.indices) return
            val reordered = visible.toMutableList()
            val moved = reordered.removeAt(from)
            reordered.add(to, moved)
            val currentPath = currentTrack()?.path
            val sequence = (playbackPaths?.takeIf { it.isNotEmpty() } ?: tracks.map { it.path })
                .filter { path -> tracks.any { it.path == path } }
            val anchor = playbackAnchorIndex(sequence)
            playbackPaths = if (anchor >= 0) {
                (sequence.take(anchor + 1) + reordered.filter { it != currentPath }).distinct()
            } else reordered.distinct()
            playNextPaths = emptyList()
            return
        }
        if (homeView == "playlist") {
            val target = playlists.firstOrNull { it.id == selectedPlaylistId } ?: return
            val visible = applySortOrder(target.tracks.mapNotNull { trackForPath(it) }).map { it.path }
            val from = visible.indexOf(track.path)
            val to = from + direction
            if (from < 0 || to !in visible.indices) return
            val reordered = visible.toMutableList()
            val moved = reordered.removeAt(from)
            reordered.add(to, moved)
            val updated = target.copy(tracks = reordered)
            playlists = playlists.map { if (it.id == target.id) updated else it }
            savePlaylistsToStore()
            if (playbackSource?.type == "playlist" && playbackSource?.id == target.id) {
                val resumePath = playbackResumePath
                val resumeActive = playbackResumeActive
                setPlaybackPaths(updated.tracks)
                playbackResumePath = resumePath
                playbackResumeActive = resumeActive
            }
            showToast("Moved in ${target.name}", 1200)
            bumpData()
            return
        }
        if (homeView == "all") {
            val from = tracks.indexOfFirst { it.path == track.path }
            val to = from + direction
            if (from < 0 || to !in tracks.indices) return
            val mutable = tracks.toMutableList()
            val moved = mutable.removeAt(from)
            mutable.add(to, moved)
            val current = currentIndex
            currentIndex = when {
                current == from -> to
                from < current && to >= current -> current - 1
                from > current && to <= current -> current + 1
                else -> current
            }
            tracks = mutable
            store.saveOrder(mutable.map { it.path })
            bumpData()
        }
    }

    // ------------------------------------------------------------ playlists

    fun openCreatePlaylist() {
        createPlaylistName = ""
        createPlaylistOpen = true
    }

    fun closeCreatePlaylist() {
        createPlaylistOpen = false
        createPlaylistName = ""
    }

    fun setCreatePlaylistName(value: String) {
        createPlaylistName = value.take(40)
    }

    fun createPlaylist() {
        val name = createPlaylistName.trim()
        if (name.isEmpty()) return
        val id = UUID.randomUUID().toString()
        val playlist = Playlist(
            id = id,
            name = name,
            tracks = emptyList(),
            cover = PlaylistCovers.defaultKey(Playlist(id, name, emptyList())),
        )
        playlists = playlists + playlist
        savePlaylistsToStore()
        bumpData()
        closeCreatePlaylist()
        showHome("playlist", id)
    }

    fun currentMenuPlaylist(): Playlist? {
        if (homeView != "playlist") return null
        return playlists.firstOrNull { it.id == (playlistMenu.playlistId ?: selectedPlaylistId) }
    }

    fun openPlaylistMenu() {
        val playlist = playlists.firstOrNull { it.id == selectedPlaylistId } ?: return
        playlistMenu = PlaylistMenuState(
            visible = true,
            playlistId = playlist.id,
            name = playlist.name,
            cover = PlaylistCovers.key(playlist),
        )
    }

    fun closePlaylistMenu() {
        playlistMenu = playlistMenu.copy(visible = false)
    }

    fun setPlaylistMenuName(value: String) {
        playlistMenu = playlistMenu.copy(name = value.take(40))
    }

    fun renameCurrentPlaylist() {
        val playlistId = playlistMenu.playlistId ?: return
        val playlist = playlists.firstOrNull { it.id == playlistId } ?: return
        val name = playlistMenu.name.trim()
        if (name.isEmpty()) {
            showToast("Playlist name cannot be empty", 1700)
            return
        }
        if (name == playlist.name) {
            closePlaylistMenu()
            return
        }
        playlists = playlists.map { if (it.id == playlistId) it.copy(name = name) else it }
        savePlaylistsToStore()
        bumpData()
        closePlaylistMenu()
        showToast("Renamed to $name", 1700)
    }

    fun setPlaylistCover(cover: String) {
        val playlistId = playlistMenu.playlistId ?: selectedPlaylistId ?: return
        val playlist = playlists.firstOrNull { it.id == playlistId } ?: return
        if (!PlaylistCovers.keys.contains(cover)) return
        if (PlaylistCovers.key(playlist) == cover) return
        playlists = playlists.map { if (it.id == playlistId) it.copy(cover = cover) else it }
        playlistMenu = playlistMenu.copy(cover = cover)
        savePlaylistsToStore()
        bumpData()
        showToast("Cover updated", 1500)
    }

    fun requestDeleteCurrentPlaylist() {
        val playlistId = playlistMenu.playlistId ?: selectedPlaylistId ?: return
        val playlist = playlists.firstOrNull { it.id == playlistId } ?: return
        closePlaylistMenu()
        confirmDialog = ConfirmDialogState(
            visible = true,
            title = "Remove playlist?",
            message = "Remove \u201c${playlist.name}\u201d? The song files will stay in your library.",
            confirmLabel = "Remove",
            action = ConfirmAction.DELETE_PLAYLIST,
            playlistId = playlist.id,
        )
    }

    private fun performDeletePlaylist(playlistId: String) {
        val playlist = playlists.firstOrNull { it.id == playlistId } ?: return
        if (playbackSource?.type == "playlist" && playbackSource?.id == playlist.id) {
            playbackSource = PlaybackSource("all")
            playbackPaths = null
            playbackResumePath = ""
            playbackResumeActive = false
            store.savePlaybackSource(playbackSource)
        }
        playlists = playlists.filter { it.id != playlistId }
        savePlaylistsToStore()
        bumpData()
        if (homeView == "playlist" && selectedPlaylistId == playlist.id) showHome() else {
            // remain on current screen
        }
        showToast("Removed ${playlist.name}")
    }

    fun addTrackToPlaylist(path: String, promoteAdded: Boolean = false) {
        if (playlists.isEmpty()) {
            showToast("Create a playlist first")
            return
        }
        val initial = playlists.filter { it.tracks.contains(path) }.map { it.id }.toSet()
        addPlaylistDialog = AddPlaylistDialogState(
            visible = true,
            trackPath = path,
            promote = promoteAdded,
            selected = initial,
            initialMembership = initial,
        )
    }

    fun closeAddPlaylistDialog() {
        addPlaylistDialog = addPlaylistDialog.copy(visible = false)
    }

    fun togglePlaylistChoice(playlistId: String) {
        val state = addPlaylistDialog
        val selected = if (state.selected.contains(playlistId)) state.selected - playlistId else state.selected + playlistId
        addPlaylistDialog = state.copy(selected = selected)
    }

    fun confirmAddToPlaylist() {
        val state = addPlaylistDialog
        val path = state.trackPath
        if (path.isEmpty()) {
            closeAddPlaylistDialog()
            return
        }
        val addedNames = ArrayList<String>()
        val addedIds = ArrayList<String>()
        val removedNames = ArrayList<String>()
        var nextPlaylists = playlists.map { playlist ->
            val contains = playlist.tracks.contains(path)
            val shouldContain = state.selected.contains(playlist.id)
            when {
                shouldContain && !contains -> {
                    addedNames.add(playlist.name)
                    addedIds.add(playlist.id)
                    playlist.copy(tracks = playlist.tracks + path)
                }
                !shouldContain && contains -> {
                    removedNames.add(playlist.name)
                    playlist.copy(tracks = playlist.tracks.filter { it != path })
                }
                else -> playlist
            }
        }
        val activePlaylist = if (playbackSource?.type == "playlist") {
            nextPlaylists.firstOrNull { it.id == playbackSource?.id }
        } else null
        if (playlistChanged(nextPlaylists)) {
            playlists = nextPlaylists
            activePlaylist?.let { syncPlaybackQueueFromPlaylist(it) }
            if (state.promote && addedIds.isNotEmpty()) {
                val addedSet = addedIds.toSet()
                nextPlaylists = nextPlaylists.filter { addedSet.contains(it.id) } + nextPlaylists.filter { !addedSet.contains(it.id) }
                playlists = nextPlaylists
            }
            savePlaylistsToStore()
            bumpData()
        }
        closeAddPlaylistDialog()
        when {
            addedNames.isNotEmpty() && removedNames.isNotEmpty() ->
                showToast("Updated playlists: added ${addedNames.size}, removed ${removedNames.size}")
            addedNames.isNotEmpty() ->
                showToast(if (addedNames.size == 1) "Added to ${addedNames[0]}" else "Added to ${addedNames.size} playlists")
            removedNames.isNotEmpty() ->
                showToast(if (removedNames.size == 1) "Removed from ${removedNames[0]}" else "Removed from ${removedNames.size} playlists")
        }
    }

    private fun playlistChanged(next: List<Playlist>): Boolean {
        if (next.size != playlists.size) return true
        for (i in next.indices) if (next[i] != playlists[i]) return true
        return false
    }

    fun removeTrackFromPlaylist(path: String) {
        val playlistId = selectedPlaylistId ?: return
        val playlist = playlists.firstOrNull { it.id == playlistId } ?: return
        if (!playlist.tracks.contains(path)) return
        val updated = playlist.copy(tracks = playlist.tracks.filter { it != path })
        playlists = playlists.map { if (it.id == playlistId) updated else it }
        if (playbackSource?.type == "playlist" && playbackSource?.id == playlist.id) {
            syncPlaybackQueueFromPlaylist(updated)
        }
        savePlaylistsToStore()
        bumpData()
        showToast("Removed from ${playlist.name}")
    }

    // ------------------------------------------------------------ navigation

    fun showHome(view: String = "home", playlistId: String? = null, returnToPlayer: Boolean = false) {
        homeView = view
        selectedPlaylistId = playlistId
        queueReturnToPlayer = returnToPlayer
        playerOpen = false
        closePlaylistMenu()
        closeCreatePlaylist()
        if (view != "search") {
            searchJob?.cancel()
            searchQuery = ""
            searchResults = emptyList()
            searchIndexing = false
        }
        if (view == "playlist" || view == "favorites" || view == "all") {
            // Visible list recomputes from state; nothing else to schedule.
        }
    }

    fun showPlayer() {
        closePlaylistMenu()
        if (!playerOpen) {
            if (homeView != "queue") {
                playerReturnView = homeView
                playerReturnPlaylistId = selectedPlaylistId
                playerReturnToPlayer = queueReturnToPlayer
                playerReturnSearch = searchQuery
            }
            playerOpen = true
        }
    }

    fun openQueue() {
        showHome("queue", null, true)
    }

    fun returnToPlayerEntry() {
        if (playerReturnView == "playlist" && playlists.none { it.id == playerReturnPlaylistId }) {
            showHome()
            return
        }
        val restoreSearch = playerReturnSearch
        showHome(playerReturnView, playerReturnPlaylistId, playerReturnToPlayer)
        if (playerReturnView == "search") {
            searchQuery = restoreSearch
            runSearch(restoreSearch)
        }
    }

    fun homeBack() {
        when {
            homeView == "search" -> showHome(searchReturnView, searchReturnPlaylistId, false)
            queueReturnToPlayer -> showPlayer()
            else -> showHome()
        }
    }

    fun viewTitle(): String {
        return when (homeView) {
            "playlist" -> playlists.firstOrNull { it.id == selectedPlaylistId }?.name ?: "Playlist"
            "favorites" -> "Favorites"
            "recommendations" -> "Made for You"
            "settings" -> "Settings"
            "search" -> "Search"
            "queue" -> "Queue"
            "all" -> "All Songs"
            else -> "Home"
        }
    }

    fun showSortToolbar(): Boolean = !queueReturnToPlayer && (homeView == "all" || homeView == "playlist" || homeView == "favorites")

    fun canManagePlaylist(): Boolean = homeView == "playlist" && playlists.any { it.id == selectedPlaylistId } && !queueReturnToPlayer

    fun openSearch() {
        if (homeView == "search") return
        searchReturnView = homeView
        searchReturnPlaylistId = selectedPlaylistId
        showHome("search")
    }

    fun setSearchQuery(value: String) {
        searchQuery = value
        searchJob?.cancel()
        if (Search.parse(value).isEmpty()) {
            searchResults = emptyList()
            searchIndexing = false
            return
        }
        searchJob = scope.launch {
            delay(90)
            runSearch(value)
        }
    }

    private fun runSearch(value: String) {
        val clauses = Search.parse(value)
        if (clauses.isEmpty()) {
            searchResults = emptyList()
            searchIndexing = false
            return
        }
        val source = tracks
        val scored = source.mapIndexedNotNull { position, track ->
            val score = Search.scoreTrack(track, clauses)
            if (score.isFinite()) Triple(track, position, score) else null
        }.sortedWith(compareBy<Triple<Track, Int, Double>> { it.third }.thenBy { it.second })
        searchResults = scored.map { it.first }
        searchIndexing = false
    }

    // ------------------------------------------------------------ dialogs / confirm

    fun cancelConfirm() {
        confirmDialog = confirmDialog.copy(visible = false)
    }

    fun confirmDialogAction() {
        val state = confirmDialog
        confirmDialog = state.copy(visible = false)
        when (state.action) {
            ConfirmAction.DELETE_PLAYLIST -> state.playlistId?.let { performDeletePlaylist(it) }
            ConfirmAction.UNPAIR -> launchUnpair()
            ConfirmAction.SIGN_OUT_TAILSCALE -> signOutTailscale()
            ConfirmAction.NONE -> Unit
        }
    }

    /** Returns true when Back was consumed by an overlay, the player or a sub-page. */
    fun handleBack(): Boolean {
        if (updateSheetOpen) {
            closeUpdateSheet()
            return true
        }
        if (pairing.visible) {
            if (pairing.allowBack) closePairing()
            return true
        }
        if (confirmDialog.visible) {
            cancelConfirm()
            return true
        }
        if (addPlaylistDialog.visible) {
            closeAddPlaylistDialog()
            return true
        }
        if (createPlaylistOpen) {
            closeCreatePlaylist()
            return true
        }
        if (playlistMenu.visible) {
            closePlaylistMenu()
            return true
        }
        if (playerOpen) {
            returnToPlayerEntry()
            return true
        }
        if (homeView == "search") {
            showHome(searchReturnView, searchReturnPlaylistId, false)
            return true
        }
        if (homeView != "home") {
            if (homeView == "queue" && queueReturnToPlayer) showPlayer() else showHome()
            return true
        }
        return false
    }

    // ------------------------------------------------------------ updates

    private fun initUpdates() {
        val cached = updates.cachedRelease()
        if (cached != null && HomeTunesCore.isNewer(cached.version, updates.currentVersion)) {
            updateRelease = cached
            updateChecked = true
        }
        if (updates.isAutoCheckEnabled()) {
            scope.launch {
                delay(1400)
                checkUpdates(auto = true)
            }
        }
    }

    fun isUpdateNewer(): Boolean {
        val release = updateRelease ?: return false
        return HomeTunesCore.isNewer(release.version, updates.currentVersion)
    }

    fun updateBarVisible(): Boolean {
        if (!isUpdateNewer()) return false
        val release = updateRelease ?: return false
        return !updates.isDismissed(release.version)
    }

    fun updateBarNote(): String {
        val release = updateRelease ?: return ""
        return if (release.apkUrl.isNotEmpty()) "MyMusic ${release.version} \u00b7 tap to install"
        else "MyMusic ${release.version} \u00b7 tap for details"
    }

    fun updateStatusText(): String {
        val base = "Version ${updates.currentVersion}"
        if (checkingUpdate) return "Checking for updates\u2026"
        val release = updateRelease
        if (release != null && HomeTunesCore.isNewer(release.version, updates.currentVersion)) {
            return "$base \u00b7 ${release.version} available"
        }
        val error = updateError
        if (error != null) return "$base \u00b7 $error"
        return if (updateChecked) "$base \u00b7 up to date" else base
    }

    fun settingsUpdateActionLabel(): String = if (isUpdateNewer()) "Update" else "Check"

    fun settingsUpdateActionEnabled(): Boolean = !checkingUpdate

    fun settingsUpdateAction() {
        if (isUpdateNewer()) openUpdateSheet() else checkUpdates(auto = false)
    }

    fun setAutoUpdate(enabled: Boolean) {
        autoUpdateEnabled = enabled
        updates.setAutoCheckEnabled(enabled)
        showToast(if (enabled) "Update checks on." else "Update checks off.", 2000)
        if (enabled) scope.launch { checkUpdates(auto = true) }
    }

    fun checkUpdates(auto: Boolean = false) {
        if (checkingUpdate) return
        if (auto && !updates.isAutoCheckEnabled()) return
        checkingUpdate = true
        scope.launch {
            try {
                val result = updates.checkForUpdates(force = !auto)
                updateChecked = true
                updateRelease = result.release
                updateError = if (result.ok) null else result.error
            } catch (_: Exception) {
                updateChecked = true
                updateError = "could not check"
            } finally {
                checkingUpdate = false
            }
            if (auto) return@launch
            if (isUpdateNewer()) {
                openUpdateSheet()
                return@launch
            }
            val error = updateError
            showToast(error ?: "MyMusic is up to date.", if (error != null) 3200 else 2000)
        }
    }

    fun dismissUpdate() {
        val release = updateRelease ?: return
        updates.dismiss(release.version)
        dismissedVersion = store.dismissedVersion()
    }

    fun openUpdateSheet() {
        if (updateRelease == null || updateSheetOpen) return
        updateSheetOpen = true
        updateProgress = null
        updateProgressText = null
        updateNote = null
    }

    fun closeUpdateSheet() {
        if (!updateSheetOpen) return
        updateSheetOpen = false
        if (!installingUpdate) {
            updateProgress = null
            updateProgressText = null
            updateNote = null
        }
    }

    fun updateSheetVersionLabel(): String = "MyMusic ${updateRelease?.version.orEmpty()}"

    fun updateSheetMeta(): String {
        val release = updateRelease ?: return ""
        val bits = ArrayList<String>()
        val published = release.publishedAt.take(10)
        if (published.isNotEmpty()) bits.add(published)
        bits.add("you have ${updates.currentVersion}")
        return bits.joinToString(" \u00b7 ")
    }

    fun installUpdate() {
        if (installingUpdate) return
        val release = updateRelease ?: return
        installingUpdate = true
        updateProgress = 0
        updateProgressText = "Downloading\u2026 0%"
        updateNote = null
        scope.launch {
            val outcome: InstallOutcome = try {
                UpdateInstaller.install(app, release) { percent ->
                    scope.launch(Dispatchers.Main.immediate) {
                        updateProgress = percent
                        updateProgressText = if (percent >= 100) "Opening the installer\u2026" else "Downloading\u2026 $percent%"
                    }
                }
            } catch (error: Exception) {
                InstallOutcome(false, "native", error.message ?: "Could not start the update.")
            }
            val message: String? = when {
                outcome.mode == "permission" || outcome.mode == "blocked" || outcome.mode == "none" || outcome.mode == "unavailable" -> {
                    updateProgress = null
                    updateProgressText = null
                    updateNote = outcome.error
                    outcome.error
                }
                outcome.mode == "native" && outcome.started -> {
                    updateProgress = 100
                    updateProgressText = "Opening the installer\u2026"
                    null
                }
                else -> {
                    val text = outcome.error ?: "Could not start the update."
                    updateProgress = null
                    updateProgressText = null
                    updateNote = text
                    text
                }
            }
            installingUpdate = false
            if (message != null) {
                showToast(message, if (outcome.mode == "permission" || outcome.mode == "blocked") 8000 else 5200)
            } else {
                showToast("Downloaded. Confirm the install prompt.", 4200)
            }
        }
    }

    // ------------------------------------------------------------ artwork / route changes

    private fun clearCovers() {
        artworkGeneration++
        covers.clear()
        coverBitmaps.clear()
        coverAttempted.clear()
    }

    private fun handleMediaRouteChange() {
        clearCovers()
        val track = currentTrack() ?: run {
            syncNotification()
            return
        }
        loadCover(track)
        syncNotification()
        if (currentIndex < 0 || loadedTrackPath != track.path) return
        val request = trackRequest
        val generation = artworkGeneration
        val position = engine.currentPosition()
        val shouldPlay = engine.isPlaying() || engine.playWhenReady()
        scope.launch {
            val streamUrl = try {
                client.getStreamUrl(track.path)
            } catch (_: Exception) {
                return@launch
            }
            if (generation != artworkGeneration || request != trackRequest) return@launch
            if (currentIndex < 0 || currentTrack()?.path != track.path || loadedTrackPath != track.path) return@launch
            if (streamUrl == engine.currentUrl) return@launch
            val pending = pendingResume
            val pendingTime = if (pending != null && pending.path.equals(track.path, ignoreCase = true)) pending.time else position / 1000.0
            pendingResume = PendingResume(track.path, pendingTime)
            val resumeMs = (pendingTime * 1000.0).toLong().coerceAtLeast(0L)
            engine.load(streamUrl, resumeMs, shouldPlay)
            playbackPositionMs = resumeMs
            if (shouldPlay) {
                isPlaying = engine.isPlaying()
                wasPlaying = isPlaying
            }
            syncNotification()
        }
    }

    fun loadCover(track: Track) {
        if (!track.hasCover) {
            if (covers.containsKey(track.path)) covers.remove(track.path)
            return
        }
        if (coverBitmaps.containsKey(track.path) || coverAttempted.contains(track.path)) return
        val generation = artworkGeneration
        val url = client.coverUrlForRoute(tailscale.route(connection?.serverUrl), track.id) ?: return
        coverAttempted.add(track.path)
        scope.launch {
            val bytes = client.fetchCover(url)
            if (generation != artworkGeneration) return@launch
            if (bytes == null) {
                // Allow a later row composition to retry a failed or timed-out fetch.
                coverAttempted.remove(track.path)
                return@launch
            }
            val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            if (bitmap == null) {
                coverAttempted.remove(track.path)
                return@launch
            }
            coverBitmaps[track.path] = bitmap
            covers[track.path] = bitmap.asImageBitmap()
            syncNotification()
        }
    }

    // ------------------------------------------------------------ playback notification

    private fun syncNotification() {
        val track = currentTrack()
        val keepAlive = tailscale.enabled
        if (track == null && !keepAlive) {
            PlaybackService.sync(app, null)
            return
        }
        val loaded = track != null && loadedTrackPath == track.path
        val duration = if (loaded && engine.duration() > 0) engine.duration()
        else track?.let { if (it.durationMs > 0) it.durationMs else (it.duration * 1000).toLong() } ?: 0L
        val position = if (loaded) engine.currentPosition() else 0L
        val playing = loaded && engine.isPlaying()
        val active = track != null || keepAlive
        PlaybackService.sync(
            app,
            PlaybackService.NotificationState(
                active = active,
                title = track?.displayTitle ?: "",
                artist = track?.artist ?: "",
                album = track?.album ?: "",
                playing = playing,
                durationMs = duration.coerceAtLeast(0L),
                positionMs = position.coerceAtLeast(0L),
                artwork = track?.let { coverBitmaps[it.path] },
            ),
        )
    }

    // ------------------------------------------------------------ lifecycle

    fun onAppForeground() {
        tailscale.refreshStatus()
        tailscaleRevision++
        syncNotification()
    }

    override fun onCleared() {
        savePlaybackPosition(true)
        recommender.flush()
        PlaybackCommandRouter.onToggle = null
        PlaybackCommandRouter.onPlay = null
        PlaybackCommandRouter.onPause = null
        PlaybackCommandRouter.onNext = null
        PlaybackCommandRouter.onPrevious = null
        PlaybackCommandRouter.onSeek = null
        engine.onPlaybackState = null
        engine.onEnded = null
        engine.onError = null
        super.onCleared()
    }
}
