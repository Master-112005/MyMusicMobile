package com.myplayer.music;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Mirrors the WebView audio element into {@link MusicPlaybackService} and
 * forwards lock-screen / notification commands back to the page as
 * {@code mediaCommand} events.
 */
@CapacitorPlugin(name = "MusicMedia")
public class MusicMediaPlugin extends Plugin {

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private MusicPlaybackService.CommandListener commandListener;

    @Override
    public void load() {
        commandListener = (command, positionMs) -> {
            JSObject data = new JSObject();
            data.put("command", command);
            data.put("positionMs", positionMs);
            mainHandler.post(() -> notifyListeners("mediaCommand", data));
        };
        MusicPlaybackService.setCommandListener(commandListener);
    }

    @Override
    protected void handleOnDestroy() {
        MusicPlaybackService.clearCommandListener(commandListener);
    }

    @PluginMethod
    public void update(PluginCall call) {
        Context context = getContext();
        String title = safe(call.getString("title", ""));
        String artist = safe(call.getString("artist", ""));
        String album = safe(call.getString("album", ""));
        boolean playing = Boolean.TRUE.equals(call.getBoolean("playing", false));
        boolean keepAlive = Boolean.TRUE.equals(call.getBoolean("keepAlive", false));
        long durationMs = call.getLong("durationMs", 0L);
        long positionMs = call.getLong("positionMs", 0L);

        Intent intent = new Intent(context, MusicPlaybackService.class);
        intent.setAction(MusicPlaybackService.ACTION_UPDATE);
        intent.putExtra(MusicPlaybackService.EXTRA_TITLE, title);
        intent.putExtra(MusicPlaybackService.EXTRA_ARTIST, artist);
        intent.putExtra(MusicPlaybackService.EXTRA_ALBUM, album);
        intent.putExtra(MusicPlaybackService.EXTRA_PLAYING, playing);
        intent.putExtra(MusicPlaybackService.EXTRA_KEEP_ALIVE, keepAlive);
        intent.putExtra(MusicPlaybackService.EXTRA_DURATION_MS, Math.max(0L, durationMs));
        intent.putExtra(MusicPlaybackService.EXTRA_POSITION_MS, Math.max(0L, positionMs));
        try {
            // Update the existing service in place when it is alive (the
            // normal case while music is playing in the background). Only
            // start it when it is not running yet.
            if (!MusicPlaybackService.updateRunning(intent)) {
                ContextCompat.startForegroundService(context, intent);
            }
            call.resolve();
        } catch (Exception error) {
            call.reject("Could not update playback notification", error);
        }
    }

    @PluginMethod
    public void stop(PluginCall call) {
        Context context = getContext();
        try {
            context.stopService(new Intent(context, MusicPlaybackService.class));
            call.resolve();
        } catch (Exception error) {
            call.reject("Could not stop playback service", error);
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
