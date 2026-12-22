package com.myplayer.music;

import android.os.Handler;
import android.os.Looper;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Capacitor bridge for the built-in Tailscale node.
 *
 * <p>Methods: {@code start}, {@code status}, {@code stop}, {@code signOut},
 * {@code setTarget(host, port)}. Status changes are also emitted as
 * {@code statusChanged} events so the web layer can react to login and
 * network transitions without polling.
 */
@CapacitorPlugin(name = "BuiltInTailscale")
public class BuiltInTailscalePlugin extends Plugin {

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private BuiltInTailscaleManager manager;
    private BuiltInTailscaleManager.StatusListener listener;

    @Override
    public void load() {
        manager = BuiltInTailscaleManager.get(getContext().getApplicationContext());
        listener = status -> {
            JSObject data = toJSObject(status);
            mainHandler.post(() -> notifyListeners("statusChanged", data));
        };
        manager.addListener(listener);
    }

    @Override
    protected void handleOnDestroy() {
        if (manager != null && listener != null) manager.removeListener(listener);
    }

    @PluginMethod
    public void start(PluginCall call) {
        Boolean openLogin = call.getBoolean("openLogin", false);
        manager.start(Boolean.TRUE.equals(openLogin), status -> resolve(call, status));
    }

    @PluginMethod
    public void status(PluginCall call) {
        manager.status(status -> resolve(call, status));
    }

    @PluginMethod
    public void stop(PluginCall call) {
        manager.stop(status -> resolve(call, status));
    }

    @PluginMethod
    public void signOut(PluginCall call) {
        manager.signOut(status -> resolve(call, status));
    }

    @PluginMethod
    public void setTarget(PluginCall call) {
        String host = call.getString("host", "");
        Integer port = call.getInt("port", 0);
        if (host == null) host = "";
        int portValue = port == null ? 0 : port;
        boolean clearing = host.isEmpty() && portValue == 0;
        if (!clearing) {
            if (!BuiltInTailscaleManager.isValidTailscaleIpv4(host)) {
                call.reject("Built-in Tailscale can only reach HomeTunes on a Tailscale 100.64.0.0/10 address.");
                return;
            }
            if (portValue < 1 || portValue > 65535) {
                call.reject("The HomeTunes port is not valid.");
                return;
            }
        }
        final String targetHost = host;
        final int targetPort = portValue;
        manager.setTarget(targetHost, targetPort, status -> resolve(call, status));
    }

    private void resolve(PluginCall call, BuiltInTailscaleManager.Status status) {
        JSObject data = toJSObject(status);
        mainHandler.post(() -> call.resolve(data));
    }

    private static JSObject toJSObject(BuiltInTailscaleManager.Status status) {
        JSObject data = new JSObject();
        data.put("state", status.state);
        data.put("running", status.running);
        data.put("connected", status.connected);
        data.put("signedIn", status.signedIn);
        data.put("authUrl", status.authUrl);
        data.put("error", status.error);
        data.put("relayError", status.relayError);
        data.put("relayReady", status.relayReady);
        data.put("relayPort", status.relayPort);
        data.put("targetHost", status.targetHost);
        data.put("targetPort", status.targetPort);
        JSArray ips = new JSArray();
        for (String ip : status.ips) ips.put(ip);
        data.put("ips", ips);
        return data;
    }
}
