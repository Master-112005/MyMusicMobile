package com.myplayer.music.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.myplayer.music.MainActivity
import com.myplayer.music.R

/** Callbacks the playback service forwards to the app's playback coordinator. */
object PlaybackCommandRouter {
    var onToggle: (() -> Unit)? = null
    var onPlay: (() -> Unit)? = null
    var onPause: (() -> Unit)? = null
    var onNext: (() -> Unit)? = null
    var onPrevious: (() -> Unit)? = null
    var onSeek: ((Long) -> Unit)? = null
}

/**
 * Foreground playback service with a platform MediaSession and a MediaStyle
 * notification. The service owns the notification / lock-screen transport
 * controls; audio itself lives in the process-wide [PlaybackEngine].
 */
class PlaybackService : Service() {
    data class NotificationState(
        val active: Boolean,
        val title: String,
        val artist: String,
        val album: String,
        val playing: Boolean,
        val durationMs: Long,
        val positionMs: Long,
        val artwork: Bitmap? = null,
    )

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannel()
        session = MediaSession(this, "MyMusic").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    PlaybackCommandRouter.onPlay?.invoke()
                }

                override fun onPause() {
                    PlaybackCommandRouter.onPause?.invoke()
                }

                override fun onSkipToNext() {
                    PlaybackCommandRouter.onNext?.invoke()
                }

                override fun onSkipToPrevious() {
                    PlaybackCommandRouter.onPrevious?.invoke()
                }

                override fun onSeekTo(pos: Long) {
                    PlaybackCommandRouter.onSeek?.invoke(pos)
                }

                override fun onStop() {
                    PlaybackCommandRouter.onPause?.invoke()
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW -> {
                if (state?.active == true) {
                    startForeground(NOTIFICATION_ID, buildNotification())
                } else {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            ACTION_HIDE -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_TOGGLE -> PlaybackCommandRouter.onToggle?.invoke()
            ACTION_PLAY -> PlaybackCommandRouter.onPlay?.invoke()
            ACTION_PAUSE -> PlaybackCommandRouter.onPause?.invoke()
            ACTION_NEXT -> PlaybackCommandRouter.onNext?.invoke()
            ACTION_PREVIOUS -> PlaybackCommandRouter.onPrevious?.invoke()
            else -> {
                if (state?.active == true) {
                    startForeground(NOTIFICATION_ID, buildNotification())
                } else {
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (instance === this) instance = null
        session?.isActive = false
        session?.release()
        session = null
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Playback",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Playback controls for MyMusic"
                setShowBadge(false)
            }
            manager?.createNotificationChannel(channel)
        }
    }

    private fun actionIntent(action: String): PendingIntent {
        val intent = Intent(this, PlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildNotification(): Notification {
        val current = state ?: return buildPlaceholder()
        val hasTrack = current.title.isNotBlank()
        val title = if (hasTrack) current.title else "MyMusic"
        val text = when {
            hasTrack && current.artist.isNotBlank() -> current.artist
            hasTrack -> current.album
            else -> "Built-in Tailscale is on"
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val prev = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            "Previous",
            actionIntent(ACTION_PREVIOUS),
        ).build()
        val toggle = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (current.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            ),
            if (current.playing) "Pause" else "Play",
            actionIntent(ACTION_TOGGLE),
        ).build()
        val next = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Next",
            actionIntent(ACTION_NEXT),
        ).build()

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_music)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(current.playing)
            .addAction(prev)
            .addAction(toggle)
            .addAction(next)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
        if (current.artwork != null) builder.setLargeIcon(current.artwork)
        return builder.build()
    }

    private fun buildPlaceholder(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_music)
            .setContentTitle("MyMusic")
            .setContentIntent(openIntent)
            .build()
    }

    private fun updateSession(current: NotificationState) {
        val mediaSession = session ?: return
        val hasTrack = current.title.isNotBlank()
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, if (hasTrack) current.title else "MyMusic")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, current.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, current.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, current.durationMs.coerceAtLeast(0L))
            .build()
        mediaSession.setMetadata(metadata)
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP
        val playbackState = PlaybackState.Builder()
            .setActions(actions)
            .setState(
                if (current.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                current.positionMs.coerceAtLeast(0L),
                if (current.playing) 1f else 0f,
            )
            .build()
        mediaSession.setPlaybackState(playbackState)
    }

    private fun refreshNotification() {
        val current = state
        if (current == null || !current.active) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        updateSession(current)
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification())
    }

    companion object {
        private const val CHANNEL_ID = "mymusic_playback"
        private const val NOTIFICATION_ID = 4201

        const val ACTION_SHOW = "com.myplayer.music.action.PLAYBACK_SHOW"
        const val ACTION_HIDE = "com.myplayer.music.action.PLAYBACK_HIDE"
        const val ACTION_TOGGLE = "com.myplayer.music.action.PLAYBACK_TOGGLE"
        const val ACTION_PLAY = "com.myplayer.music.action.PLAYBACK_PLAY"
        const val ACTION_PAUSE = "com.myplayer.music.action.PLAYBACK_PAUSE"
        const val ACTION_NEXT = "com.myplayer.music.action.PLAYBACK_NEXT"
        const val ACTION_PREVIOUS = "com.myplayer.music.action.PLAYBACK_PREVIOUS"

        @Volatile
        private var state: NotificationState? = null

        @Volatile
        private var instance: PlaybackService? = null

        /**
         * Publishes the latest playback state. Starts the foreground service
         * when needed, updates its notification in place when it is already
         * running, and removes it when playback is idle and keep-alive is off.
         */
        fun sync(context: Context, next: NotificationState?) {
            state = next
            val app = context.applicationContext
            val active = next?.active == true
            val running = instance
            if (!active) {
                if (running != null) {
                    running.refreshNotification()
                } else {
                    runCatching { app.stopService(Intent(app, PlaybackService::class.java)) }
                }
                return
            }
            if (running != null) {
                running.refreshNotification()
                return
            }
            runCatching {
                ContextCompat.startForegroundService(
                    app,
                    Intent(app, PlaybackService::class.java).setAction(ACTION_SHOW),
                )
            }
        }
    }
}
