package com.myplayer.music;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    private static final int REQUEST_NOTIFICATIONS = 4243;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        // Register before super.onCreate(): the plugins have to be part of the
        // bridge the activity builds during startup.
        registerPlugin(MusicUpdaterPlugin.class);
        registerPlugin(BuiltInTailscalePlugin.class);
        registerPlugin(MusicMediaPlugin.class);
        super.onCreate(savedInstanceState);

        WebView webView = getBridge() != null ? getBridge().getWebView() : null;
        if (webView != null) {
            webView.setBackgroundColor(Color.parseColor("#0A0B0D"));
            webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
            webView.setVerticalScrollBarEnabled(false);
            webView.setHorizontalScrollBarEnabled(false);

            WebSettings settings = webView.getSettings();
            // Tapping a song starts playback from a user gesture; allowing media
            // without a gesture keeps resume-after-reload and auto-advance working.
            settings.setMediaPlaybackRequiresUserGesture(false);
            settings.setDomStorageEnabled(true);
            settings.setLoadsImagesAutomatically(true);
            settings.setBlockNetworkImage(false);
            // The app is served from https://localhost while HomeTunes streams
            // plain HTTP audio and cover art on the LAN/Tailscale relay, so the
            // WebView must allow mixed content for those media URLs.
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }

        // Android 13+ needs notification permission for the media/lock-screen
        // notification that keeps background playback and the Tailscale node
        // in the foreground. Ask once when the activity is first created.
        if (savedInstanceState == null
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        }
    }
}
