package com.myplayer.music;

import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        // Register before super.onCreate(): the plugin has to be part of the
        // bridge the activity builds during startup.
        registerPlugin(MusicUpdaterPlugin.class);
        super.onCreate(savedInstanceState);

        WebView webView = getBridge() != null ? getBridge().getWebView() : null;
        if (webView == null) return;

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
        // plain HTTP audio and cover art on the LAN/Tailscale address, so the
        // WebView must allow mixed content for those direct media URLs.
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
    }
}
