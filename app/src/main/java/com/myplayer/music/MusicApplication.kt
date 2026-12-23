package com.myplayer.music

import android.app.Application
import com.myplayer.music.core.Recommender
import com.myplayer.music.data.Connection
import com.myplayer.music.data.HomeTunesClient
import com.myplayer.music.data.Playlist
import com.myplayer.music.data.Store
import com.myplayer.music.data.Track
import com.myplayer.music.data.UpdateRepository
import com.myplayer.music.playback.PlaybackEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/** Events published by the connection / Tailscale layer to the UI. */
class AppEvents {
    data class RouteChange(val previousBase: String, val base: String, val relay: Boolean)

    private val _statusChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    val statusChanged = _statusChanged.asSharedFlow()

    private val _tailscaleChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    val tailscaleChanged = _tailscaleChanged.asSharedFlow()

    private val _routeChanged = MutableSharedFlow<RouteChange>(extraBufferCapacity = 16)
    val routeChanged = _routeChanged.asSharedFlow()

    private val _pairingLoginNeeded = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val pairingLoginNeeded = _pairingLoginNeeded.asSharedFlow()

    fun statusChanged() { _statusChanged.tryEmit(Unit) }
    fun tailscaleChanged() { _tailscaleChanged.tryEmit(Unit) }
    fun routeChanged(change: RouteChange) { _routeChanged.tryEmit(change) }
    fun pairingLoginNeeded() { _pairingLoginNeeded.tryEmit(Unit) }
}

/**
 * Process-wide owner of the player, HomeTunes connection, Tailscale node and
 * update repository so they survive Activity recreation and stay in sync with
 * the foreground playback service.
 */
class MusicApplication : Application() {
    lateinit var appScope: CoroutineScope
        private set
    lateinit var store: Store
        private set
    lateinit var client: HomeTunesClient
        private set
    lateinit var tailscale: TailscaleCoordinator
        private set
    lateinit var engine: PlaybackEngine
        private set
    lateinit var updates: UpdateRepository
        private set
    lateinit var recommender: Recommender
        private set
    val events = AppEvents()

    /** Set by the ViewModel so the recommender reads the live library. */
    var tracksProvider: () -> List<Track> = { emptyList() }
    var favoritesProvider: () -> Set<String> = { emptySet() }
    var playlistsProvider: () -> List<Playlist> = { emptyList() }

    override fun onCreate() {
        super.onCreate()
        appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        store = Store(this)
        tailscale = TailscaleCoordinator(this, store, appScope)
        client = HomeTunesClient(tailscale)
        engine = PlaybackEngine(this)
        updates = UpdateRepository(this, store)
        recommender = Recommender(
            getTracks = { tracksProvider() },
            getFavorites = { favoritesProvider() },
            getPlaylists = { playlistsProvider() },
            storage = store,
        )

        tailscale.getServerUrl = { store.readConnection()?.serverUrl }
        tailscale.onStatusApplied = { events.statusChanged() }
        tailscale.onTailscaleChanged = { events.tailscaleChanged() }
        tailscale.onEffectiveRouteChanged = { previous, base, relay ->
            events.routeChanged(AppEvents.RouteChange(previous, base, relay))
        }
        client.getConnection = { store.readConnection() }
        client.onPairingLoginNeeded = { events.pairingLoginNeeded() }
        tailscale.init()
        appScope.launch { }
    }

    fun connection(): Connection? = store.readConnection()
}
