package com.myplayer.music;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-app updates: downloads the release APK, checks that it really belongs to
 * MyMusic and can replace the installed copy, then hands it to the system
 * installer through the FileProvider declared in AndroidManifest.xml.
 *
 * Progress is sent to the web layer as `updateProgress` events ({ percent }).
 * Opening a browser download is only a fallback in the web build; the native
 * app stays in-app.
 */
@CapacitorPlugin(name = "MusicUpdater")
public class MusicUpdaterPlugin extends Plugin {

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean busy = new AtomicBoolean(false);
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "mymusic-updater");
        thread.setDaemon(true);
        return thread;
    });

    private interface ProgressListener {
        void onProgress(int percent);
    }

    private static final class UpdateBlockedException extends Exception {
        final String reason;

        UpdateBlockedException(String reason, String message) {
            super(message);
            this.reason = reason;
        }
    }

    @PluginMethod
    public void installUpdate(PluginCall call) {
        String urlString = call.getString("url");
        if (urlString == null || urlString.trim().isEmpty()) {
            call.reject("url is required");
            return;
        }

        Context context = getContext();
        // Android 8+ gates APK installs behind a per-app switch. Open the right
        // settings screen instead of downloading a file the installer refuses.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !context.getPackageManager().canRequestPackageInstalls()) {
            openUnknownSourcesSettings(context);
            JSObject result = new JSObject();
            result.put("started", false);
            result.put("needsPermission", true);
            call.resolve(result);
            return;
        }

        if (!busy.compareAndSet(false, true)) {
            call.reject("An update download is already running.");
            return;
        }

        final String downloadUrl = urlString.trim();
        final String fileName = apkNameFor(call.getString("name"), downloadUrl);
        worker.execute(() -> {
            File target = new File(updateCache(), fileName);
            try {
                // Remove older downloads, but never the APK the installer may
                // still be reading.
                File[] staleFiles = updateCache().listFiles();
                if (staleFiles != null) {
                    for (File stale : staleFiles) {
                        if (!stale.getName().equals(target.getName())) stale.delete();
                    }
                }
                downloadFile(downloadUrl, target, percent -> emitUpdateProgress(percent));
                verifyUpdate(target);
                emitUpdateProgress(100);

                // Launch the installer on the main thread: some OEM builds
                // mis-handle startActivity from a worker thread.
                mainHandler.post(() -> {
                    try {
                        openInstaller(target);
                        JSObject result = new JSObject();
                        result.put("started", true);
                        call.resolve(result);
                    } catch (Exception error) {
                        target.delete();
                        call.reject("could not open the installer", error);
                    } finally {
                        busy.set(false);
                    }
                });
            } catch (UpdateBlockedException blocked) {
                target.delete();
                JSObject result = new JSObject();
                result.put("started", false);
                result.put("blocked", true);
                result.put("reason", blocked.reason);
                result.put("error", blocked.getMessage() != null
                        ? blocked.getMessage() : "Android blocked this update");
                mainHandler.post(() -> {
                    busy.set(false);
                    call.resolve(result);
                });
            } catch (Exception error) {
                target.delete();
                mainHandler.post(() -> {
                    busy.set(false);
                    call.reject("could not install the update", error);
                });
            }
        });
    }

    private File updateCache() {
        File directory = new File(getContext().getCacheDir(), "music-updates");
        if (!directory.exists()) directory.mkdirs();
        return directory;
    }

    /** Reject obviously un-installable APKs before the system dialog appears. */
    private void verifyUpdate(File apk) throws Exception {
        PackageManager manager = getContext().getPackageManager();
        int flags = packageInfoFlags();
        PackageInfo installed = manager.getPackageInfo(getContext().getPackageName(), flags);
        PackageInfo archive = manager.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        if (archive == null) {
            throw new UpdateBlockedException("invalid", "the download is not a valid APK");
        }
        if (!getContext().getPackageName().equals(archive.packageName)) {
            throw new UpdateBlockedException(
                    "package",
                    "the downloaded file belongs to a different app, not MyMusic");
        }
        if (versionCodeOf(archive) < versionCodeOf(installed)) {
            throw new UpdateBlockedException(
                    "downgrade",
                    "the downloaded build is older than the installed app");
        }
        Set<String> current = signerDigests(installed);
        Set<String> next = signerDigests(archive);
        if (!current.isEmpty() && !next.isEmpty() && !current.equals(next)) {
            throw new UpdateBlockedException(
                    "signature",
                    "This update was signed with a different key, so Android will not " +
                            "install it over the current copy. Uninstall MyMusic once, install " +
                            "the APK from GitHub, and later updates will install normally.");
        }
    }

    @SuppressWarnings("deprecation")
    private int packageInfoFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return PackageManager.GET_SIGNING_CERTIFICATES;
        }
        return PackageManager.GET_SIGNATURES;
    }

    @SuppressWarnings("deprecation")
    private long versionCodeOf(PackageInfo info) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return info.getLongVersionCode();
        return info.versionCode;
    }

    @SuppressWarnings("deprecation")
    private Set<String> signerDigests(PackageInfo info) throws Exception {
        Set<String> digests = new HashSet<>();
        if (info == null) return digests;
        Signature[] signatures;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            SigningInfo signing = info.signingInfo;
            if (signing == null) return digests;
            signatures = signing.getApkContentsSigners();
        } else {
            signatures = info.signatures;
        }
        if (signatures == null) return digests;
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        for (Signature signature : signatures) {
            byte[] digest = sha256.digest(signature.toByteArray());
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                hex.append(String.format(Locale.ROOT, "%02x", value & 0xFF));
            }
            digests.add(hex.toString());
        }
        return digests;
    }

    private void openUnknownSourcesSettings(Context context) {
        try {
            Intent intent;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                intent = new Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + context.getPackageName()));
            } else {
                intent = new Intent(Settings.ACTION_SECURITY_SETTINGS);
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception ignored) {
            // Some OEM builds hide the screen; the installer still prompts.
        }
    }

    private void emitUpdateProgress(int percent) {
        JSObject data = new JSObject();
        data.put("percent", percent);
        mainHandler.post(() -> notifyListeners("updateProgress", data));
    }

    private void openInstaller(File apk) {
        Context context = getContext();
        String authority = context.getPackageName() + ".fileprovider";
        Uri uri = FileProvider.getUriForFile(context, authority, apk);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    private void downloadFile(String urlString, File target, ProgressListener listener) throws Exception {
        File parent = target.getParentFile();
        if (parent != null) parent.mkdirs();
        HttpURLConnection connection = (HttpURLConnection) new URL(urlString).openConnection();
        connection.setConnectTimeout(20_000);
        connection.setReadTimeout(30_000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "MyMusic-Mobile");
        try {
            connection.connect();
            int status = connection.getResponseCode();
            if (status < 200 || status > 299) {
                throw new IllegalStateException("download failed with HTTP " + status);
            }
            long total = connection.getContentLength();
            long read = 0;
            int lastPercent = -1;
            byte[] buffer = new byte[1 << 16];
            try (InputStream input = connection.getInputStream();
                 FileOutputStream output = new FileOutputStream(target)) {
                int count;
                while ((count = input.read(buffer)) >= 0) {
                    if (count == 0) continue;
                    output.write(buffer, 0, count);
                    read += count;
                    if (total > 0) {
                        int percent = (int) Math.max(0, Math.min(100, (read * 100) / total));
                        if (percent != lastPercent) {
                            lastPercent = percent;
                            listener.onProgress(percent);
                        }
                    }
                }
            }
            if (read <= 0) throw new IllegalStateException("downloaded an empty file");
        } finally {
            connection.disconnect();
        }
    }

    private String apkNameFor(String requested, String urlString) {
        String candidate = requested == null ? "" : requested.trim();
        if (candidate.isEmpty()) candidate = urlString;
        int query = candidate.indexOf('?');
        if (query >= 0) candidate = candidate.substring(0, query);
        int slash = Math.max(candidate.lastIndexOf('/'), candidate.lastIndexOf('\\'));
        if (slash >= 0) candidate = candidate.substring(slash + 1);
        candidate = candidate.replaceAll("[^A-Za-z0-9._-]", "_");
        if (candidate.isEmpty() || !candidate.toLowerCase(Locale.ROOT).endsWith(".apk")) {
            return "mymusic-update.apk";
        }
        return candidate;
    }
}
