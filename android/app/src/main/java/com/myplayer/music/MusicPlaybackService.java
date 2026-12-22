package com.myplayer.music;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.IBinder;

/**
 * Foreground media service for background playback and lock-screen controls.
 *
 * <p>The WebView owns the actual audio element, so this service mirrors its
 * state into a platform MediaSession + MediaStyle notification and forwards
 * play/pause/next/previous/seek commands back to the page. It stays in the
 * foreground while a track is loaded or while built-in Tailscale is enabled
 * ({@code keepAlive}), which keeps both audio and the tsnet node alive with
 * the screen off.
 */
public class MusicPlaybackService extends Service {

    public static final String ACTION_UPDATE = "com.myplayer.music.action.MEDIA_UPDATE";
    public static final String ACTION_STOP = "com.myplayer.music.action.MEDIA_STOP";
    public static final String ACTION_CONTROL = "com.myplayer.music.action.MEDIA_CONTROL";

    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_ARTIST = "artist";
    public static final String EXTRA_ALBUM = "album";
    public static final String EXTRA_PLAYING = "playing";
    public static final String EXTRA_KEEP_ALIVE = "keepAlive";
    public static final String EXTRA_DURATION_MS = "durationMs";
    public static final String EXTRA_POSITION_MS = "positionMs";
    public static final String EXTRA_CONTROL = "control";

    private static final String CHANNEL_ID = "mymusic_playback";
    private static final int NOTIFICATION_ID = 4242;
    private static final int REQUEST_PREVIOUS = 11;
    private static final int REQUEST_TOGGLE = 12;
    private static final int REQUEST_NEXT = 13;
    private static final int REQUEST_OPEN = 14;

    public interface CommandListener {
        void onCommand(String command, long positionMs);
    }

    private static volatile CommandListener commandListener;
    private static volatile MusicPlaybackService instance;

    static void setCommandListener(CommandListener listener) {
        commandListener = listener;
    }

    static void clearCommandListener(CommandListener listener) {
        if (commandListener == listener) commandListener = null;
    }

    /**
     * Applies an update to the running service without starting it again.
     * This matters while the app is in the background: starting a foreground
     * service from the background is restricted on Android 12+, but the
     * service that is already keeping playback alive can still be updated.
     */
    static boolean updateRunning(Intent intent) {
        MusicPlaybackService service = instance;
        if (service == null || service.destroyed) return false;
        service.mainHandler.post(() -> {
            if (!service.destroyed) service.applyUpdate(intent, false);
        });
        return true;
    }

    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private MediaSession mediaSession;
    private boolean playing;
    private boolean keepAlive;
    private boolean foregroundStarted;
    private boolean destroyed;
    private String title = "";
    private String artist = "";
    private String album = "";
    private long durationMs;
    private long positionMs;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        destroyed = false;
        createChannel();
        mediaSession = new MediaSession(this, "MyMusic");
        mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                emitCommand("play", 0);
            }

            @Override
            public void onPause() {
                emitCommand("pause", 0);
            }

            @Override
            public void onSkipToNext() {
                emitCommand("next", 0);
            }

            @Override
            public void onSkipToPrevious() {
                emitCommand("previous", 0);
            }

            @Override
            public void onSeekTo(long position) {
                emitCommand("seek", Math.max(0, position));
            }

            @Override
            public void onStop() {
                emitCommand("pause", 0);
            }
        });
        mediaSession.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopPlaybackService();
            return START_NOT_STICKY;
        }
        if (ACTION_CONTROL.equals(action)) {
            String control = intent.getStringExtra(EXTRA_CONTROL);
            if (control != null) emitCommand(control, 0);
            return START_NOT_STICKY;
        }
        if (ACTION_UPDATE.equals(action)) {
            applyUpdate(intent, true);
        }
        return START_NOT_STICKY;
    }

    private void applyUpdate(Intent intent, boolean startedBySystem) {
        title = safe(intent.getStringExtra(EXTRA_TITLE));
        artist = safe(intent.getStringExtra(EXTRA_ARTIST));
        album = safe(intent.getStringExtra(EXTRA_ALBUM));
        playing = intent.getBooleanExtra(EXTRA_PLAYING, false);
        keepAlive = intent.getBooleanExtra(EXTRA_KEEP_ALIVE, false);
        durationMs = Math.max(0, intent.getLongExtra(EXTRA_DURATION_MS, 0));
        positionMs = Math.max(0, intent.getLongExtra(EXTRA_POSITION_MS, 0));

        updateMediaSession();
        Notification notification = buildNotification();
        boolean shouldStay = playing || keepAlive || !title.isEmpty();
        if (shouldStay) {
            startForegroundCompat(notification);
        } else {
            // startForegroundService() requires startForeground() even when
            // there is nothing left to keep alive. Updates to an already
            // running service can simply stop it.
            if (startedBySystem && !foregroundStarted) startForegroundCompat(notification);
            stopPlaybackService();
        }
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        if (instance == this) instance = null;
        mainHandler.removeCallbacksAndMessages(null);
        if (mediaSession != null) {
            try {
                mediaSession.setActive(false);
                mediaSession.release();
            } catch (Throwable ignored) {
            }
            mediaSession = null;
        }
        if (foregroundStarted) {
            try {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } catch (Throwable ignored) {
            }
            foregroundStarted = false;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startForegroundCompat(Notification notification) {
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        foregroundStarted = true;
    }

    private void stopPlaybackService() {
        if (foregroundStarted) {
            try {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } catch (Throwable ignored) {
            }
            foregroundStarted = false;
        }
        stopSelf();
    }

    private void createChannel() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Playback", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Music playback controls and built-in Tailscale status");
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(channel);
    }

    private void updateMediaSession() {
        if (mediaSession == null) return;
        String sessionTitle = title.isEmpty() ? "MyMusic" : title;
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, sessionTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
                .build();
        mediaSession.setMetadata(metadata);

        long actions = PlaybackState.ACTION_PLAY
                | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SEEK_TO
                | PlaybackState.ACTION_STOP;
        int state;
        if (title.isEmpty()) {
            state = keepAlive ? PlaybackState.STATE_PAUSED : PlaybackState.STATE_NONE;
        } else {
            state = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        }
        PlaybackState playbackState = new PlaybackState.Builder()
                .setActions(actions)
                .setState(state, positionMs, playing ? 1.0f : 0.0f)
                .build();
        mediaSession.setPlaybackState(playbackState);
        mediaSession.setActive(true);
    }

    private Notification buildNotification() {
        String displayTitle = title.isEmpty() ? "MyMusic" : title;
        String displayText;
        if (title.isEmpty()) {
            displayText = keepAlive ? "Built-in Tailscale is on" : "Ready to play";
        } else {
            displayText = artist.isEmpty() ? "Unknown artist" : artist;
        }

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                this, REQUEST_OPEN, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Action previousAction = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                "Previous",
                controlIntent("previous", REQUEST_PREVIOUS)).build();
        Notification.Action toggleAction = new Notification.Action.Builder(
                Icon.createWithResource(this, playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play),
                playing ? "Pause" : "Play",
                controlIntent("toggle", REQUEST_TOGGLE)).build();
        Notification.Action nextAction = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_next),
                "Next",
                controlIntent("next", REQUEST_NEXT)).build();

        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_music)
                .setContentTitle(displayTitle)
                .setContentText(displayText)
                .setContentIntent(contentIntent)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(playing)
                .addAction(previousAction)
                .addAction(toggleAction)
                .addAction(nextAction)
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(mediaSession == null ? null : mediaSession.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2));
        if (!album.isEmpty()) builder.setSubText(album);
        return builder.build();
    }

    private PendingIntent controlIntent(String control, int requestCode) {
        Intent intent = new Intent(this, MusicPlaybackService.class);
        intent.setAction(ACTION_CONTROL);
        intent.putExtra(EXTRA_CONTROL, control);
        return PendingIntent.getService(
                this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void emitCommand(String command, long positionMs) {
        CommandListener listener = commandListener;
        if (listener == null) return;
        try {
            listener.onCommand(command, positionMs);
        } catch (Throwable ignored) {
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
