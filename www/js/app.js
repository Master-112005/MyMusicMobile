// HomeTunes connection, pairing, library sync, cover/stream loading and the
// small `window.player` bridge that lets the desktop MyMusic controller run
// unchanged on a phone.
(function () {
  'use strict';

  const Core = window.HomeTunesCore;
  const config = window.MYMUSIC_CONFIG || {};
  const APP_VERSION = config.APP_VERSION || '1.0.0';
  const STORE_KEY = 'mymusic.connection.v1';
  const DEVICE_KEY = 'mymusic.deviceName';
  const TAILSCALE_ENABLED_KEY = 'mymusic.builtinTailscaleEnabled';
  const TAILSCALE_WAIT_MS = 30000;
  const $ = (id) => document.getElementById(id);

  const ui = {
    pairingScreen: $('pairingScreen'),
    pairingForm: $('pairingForm'),
    pairingKicker: $('pairingKicker'),
    pairingTitle: $('pairingTitle'),
    pairingMessage: $('pairingMessage'),
    pairingServer: $('pairingServer'),
    pairingCode: $('pairingCode'),
    pairingDevice: $('pairingDevice'),
    pairingUri: $('pairingUri'),
    pairingError: $('pairingError'),
    pairingSubmit: $('pairingSubmit'),
    pairingRetry: $('pairingRetry'),
    pairingLater: $('pairingLater'),
    pairingTailscale: $('pairingTailscale'),
    pairingTailscaleStatus: $('pairingTailscaleStatus'),
    pairingTailscaleAction: $('pairingTailscaleAction'),
    settingsServerStatus: $('settingsServerStatus'),
    settingsLibraryStatus: $('settingsLibraryStatus'),
    settingsPairingStatus: $('settingsPairingStatus'),
    settingsFolderButton: $('settingsFolderButton'),
    settingsPairButton: $('settingsPairButton'),
    settingsRescanButton: $('settingsRescanButton'),
    settingsTailscaleRow: $('settingsTailscaleRow'),
    settingsTailscaleStatus: $('settingsTailscaleStatus'),
    settingsTailscaleToggle: $('settingsTailscaleToggle'),
    settingsTailscaleAuthRow: $('settingsTailscaleAuthRow'),
    settingsTailscaleAuthStatus: $('settingsTailscaleAuthStatus'),
    settingsTailscaleSignIn: $('settingsTailscaleSignIn'),
    settingsTailscaleSignOut: $('settingsTailscaleSignOut'),
    aboutVersion: $('aboutVersion'),
    aboutMeta: $('aboutMeta'),
    updateBar: $('updateBar'),
    updateBarTitle: $('updateBarTitle'),
    updateBarNote: $('updateBarNote'),
    updateBarAction: $('updateBarAction'),
    updateBarDismiss: $('updateBarDismiss'),
    updateBackdrop: $('updateBackdrop'),
    updateSheet: $('updateSheet'),
    updateSheetClose: $('updateSheetClose'),
    updateVersion: $('updateVersion'),
    updateMeta: $('updateMeta'),
    updateNotes: $('updateNotes'),
    updateSheetProgress: $('updateSheetProgress'),
    updateSheetProgressFill: $('updateSheetProgressFill'),
    updateProgressLabel: $('updateProgressLabel'),
    updateLater: $('updateLater'),
    updateInstall: $('updateInstall'),
    updateInstallLabel: $('updateInstallLabel'),
    checkUpdatesButton: $('checkUpdates'),
    autoUpdateToggle: $('autoUpdateToggle'),
    updateStatus: $('updateStatus')
  };

  const Updates = window.MyMusicUpdates || null;

  let connection = readConnection();
  let serverInfo = null;
  let connected = false;
  let libraryVersion = 0;
  let libraryTotal = 0;
  let pairingAllowBack = false;
  let pairCooldownTimer = 0;
  let pairCooldownLeft = 0;
  let updateRelease = null;
  let updateChecked = false;
  let updateError = null;
  let checkingUpdate = false;
  let updateSheetOpen = false;
  let updateCloseTimer = 0;
  let installingUpdate = false;
  let readyResolved = false;
  let readyResolve;
  let appInitialized = false;
  let tailscaleEnabled = readTailscaleEnabled();
  let tailscaleStatus = normalizeTailscaleStatus(null);
  let tailscaleStatusListener = null;
  let tailscaleWaiters = new Set();
  let tailscaleSyncChain = Promise.resolve();
  let tailscaleToggleBusy = false;
  let pairingTailscaleBusy = false;
  let lastEffectiveBase = '';
  let autoReconnectScheduled = false;
  const ready = new Promise((resolve) => { readyResolve = resolve; });
  function resolveReady(value) {
    if (readyResolved) return;
    readyResolved = true;
    readyResolve(value);
  }

  const songIndex = new Map();
  // Direct media URLs (server URL + song id + public media key) per song id.
  // The browser's media/image cache does the rest; nothing is downloaded into
  // JavaScript as base64, so switching tracks starts playing immediately.
  const coverUrls = new Map();

  // ------------------------------------------------------------ storage

  function readConnection() {
    try {
      const saved = JSON.parse(localStorage.getItem(STORE_KEY) || 'null');
      if (!saved || typeof saved !== 'object') return null;
      if (typeof saved.serverUrl !== 'string' || typeof saved.key !== 'string') return null;
      if (!/^[a-f0-9]{64}$/i.test(saved.key) && saved.key.length < 16) return null;
      return {
        serverUrl: Core.normalizeServerUrl(saved.serverUrl),
        key: saved.key,
        deviceName: typeof saved.deviceName === 'string' ? saved.deviceName : 'MyMusic Mobile',
        pairedAt: Number(saved.pairedAt) || Date.now()
      };
    } catch {
      return null;
    }
  }

  function saveConnection(next) {
    connection = next;
    try {
      if (next) localStorage.setItem(STORE_KEY, JSON.stringify(next));
      else localStorage.removeItem(STORE_KEY);
    } catch {}
  }

  function readDeviceName() {
    try {
      const saved = localStorage.getItem(DEVICE_KEY);
      if (saved) return saved;
    } catch {}
    return Core.defaultDeviceName(navigator.userAgent || '');
  }

  function saveDeviceName(name) {
    try { localStorage.setItem(DEVICE_KEY, name); } catch {}
  }

  function emit(name, detail) {
    window.dispatchEvent(new CustomEvent(name, { detail }));
  }

  // ------------------------------------------------------------ built-in Tailscale

  function readTailscaleEnabled() {
    try { return localStorage.getItem(TAILSCALE_ENABLED_KEY) === 'true'; } catch { return false; }
  }

  function saveTailscaleEnabled(enabled) {
    try {
      if (enabled) localStorage.setItem(TAILSCALE_ENABLED_KEY, 'true');
      else localStorage.removeItem(TAILSCALE_ENABLED_KEY);
    } catch {}
  }

  function normalizeTailscaleStatus(raw) {
    const source = raw && typeof raw === 'object' ? raw : {};
    const state = typeof source.state === 'string' && source.state ? source.state : 'Stopped';
    const relayPort = Number(source.relayPort);
    const targetPort = Number(source.targetPort);
    return {
      state,
      running: source.running === true,
      connected: source.connected === true || state === 'Running',
      signedIn: source.signedIn === true,
      authUrl: typeof source.authUrl === 'string' ? source.authUrl : '',
      error: typeof source.error === 'string' ? source.error : '',
      relayError: typeof source.relayError === 'string' ? source.relayError : '',
      relayReady: source.relayReady === true,
      relayPort: Number.isInteger(relayPort) && relayPort > 0 ? relayPort : 0,
      targetHost: typeof source.targetHost === 'string' ? source.targetHost : '',
      targetPort: Number.isInteger(targetPort) && targetPort > 0 ? targetPort : 0,
      ips: Array.isArray(source.ips) ? source.ips.filter(ip => typeof ip === 'string' && ip) : []
    };
  }

  function tailscalePlugin() {
    const cap = window.Capacitor;
    if (!cap || typeof cap.isNativePlatform !== 'function' || !cap.isNativePlatform()) return null;
    const plugin = cap.Plugins && cap.Plugins.BuiltInTailscale;
    return plugin && typeof plugin.status === 'function' && typeof plugin.start === 'function' ? plugin : null;
  }

  function tailscaleOptions() {
    return {
      native: Boolean(tailscalePlugin()),
      enabled: tailscaleEnabled,
      status: tailscaleStatus
    };
  }

  // The one address-switching decision for every API request, cover and audio
  // URL. The saved serverUrl stays the real HomeTunes address.
  function serverRoute(serverUrl) {
    const target = serverUrl || (connection && connection.serverUrl);
    return Core.resolveServerBase(target, tailscaleOptions());
  }

  function tailscaleRouteError(route) {
    const reason = route && route.reason;
    if (reason === 'needs_login') {
      return new Core.HomeTunesError('tailscale_login', 'Sign in to Tailscale to reach HomeTunes through the built-in Tailscale connection.', 0);
    }
    if (reason === 'needs_machine_auth') {
      return new Core.HomeTunesError('tailscale_login', 'Approve this phone in Tailscale, then try again.', 0);
    }
    if (reason === 'error' && tailscaleStatus.error) {
      return new Core.HomeTunesError('tailscale_unavailable', `Built-in Tailscale could not connect: ${tailscaleStatus.error}`, 0);
    }
    if (reason === 'relay_unavailable' && tailscaleStatus.relayError) {
      return new Core.HomeTunesError('tailscale_unavailable', `Built-in Tailscale is connected, but the local relay is unavailable: ${tailscaleStatus.relayError}`, 0);
    }
    if (reason === 'bad_server') {
      return new Core.HomeTunesError('bad_request', 'Enter the HomeTunes address shown on your PC.');
    }
    return new Core.HomeTunesError('tailscale_unavailable', 'Built-in Tailscale is still connecting. Wait a moment and try again.', 0);
  }

  function targetForServer(serverUrl) {
    try {
      const normalized = Core.normalizeServerUrl(serverUrl);
      const target = Core.parseServerTarget(normalized);
      if (target && Core.isTailscaleIpv4(target.host)) return target;
    } catch {}
    return null;
  }

  async function invokeTailscale(plugin, method, payload) {
    const target = plugin || tailscalePlugin();
    if (!target || typeof target[method] !== 'function') return tailscaleStatus;
    try {
      const result = await target[method](payload || {});
      if (result && typeof result === 'object') applyTailscaleStatus(result);
      return tailscaleStatus;
    } catch (error) {
      const message = String((error && error.message) || error || 'Tailscale request failed');
      applyTailscaleStatus({ ...tailscaleStatus, error: message });
      throw new Core.HomeTunesError('tailscale_unavailable', message, 0);
    }
  }

  // Serialises start/setTarget calls so concurrent requests never race the
  // native manager. Always start the node before pointing the relay at a host.
  function syncTailscaleForServer(serverUrl) {
    const run = async () => {
      const plugin = tailscalePlugin();
      if (!plugin || !tailscaleEnabled) return;
      const target = targetForServer(serverUrl);
      if (!tailscaleStatus.running || tailscaleStatus.state === 'Stopped') {
        await invokeTailscale(plugin, 'start', { openLogin: false });
      }
      if (target) {
        const current = tailscaleStatus;
        const matches = current.targetHost === target.host
          && current.targetPort === target.port
          && current.relayReady
          && !current.relayError;
        if (!matches) {
          await invokeTailscale(plugin, 'setTarget', { host: target.host, port: target.port });
        }
      }
    };
    const next = tailscaleSyncChain.then(run, run);
    tailscaleSyncChain = next.catch(() => {});
    return next;
  }

  function isTerminalTailscaleRoute(route) {
    if (!route || route.ready) return false;
    if (!route.relay) return true;
    if (route.reason === 'needs_login' || route.reason === 'needs_machine_auth' || route.reason === 'error') return true;
    if (route.reason === 'relay_unavailable' && tailscaleStatus.relayError) return true;
    // Stopped with no running node and no reported error only happens after a
    // sign-out or an explicit stop, so there is nothing to wait for.
    if (tailscaleStatus.state === 'Stopped' && !tailscaleStatus.running && !tailscaleStatus.error) return true;
    return false;
  }

  function resolveTailscaleWaiters() {
    for (const waiter of [...tailscaleWaiters]) {
      const route = serverRoute(waiter.serverUrl);
      if (route.ready) {
        clearTimeout(waiter.timer);
        tailscaleWaiters.delete(waiter);
        waiter.resolve(route);
      } else if (isTerminalTailscaleRoute(route)) {
        clearTimeout(waiter.timer);
        tailscaleWaiters.delete(waiter);
        waiter.reject(tailscaleRouteError(route));
      }
    }
  }

  function waitForTailscaleRoute(serverUrl, timeoutMs = TAILSCALE_WAIT_MS) {
    const route = serverRoute(serverUrl);
    if (route.ready) return Promise.resolve(route);
    if (isTerminalTailscaleRoute(route)) return Promise.reject(tailscaleRouteError(route));
    return new Promise((resolve, reject) => {
      const waiter = {
        serverUrl,
        resolve,
        reject,
        timer: setTimeout(() => {
          tailscaleWaiters.delete(waiter);
          reject(new Core.HomeTunesError('tailscale_unavailable', 'Built-in Tailscale did not connect in time. Open Settings to check its status.', 0));
        }, Math.max(1000, Number(timeoutMs) || TAILSCALE_WAIT_MS))
      };
      tailscaleWaiters.add(waiter);
    });
  }

  // Waits until the built-in node is Running, the relay is listening and the
  // relay target matches the requested server before any request is sent.
  async function prepareRoute(serverUrl) {
    const targetUrl = serverUrl || (connection && connection.serverUrl);
    if (!targetUrl) throw new Core.HomeTunesError('no_server', 'Connect to HomeTunes first.');
    let route = serverRoute(targetUrl);
    if (route.ready) return route;
    if (route.reason === 'bad_server') throw tailscaleRouteError(route);
    if (!route.relay) throw new Core.HomeTunesError('network', 'Could not reach HomeTunes. Check that the PC is awake and connected.', 0);
    await syncTailscaleForServer(targetUrl);
    route = serverRoute(targetUrl);
    if (route.ready) return route;
    return waitForTailscaleRoute(targetUrl, TAILSCALE_WAIT_MS);
  }

  // Called whenever the enabled flag, connection or native status changes.
  // If the effective base URL changes (for example the relay gets a new port
  // after the app/node restarts), cached cover URLs are dropped and music.js is
  // told to refresh cover + audio URLs.
  function refreshEffectiveRoute() {
    if (!connection) {
      if (lastEffectiveBase) {
        lastEffectiveBase = '';
        coverUrls.clear();
      }
      return;
    }
    const route = serverRoute(connection.serverUrl);
    if (!route.ready) {
      if (lastEffectiveBase) {
        lastEffectiveBase = '';
        coverUrls.clear();
      }
      return;
    }
    if (route.base === lastEffectiveBase) return;
    const previousBase = lastEffectiveBase;
    lastEffectiveBase = route.base;
    coverUrls.clear();
    emit('hometunes:route-changed', {
      previousBase,
      base: route.base,
      relay: route.relay,
      serverUrl: connection.serverUrl
    });
  }

  function applyTailscaleStatus(raw) {
    tailscaleStatus = normalizeTailscaleStatus(raw);
    updateSettingsUI();
    resolveTailscaleWaiters();
    refreshEffectiveRoute();
    maybeAutoReconnect();
  }

  function maybeAutoReconnect() {
    if (!appInitialized || !connection || connected || autoReconnectScheduled) return;
    if (tailscaleWaiters.size) return;
    const route = serverRoute(connection.serverUrl);
    if (!route.ready) return;
    const pairingOpen = ui.pairingScreen && !ui.pairingScreen.classList.contains('hidden');
    // Do not disturb someone who is actively entering a new pairing code.
    if (pairingOpen && !ui.pairingScreen.classList.contains('offline')) return;
    autoReconnectScheduled = true;
    setTimeout(async () => {
      autoReconnectScheduled = false;
      if (!connection || connected) return;
      const ok = await verifyConnection();
      if (ok) emit('hometunes:connected', { serverUrl: connection.serverUrl, deviceName: connection.deviceName, reconnected: true });
    }, 0);
  }

  async function initTailscale() {
    const plugin = tailscalePlugin();
    if (!plugin) {
      updateSettingsUI();
      return;
    }
    try {
      if (typeof plugin.addListener === 'function' && !tailscaleStatusListener) {
        tailscaleStatusListener = await plugin.addListener('statusChanged', (event) => {
          if (event && typeof event === 'object') applyTailscaleStatus(event);
        });
      }
    } catch {}
    try {
      const raw = await plugin.status();
      if (raw && typeof raw === 'object') applyTailscaleStatus(raw);
    } catch (error) {
      applyTailscaleStatus({ ...tailscaleStatus, error: String((error && error.message) || error || 'Tailscale status failed') });
    }
    if (tailscaleEnabled) {
      void syncTailscaleForServer(connection ? connection.serverUrl : '').catch(() => {});
    }
    updateSettingsUI();
  }

  async function setTailscaleEnabled(next, { openLogin = false } = {}) {
    const plugin = tailscalePlugin();
    if (!plugin || tailscaleToggleBusy) return;
    const enabled = Boolean(next);
    tailscaleToggleBusy = true;
    try {
      tailscaleEnabled = enabled;
      saveTailscaleEnabled(enabled);
      updateSettingsUI();
      emit('hometunes:tailscale-changed', { enabled });
      if (!enabled) {
        // Requests waiting on the relay can now use the saved address directly.
        resolveTailscaleWaiters();
        refreshEffectiveRoute();
        try { await invokeTailscale(plugin, 'stop', {}); } catch {}
        refreshEffectiveRoute();
        return;
      }
      try {
        await invokeTailscale(plugin, 'start', { openLogin: Boolean(openLogin) });
        await syncTailscaleForServer(connection ? connection.serverUrl : '');
      } catch {}
      resolveTailscaleWaiters();
      refreshEffectiveRoute();
      maybeAutoReconnect();
    } finally {
      tailscaleToggleBusy = false;
      updateSettingsUI();
    }
  }

  async function signInTailscale() {
    const plugin = tailscalePlugin();
    if (!plugin || tailscaleToggleBusy) return;
    if (!tailscaleEnabled) {
      await setTailscaleEnabled(true, { openLogin: true });
      return;
    }
    tailscaleToggleBusy = true;
    updateSettingsUI();
    try {
      await invokeTailscale(plugin, 'start', { openLogin: true });
      await syncTailscaleForServer(connection ? connection.serverUrl : '');
    } catch {
      // invokeTailscale stores the readable error in tailscaleStatus.
    } finally {
      tailscaleToggleBusy = false;
      resolveTailscaleWaiters();
      refreshEffectiveRoute();
      maybeAutoReconnect();
      updateSettingsUI();
    }
  }

  function isTailscaleServer(serverUrl) {
    try {
      const target = Core.parseServerTarget(Core.normalizeServerUrl(serverUrl));
      return Boolean(target && Core.isTailscaleIpv4(target.host));
    } catch {
      return false;
    }
  }

  function tailscalePairingSignInError() {
    return new Core.HomeTunesError(
      'tailscale_login',
      'Sign in to Tailscale in the browser, then tap Pair & connect again.'
    );
  }

  // A new install starts with the built-in Tailscale node off, and the pairing
  // screen covers Settings. When the address is a Tailscale 100.x IP, turn the
  // node on and send the user through Tailscale's browser login first.
  async function prepareTailscaleForPairing(serverUrl) {
    const plugin = tailscalePlugin();
    if (!plugin || !isTailscaleServer(serverUrl)) return;
    let loginRequested = false;
    if (!tailscaleEnabled) {
      loginRequested = true;
      await setTailscaleEnabled(true, { openLogin: true });
    }
    const status = tailscaleStatus;
    if (status.error) {
      throw new Core.HomeTunesError('tailscale_unavailable', status.error);
    }
    const signedIn = status.connected || status.state === 'Running' || status.signedIn;
    if (signedIn) return;
    if (!loginRequested) void signInTailscale();
    throw tailscalePairingSignInError();
  }

  async function signOutTailscale() {
    const plugin = tailscalePlugin();
    if (!plugin) return;
    tailscaleToggleBusy = true;
    try {
      // Signing out stops the node and clears its state directory. Turning the
      // built-in switch off keeps the status honest until the user signs in
      // again (which starts the node and opens Tailscale's login page).
      tailscaleEnabled = false;
      saveTailscaleEnabled(false);
      emit('hometunes:tailscale-changed', { enabled: false });
      resolveTailscaleWaiters();
      try { await invokeTailscale(plugin, 'signOut', {}); } catch {}
      refreshEffectiveRoute();
    } finally {
      tailscaleToggleBusy = false;
      updateSettingsUI();
    }
  }

  function clearTailscaleTarget() {
    const plugin = tailscalePlugin();
    if (!plugin) return Promise.resolve();
    return invokeTailscale(plugin, 'setTarget', { host: '', port: 0 }).catch(() => {});
  }

  async function refreshTailscaleStatus() {
    const plugin = tailscalePlugin();
    if (!plugin) return;
    try { await invokeTailscale(plugin, 'status', {}); } catch {}
    if (tailscaleEnabled) {
      void syncTailscaleForServer(connection ? connection.serverUrl : '').catch(() => {});
    }
  }

  function tailscaleStatusText() {
    if (!tailscaleEnabled) return 'Off';
    const status = tailscaleStatus;
    if (status.state === 'NeedsLogin') return 'Sign in required';
    if (status.state === 'NeedsMachineAuth') return 'Waiting for approval in Tailscale';
    if (status.error) return status.error;
    if (status.relayError) return status.relayError;
    if (status.connected || status.state === 'Running') {
      const target = connection ? targetForServer(connection.serverUrl) : null;
      if (target) {
        const matches = status.relayReady && status.targetHost === target.host && status.targetPort === target.port;
        if (!matches) return 'Connected \u00b7 relay starting';
      }
      return status.ips && status.ips[0] ? `Connected \u00b7 ${status.ips[0]}` : 'Connected';
    }
    if (status.state === 'Stopped' && !status.running && !status.signedIn) return 'Not signed in';
    return 'Connecting\u2026';
  }

  function tailscaleAuthText() {
    const status = tailscaleStatus;
    if (status.state === 'NeedsLogin') return 'Sign in required';
    if (status.state === 'NeedsMachineAuth') return 'Waiting for Tailscale approval';
    if (status.connected && status.signedIn) {
      return status.ips && status.ips[0] ? `Signed in \u00b7 ${status.ips[0]}` : 'Signed in';
    }
    if (status.signedIn) return 'Signed in';
    if (tailscaleEnabled && (status.state === 'Starting' || status.state === 'NoState')) return 'Checking\u2026';
    return 'Not signed in';
  }

  function updatePairingTailscaleUI() {
    const supported = Boolean(tailscalePlugin());
    if (ui.pairingTailscale) ui.pairingTailscale.classList.toggle('hidden', !supported);
    if (!supported) return;
    const status = tailscaleStatus;
    const busy = tailscaleToggleBusy || pairingTailscaleBusy;
    const connected = tailscaleEnabled && (status.connected || status.state === 'Running') && status.signedIn;
    let text = 'Sign in to reach HomeTunes away from home';
    let action = 'Sign in';
    let disabled = false;

    if (connected) {
      text = status.ips && status.ips[0] ? `Signed in \u00b7 ${status.ips[0]}` : 'Signed in';
      action = 'Connected';
      disabled = true;
    } else if (status.state === 'NeedsMachineAuth') {
      text = 'Waiting for approval in Tailscale';
      action = 'Waiting\u2026';
      disabled = true;
    } else if (busy) {
      text = 'Opening Tailscale\u2026';
      action = 'Connecting\u2026';
      disabled = true;
    } else if (status.state === 'NeedsLogin') {
      text = 'Sign in required';
      action = 'Sign in';
    } else if (status.error) {
      text = status.error;
      action = 'Try again';
    } else if (tailscaleEnabled && (status.state === 'Starting' || status.state === 'NoState')) {
      text = status.signedIn ? 'Connecting\u2026' : 'Sign in required';
      action = status.signedIn ? 'Connect' : 'Sign in';
    } else if (status.signedIn) {
      text = 'Signed in \u00b7 tap to connect';
      action = 'Connect';
    }

    if (ui.pairingTailscaleStatus) ui.pairingTailscaleStatus.textContent = text;
    if (ui.pairingTailscaleAction) {
      ui.pairingTailscaleAction.textContent = action;
      ui.pairingTailscaleAction.disabled = disabled;
    }
  }

  async function signInTailscaleFromPairing() {
    const plugin = tailscalePlugin();
    if (!plugin || pairingTailscaleBusy) return;
    pairingTailscaleBusy = true;
    setPairingError('');
    updateSettingsUI();
    try {
      if (!tailscaleEnabled) await setTailscaleEnabled(true, { openLogin: true });
      else await signInTailscale();
    } finally {
      pairingTailscaleBusy = false;
      updateSettingsUI();
    }
  }

  // ------------------------------------------------------------ transport

  function authHeaders(key = connection && connection.key) {
    return key ? { Authorization: `Bearer ${key}` } : {};
  }

  // `<audio>` and `<img>` cannot set an Authorization header, so media URLs
  // carry the key as `?key=` (accepted only by /stream and /cover on the
  // server). The server also sends CORS headers so the webview can consume
  // the media directly with Range/streaming support.
  function mediaUrlForRoute(route, path) {
    if (!connection || !connection.key) throw new Core.HomeTunesError('unauthorized', 'This phone is not paired with HomeTunes.', 401);
    if (!route || !route.ready || !route.base) throw tailscaleRouteError(route || {});
    const separator = path.includes('?') ? '&' : '?';
    return `${route.base}/api/v1${path}${separator}key=${encodeURIComponent(connection.key)}`;
  }

  function mediaUrl(path) {
    if (!connection) throw new Core.HomeTunesError('unauthorized', 'This phone is not paired with HomeTunes.', 401);
    return mediaUrlForRoute(serverRoute(connection.serverUrl), path);
  }

  function nativeHttp() {
    const cap = window.Capacitor;
    if (!cap || typeof cap.isNativePlatform !== 'function' || !cap.isNativePlatform()) return null;
    const plugin = cap.Plugins && cap.Plugins.CapacitorHttp;
    return plugin && typeof plugin.request === 'function' ? plugin : null;
  }

  function headerValue(headers, name) {
    if (!headers || typeof headers !== 'object') return null;
    const wanted = name.toLowerCase();
    for (const key of Object.keys(headers)) {
      if (key.toLowerCase() === wanted) return headers[key];
    }
    return null;
  }

  function nativeFailure(error) {
    if (error instanceof Core.HomeTunesError) return error;
    const message = String((error && error.message) || error || '');
    if (/timeout|timed out/i.test(message)) {
      return new Core.HomeTunesError('timeout', 'HomeTunes took too long to answer. Check that the PC is awake and the server is running.', 0);
    }
    return new Core.HomeTunesError('network', 'Could not reach HomeTunes. Check that the PC is awake and on the same Wi-Fi or Tailscale network.', 0);
  }

  async function nativeRequest(url, { method = 'GET', headers = {}, body, responseType = 'json', timeout = 12000 } = {}) {
    const plugin = nativeHttp();
    if (!plugin) throw new Core.HomeTunesError('network', 'Native HTTP is not available.', 0);
    const options = { url, method, headers, responseType };
    if (body !== undefined) options.data = body;
    if (timeout > 0) {
      options.connectTimeout = timeout;
      options.readTimeout = timeout;
    }
    try {
      return await plugin.request(options);
    } catch (error) {
      throw nativeFailure(error);
    }
  }

  function errorText(data) {
    if (typeof data === 'string') return data;
    if (data && typeof data === 'object') {
      try { return JSON.stringify(data); } catch {}
    }
    return '';
  }

  async function request(serverUrl, path, options = {}) {
    const {
      method = 'GET',
      body,
      auth = true,
      key = auth ? connection && connection.key : '',
      timeout = 12000,
      headers: extraHeaders = {}
    } = options;
    const targetUrl = serverUrl || (connection && connection.serverUrl);
    if (!targetUrl) throw new Core.HomeTunesError('no_server', 'Connect to HomeTunes first.');
    if (auth && !key) throw new Core.HomeTunesError('unauthorized', 'This phone is not paired with HomeTunes.', 401);
    const route = await prepareRoute(targetUrl);
    const base = route.base;
    const headers = { Accept: 'application/json', ...extraHeaders };
    if (auth && key) headers.Authorization = `Bearer ${key}`;
    if (body !== undefined) headers['Content-Type'] = 'application/json';

    // Inside the Android shell the browser fetch is replaced by CapacitorHttp,
    // which has no CORS or mixed-content restrictions. Calling the plugin
    // directly also gives us real connect/read timeouts and parsed JSON.
    if (nativeHttp()) {
      const response = await nativeRequest(`${base}/api/v1${path}`, {
        method,
        headers,
        body,
        responseType: 'json',
        timeout
      });
      const status = Number(response && response.status) || 0;
      const text = errorText(response && response.data);
      if (status < 200 || status >= 300) {
        throw Core.parseErrorBody(status, text, headerValue(response && response.headers, 'retry-after'));
      }
      if (status === 204 || !text) return null;
      if (response.data && typeof response.data === 'object') return response.data;
      try {
        return JSON.parse(text);
      } catch {
        throw new Core.HomeTunesError('bad_response', 'That address answered, but not like HomeTunes.', status);
      }
    }

    const controller = new AbortController();
    const timer = timeout > 0 ? setTimeout(() => controller.abort(), timeout) : 0;
    let response;
    try {
      response = await fetch(`${base}/api/v1${path}`, {
        method,
        headers,
        body: body !== undefined ? JSON.stringify(body) : undefined,
        signal: controller.signal,
        cache: 'no-store'
      });
    } catch (error) {
      clearTimeout(timer);
      if (error && error.name === 'AbortError') {
        throw new Core.HomeTunesError('timeout', 'HomeTunes took too long to answer. Check that the PC is awake and the server is running.', 0);
      }
      throw new Core.HomeTunesError('network', 'Could not reach HomeTunes. Check that the PC is awake and on the same Wi-Fi or Tailscale network.', 0);
    }
    let text = '';
    try { text = await response.text(); } finally { clearTimeout(timer); }
    if (!response.ok) {
      const error = Core.parseErrorBody(response.status, text, response.headers.get('Retry-After'));
      throw error;
    }
    if (!text) return null;
    try {
      return JSON.parse(text);
    } catch {
      throw new Core.HomeTunesError('bad_response', 'That address answered, but not like HomeTunes.', response.status);
    }
  }

  // ------------------------------------------------------------ library

  function trackFromSong(song, existing = null) {
    const title = song.title || 'Untitled';
    const extension = song.mime === 'audio/mp4' ? 'm4a' : 'mp3';
    const cachedCover = coverUrls.get(song.id) || '';
    const track = {
      id: song.id,
      path: song.id,
      filename: `${title}.${extension}`,
      title,
      artist: song.artist || 'Unknown artist',
      album: song.album || '',
      album_artist: song.album_artist || '',
      composer: '',
      track: song.track ?? null,
      disc: song.disc ?? null,
      year: song.year ?? null,
      genre: song.genre || '',
      duration: Number(song.duration_ms) > 0 ? Number(song.duration_ms) / 1000 : 0,
      duration_ms: Number(song.duration_ms) || 0,
      mime: song.mime || 'audio/mpeg',
      size: Number(song.size) || 0,
      has_cover: Boolean(song.has_cover),
      url: '',
      artwork: cachedCover,
      artworkLoaded: !song.has_cover || Boolean(cachedCover),
      searchIndexed: true,
      recommendationIndexed: true,
      serverSong: true
    };
    if (existing) {
      track.addedAt = existing.addedAt;
      track.infoPromise = existing.infoPromise;
      track.artwork = existing.artwork || cachedCover;
      track.artworkLoaded = existing.artworkLoaded || !song.has_cover || Boolean(cachedCover);
    }
    return track;
  }

  async function syncLibrary() {
    if (!connection) throw new Core.HomeTunesError('no_server', 'Connect to HomeTunes first.');
    if (!connected) throw new Core.HomeTunesError('network', 'HomeTunes is not connected right now.', 0);
    const limit = 1000;
    const songs = [];
    let total = 0;
    let version = 0;
    for (let offset = 0; ; ) {
      const page = await request(connection.serverUrl, `/songs?offset=${offset}&limit=${limit}`);
      if (!page || !Array.isArray(page.songs)) throw new Core.HomeTunesError('bad_response', 'HomeTunes sent an unexpected library response.');
      total = Number(page.total) || 0;
      version = Number(page.library_version) || version;
      songs.push(...page.songs);
      offset += page.songs.length;
      if (!page.songs.length || offset >= total) break;
      if (offset > 1000000) break;
    }
    songIndex.clear();
    const tracks = [];
    for (const song of songs) {
      if (!song || typeof song.id !== 'string') continue;
      songIndex.set(song.id, song);
      tracks.push(trackFromSong(song));
    }
    libraryVersion = version;
    libraryTotal = tracks.length;
    updateSettingsUI();
    return { total: libraryTotal, library_version: version, tracks };
  }

  async function searchSongs(query, offset = 0, limit = 100) {
    const params = new URLSearchParams({ q: String(query || ''), offset: String(offset), limit: String(limit) });
    return request(connection && connection.serverUrl, `/search?${params.toString()}`);
  }

  // Android's WebView opens only 6 connections to the server. Covers may use 2.
  const coverQueue = Core.createLimiter(2);

  // Downloads a cover into the browser cache. Resolves false on error/timeout.
  function loadCover(url) {
    return new Promise(resolve => {
      const image = new Image();
      const done = ok => { clearTimeout(timer); image.onload = image.onerror = null; if (!ok) image.src = ''; resolve(ok); };
      const timer = setTimeout(done, 15000, false);
      image.onload = () => done(true);
      image.onerror = () => done(false);
      image.src = url;
    });
  }

  function getTrackInfo(songId) {
    const song = songIndex.get(String(songId));
    const fallbackDuration = song && Number(song.duration_ms) > 0 ? Number(song.duration_ms) / 1000 : undefined;
    if (!song || !song.has_cover) return Promise.resolve({ artwork: '', duration: fallbackDuration });
    if (!connection || !connection.key) return Promise.resolve({ artwork: '', duration: fallbackDuration });
    const route = serverRoute(connection.serverUrl);
    // Covers are restored after a route change by music.js. While the relay is
    // not ready there is no usable cover URL, so do not cache a broken one.
    if (!route.ready) return Promise.resolve({ artwork: '', duration: fallbackDuration });
    const cached = coverUrls.get(song.id);
    if (cached) return Promise.resolve({ artwork: cached, duration: fallbackDuration });
    // size= asks for a thumbnail; an older server ignores it and sends the original.
    const media = mediaUrlForRoute(route, `/songs/${encodeURIComponent(song.id)}/cover`);
    const url = `${media}${media.includes('?') ? '&' : '?'}size=512`;
    return coverQueue(() => loadCover(url)).then(ok => {
      if (!ok) return { artwork: '', duration: fallbackDuration };
      coverUrls.set(song.id, url);
      while (coverUrls.size > 600) coverUrls.delete(coverUrls.keys().next().value);
      return { artwork: url, duration: fallbackDuration };
    });
  }

  async function getStreamUrl(songId) {
    const id = String(songId);
    // A plain progressive HTTP URL lets <audio> start after the first few
    // kilobytes and seek with Range requests. The old blob path downloaded
    // and base64-decoded the entire song before playback could begin, which
    // made Next/Previous feel frozen on the phone.
    // Wait for the built-in Tailscale node/relay before handing out the URL.
    const route = await prepareRoute(connection && connection.serverUrl);
    return mediaUrlForRoute(route, `/songs/${encodeURIComponent(id)}/stream`);
  }

  // <audio> reports every failure (401, 404, no route) as an unplayable format.
  // Ask for the first bytes of the same URL to find out what really happened.
  async function explainStreamError(songId) {
    try {
      const url = await getStreamUrl(songId);
      const headers = { Range: 'bytes=0-1' };
      let status;
      if (nativeHttp()) {
        const response = await nativeRequest(url, { headers, responseType: 'blob', timeout: 15000 });
        status = Number(response && response.status) || 0;
      } else {
        status = (await fetch(url, { headers, cache: 'no-store' })).status;
      }
      if (status === 200 || status === 206) return 'The server sent this song, but the phone player could not play it';
      if (status === 401) return 'HomeTunes refused the song key. Rebuild and restart HomeTunes.exe, or pair again';
      if (status === 404) return 'HomeTunes cannot find this song. Press Rescan on the PC';
      return `HomeTunes could not send this song (error ${status})`;
    } catch (error) {
      return (error && error.message) || 'Could not reach HomeTunes to play this song';
    }
  }

  function clearMediaCaches() {
    coverUrls.clear();
    songIndex.clear();
  }

  // ------------------------------------------------------------ settings UI

  function updateSettingsUI() {
    const address = connection ? Core.hostPort(connection.serverUrl) : '';
    if (ui.settingsServerStatus) {
      if (connected) {
        const version = serverInfo && serverInfo.version ? ` \u00b7 HomeTunes ${serverInfo.version}` : '';
        ui.settingsServerStatus.textContent = `Connected to ${address}${version}`;
      } else {
        ui.settingsServerStatus.textContent = connection ? `Not connected \u00b7 ${address}` : 'Not connected';
      }
    }
    if (ui.settingsLibraryStatus) {
      ui.settingsLibraryStatus.textContent = libraryTotal
        ? `${libraryTotal} ${libraryTotal === 1 ? 'song' : 'songs'} on HomeTunes${libraryVersion ? ` \u00b7 library v${libraryVersion}` : ''}`
        : 'Check HomeTunes for new or removed songs';
    }
    if (ui.settingsPairingStatus) {
      ui.settingsPairingStatus.textContent = connected
        ? `Paired as ${connection.deviceName}`
        : connection ? 'Not connected to the paired server' : 'Not paired with a server';
    }
    if (ui.settingsFolderButton) ui.settingsFolderButton.textContent = connected ? 'Change' : 'Connect';
    if (ui.settingsPairButton) ui.settingsPairButton.textContent = connected ? 'Unpair' : 'Pair';

    const tailscaleSupported = Boolean(tailscalePlugin());
    if (ui.settingsTailscaleRow) ui.settingsTailscaleRow.classList.toggle('hidden', !tailscaleSupported);
    if (ui.settingsTailscaleAuthRow) ui.settingsTailscaleAuthRow.classList.toggle('hidden', !tailscaleSupported);
    if (tailscaleSupported) {
      if (ui.settingsTailscaleStatus) ui.settingsTailscaleStatus.textContent = tailscaleStatusText();
      if (ui.settingsTailscaleToggle) {
        ui.settingsTailscaleToggle.textContent = tailscaleEnabled ? 'Turn off' : 'Turn on';
        ui.settingsTailscaleToggle.setAttribute('aria-pressed', String(tailscaleEnabled));
        ui.settingsTailscaleToggle.disabled = tailscaleToggleBusy;
      }
      if (ui.settingsTailscaleAuthStatus) ui.settingsTailscaleAuthStatus.textContent = tailscaleAuthText();
      if (ui.settingsTailscaleSignIn) {
        ui.settingsTailscaleSignIn.disabled = tailscaleToggleBusy || (tailscaleEnabled && tailscaleStatus.connected && tailscaleStatus.signedIn);
      }
      if (ui.settingsTailscaleSignOut) {
        ui.settingsTailscaleSignOut.disabled = tailscaleToggleBusy || !tailscaleEnabled;
      }
    }

    if (ui.aboutVersion) ui.aboutVersion.textContent = `v${APP_VERSION}`;
    if (ui.aboutMeta) {
      const native = Boolean(window.Capacitor && window.Capacitor.isNativePlatform && window.Capacitor.isNativePlatform());
      ui.aboutMeta.textContent = native ? 'Android \u00b7 HomeTunes client' : 'Web \u00b7 HomeTunes client';
    }
    updatePairingTailscaleUI();
  }

  function setLibraryMeta(meta = {}) {
    if (Number.isFinite(Number(meta.count))) libraryTotal = Number(meta.count);
    if (Number.isFinite(Number(meta.version)) && Number(meta.version) > 0) libraryVersion = Number(meta.version);
    updateSettingsUI();
  }

  // ------------------------------------------------------------ pairing screen

  function fillPairingFields({ serverUrl, code } = {}) {
    if (ui.pairingServer && serverUrl) ui.pairingServer.value = serverUrl;
    if (ui.pairingCode && typeof code === 'string') ui.pairingCode.value = code;
    if (ui.pairingDevice && !ui.pairingDevice.value) ui.pairingDevice.value = readDeviceName();
    if (ui.pairingServer && !ui.pairingServer.value && connection) ui.pairingServer.value = connection.serverUrl;
  }

  function setPairingError(message) {
    if (!ui.pairingError) return;
    ui.pairingError.textContent = message || '';
    ui.pairingError.classList.toggle('show', Boolean(message));
  }

  function stopPairCooldown() {
    clearInterval(pairCooldownTimer);
    pairCooldownTimer = 0;
    pairCooldownLeft = 0;
    if (ui.pairingSubmit) {
      ui.pairingSubmit.disabled = false;
      ui.pairingSubmit.textContent = 'Pair & connect';
    }
  }

  function startPairCooldown(seconds) {
    stopPairCooldown();
    pairCooldownLeft = Math.max(1, Math.ceil(Number(seconds) || 60));
    const tick = () => {
      if (pairCooldownLeft <= 0) { stopPairCooldown(); setPairingError(''); return; }
      if (ui.pairingSubmit) {
        ui.pairingSubmit.disabled = true;
        ui.pairingSubmit.textContent = `Try again in ${pairCooldownLeft}s`;
      }
      setPairingError(`Too many wrong codes. A new code was generated. Wait ${pairCooldownLeft}s, then enter the new code shown in HomeTunes.`);
      pairCooldownLeft--;
    };
    tick();
    pairCooldownTimer = setInterval(tick, 1000);
  }

  /**
   * mode: 'pair' (address/code form) or 'offline' (retry the saved key).
   */
  function openPairing({ mode = 'pair', allowBack = false, title, message, kicker, serverUrl, code } = {}) {
    if (!ui.pairingScreen) return;
    pairingAllowBack = Boolean(allowBack);
    stopPairCooldown();
    setPairingError('');
    ui.pairingScreen.classList.remove('hidden');
    ui.pairingScreen.classList.toggle('offline', mode === 'offline');
    if (ui.pairingKicker) ui.pairingKicker.textContent = kicker || (mode === 'offline' ? 'CONNECTION LOST' : 'HOMETUNES');
    if (ui.pairingTitle) ui.pairingTitle.textContent = title || (mode === 'offline' ? 'HomeTunes is out of reach' : 'Connect to your music');
    if (ui.pairingMessage) {
      ui.pairingMessage.textContent = message || (mode === 'offline'
        ? 'This phone is still paired, but it could not reach HomeTunes. Make sure the PC is awake, HomeTunes is running, and this phone is on the same Wi-Fi or Tailscale network.'
        : 'Start HomeTunes on your PC, then enter the server address and 6-digit pairing code shown in its window.');
    }
    if (ui.pairingLater) ui.pairingLater.classList.toggle('hidden', !pairingAllowBack);
    if (ui.pairingRetry) ui.pairingRetry.classList.toggle('hidden', mode !== 'offline');
    updatePairingTailscaleUI();
    fillPairingFields({ serverUrl, code });
    requestAnimationFrame(() => {
      if (mode === 'offline') ui.pairingRetry?.focus();
      else if (!ui.pairingServer.value) ui.pairingServer.focus();
      else if (!ui.pairingCode.value) ui.pairingCode.focus();
      else ui.pairingSubmit?.focus();
    });
  }

  function closePairing() {
    if (!ui.pairingScreen) return;
    stopPairCooldown();
    ui.pairingScreen.classList.add('hidden');
    setPairingError('');
  }

  function onPairingUriInput() {
    const value = (ui.pairingUri && ui.pairingUri.value || '').trim();
    if (!value) return;
    try {
      const parsed = Core.parsePairingUri(value);
      if (ui.pairingServer) ui.pairingServer.value = parsed.serverUrl;
      if (ui.pairingCode && parsed.code) ui.pairingCode.value = parsed.code;
      setPairingError('');
    } catch (error) {
      setPairingError(error.message || 'That pairing link is not valid.');
    }
  }

  async function pairAndConnect({ serverUrl, code, deviceName }) {
    const normalizedServer = Core.normalizeServerUrl(serverUrl);
    const normalizedCode = Core.normalizePairingCode(code);
    const name = String(deviceName || '').trim().slice(0, 80) || readDeviceName();
    if (!Core.isValidPairingCode(normalizedCode)) {
      throw new Core.HomeTunesError('bad_request', 'Enter the 6-digit pairing code shown in the HomeTunes window.');
    }
    await prepareTailscaleForPairing(normalizedServer);
    let status;
    try {
      status = await request(normalizedServer, '/status', { auth: false, timeout: 8000 });
    } catch (error) {
      if (error && error.code === 'tailscale_login' && tailscalePlugin()) {
        void signInTailscale();
        throw tailscalePairingSignInError();
      }
      throw error;
    }
    if (!status || status.name !== 'HomeTunes') {
      throw new Core.HomeTunesError('bad_response', 'That address answered, but it is not HomeTunes. Check the address and port on your PC.');
    }
    if (status.paired) {
      throw new Core.HomeTunesError('already_paired', 'This server is already paired with a phone. Remove the phone before pairing another.', 409);
    }
    const result = await request(normalizedServer, '/pair', {
      method: 'POST',
      auth: false,
      body: { code: normalizedCode, device_name: name },
      timeout: 10000
    });
    if (!result || typeof result.key !== 'string' || result.key.length < 16) {
      throw new Core.HomeTunesError('bad_response', 'HomeTunes did not return a pairing key.');
    }
    const previous = connection;
    if (previous && previous.serverUrl !== normalizedServer) {
      // Release the old PC so it does not stay stuck on "Paired" with this phone.
      try {
        await request(previous.serverUrl, '/pair', { method: 'DELETE', key: previous.key, timeout: 4000 });
      } catch {}
    }
    saveDeviceName(name);
    saveConnection({ serverUrl: normalizedServer, key: result.key, deviceName: name, pairedAt: Date.now() });
    serverInfo = { ...status, paired: true };
    connected = true;
    libraryVersion = 0;
    libraryTotal = 0;
    closePairing();
    updateSettingsUI();
    refreshEffectiveRoute();
    emit('hometunes:connected', { serverUrl: normalizedServer, deviceName: name });
  }

  async function handlePairingSubmit(event) {
    event.preventDefault();
    if (pairCooldownLeft > 0) return;
    const serverInput = ui.pairingServer ? ui.pairingServer.value : '';
    const codeInput = ui.pairingCode ? ui.pairingCode.value : '';
    let serverUrl;
    try {
      const uriValue = ui.pairingUri ? ui.pairingUri.value.trim() : '';
      if (uriValue && !serverInput.trim()) {
        const parsed = Core.parsePairingUri(uriValue);
        serverUrl = parsed.serverUrl;
        if (!codeInput.trim()) ui.pairingCode.value = parsed.code;
      } else {
        serverUrl = Core.normalizeServerUrl(serverInput || uriValue);
      }
    } catch (error) {
      setPairingError(error.message || 'Enter the HomeTunes address shown on your PC.');
      return;
    }
    setPairingError('');
    if (ui.pairingSubmit) { ui.pairingSubmit.disabled = true; ui.pairingSubmit.textContent = 'Pairing\u2026'; }
    try {
      await pairAndConnect({
        serverUrl,
        code: ui.pairingCode ? ui.pairingCode.value : '',
        deviceName: ui.pairingDevice ? ui.pairingDevice.value : ''
      });
    } catch (error) {
      if (ui.pairingSubmit) { ui.pairingSubmit.disabled = false; ui.pairingSubmit.textContent = 'Pair & connect'; }
      if (error && error.code === 'too_many_attempts') {
        if (ui.pairingCode) ui.pairingCode.value = '';
        startPairCooldown(error.retryAfter || 60);
      } else {
        setPairingError(Core.friendlyPairingError(error));
        if (error && error.code === 'invalid_code' && ui.pairingCode) { ui.pairingCode.focus(); ui.pairingCode.select?.(); }
      }
      if (error && error.code === 'network') {
        // Keep what was typed so a small address typo is easy to fix.
        if (ui.pairingServer) ui.pairingServer.value = serverUrl;
      }
    }
  }

  function onAuthLost(message) {
    if (!connection) return;
    const wasConnected = connected;
    connected = false;
    serverInfo = null;
    updateSettingsUI();
    if (wasConnected) emit('hometunes:disconnected', { reason: 'unauthorized' });
    stopPairCooldown();
    setPairingError('');
    openPairing({
      mode: 'pair',
      allowBack: false,
      kicker: 'PAIR AGAIN',
      title: 'Pair this phone again',
      message: message || 'HomeTunes does not recognize this phone anymore. Press Remove Phone in the HomeTunes window, then enter the new 6-digit code shown there.'
    });
  }

  // ------------------------------------------------------------ connection checks

  async function verifyConnection({ resolving = false, keepPairingOpen = false } = {}) {
    if (!connection) {
      if (resolving) resolveReady({ connected: false });
      return false;
    }
    updateSettingsUI();
    if (ui.settingsServerStatus) ui.settingsServerStatus.textContent = 'Connecting\u2026';
    try {
      const status = await request(connection.serverUrl, '/status', { auth: false, timeout: 6500 });
      if (!status || status.name !== 'HomeTunes') {
        throw new Core.HomeTunesError('bad_response', 'That address answered, but it is not HomeTunes. Check that HomeTunes is running on your PC.', 0);
      }
      serverInfo = status;
      if (!status.paired) {
        throw new Core.HomeTunesError('unpaired', 'HomeTunes is waiting for a phone to pair.', 409);
      }
      await request(connection.serverUrl, '/songs?offset=0&limit=1', { auth: true, timeout: 8000 });
      connected = true;
      updateSettingsUI();
      refreshEffectiveRoute();
      if (!keepPairingOpen && ui.pairingScreen && !ui.pairingScreen.classList.contains('hidden')) closePairing();
      if (resolving) resolveReady({ connected: true });
      return true;
    } catch (error) {
      connected = false;
      serverInfo = null;
      updateSettingsUI();
      if (error && (error.code === 'unauthorized' || error.code === 'unpaired')) {
        stopPairCooldown();
        openPairing({
          mode: 'pair',
          allowBack: false,
          kicker: 'PAIR AGAIN',
          title: error.code === 'unpaired' ? 'HomeTunes is waiting for a phone' : 'Pair this phone again',
          message: error.code === 'unpaired'
            ? 'This phone is not paired with HomeTunes anymore. Enter the new 6-digit code shown in the HomeTunes window on your PC.'
            : 'HomeTunes does not recognize this phone anymore. Press Remove Phone in the HomeTunes window, then enter the new 6-digit code shown there.',
          serverUrl: connection.serverUrl
        });
        if (resolving) resolveReady({ connected: false });
        return false;
      }
      const tailscaleIssue = error && (error.code === 'tailscale_login' || error.code === 'tailscale_unavailable');
      openPairing({
        mode: 'offline',
        allowBack: true,
        title: tailscaleIssue
          ? (error.code === 'tailscale_login' ? 'Sign in to Tailscale' : 'Built-in Tailscale is not ready')
          : 'HomeTunes is out of reach',
        message: tailscaleIssue
          ? error.message
          : error && error.code === 'bad_response'
            ? 'That address answered, but it is not HomeTunes. Check the server address in Settings, or start HomeTunes on your PC.'
            : 'This phone is still paired, but it could not reach HomeTunes. Make sure the PC is awake, HomeTunes is running, and this phone is on the same Wi-Fi or Tailscale network.'
      });
      if (resolving) resolveReady({ connected: false });
      return false;
    }
  }

  async function retryConnection() {
    if (!connection) { openPairing({ mode: 'pair', allowBack: false }); return; }
    if (ui.pairingRetry) { ui.pairingRetry.disabled = true; ui.pairingRetry.textContent = 'Checking\u2026'; }
    const ok = await verifyConnection();
    if (ui.pairingRetry) { ui.pairingRetry.disabled = false; ui.pairingRetry.textContent = 'Try again'; }
    if (ok) emit('hometunes:connected', { serverUrl: connection.serverUrl, deviceName: connection.deviceName, reconnected: true });
  }

  async function unpairCurrent({ remote = true } = {}) {
    const previous = connection;
    saveConnection(null);
    connected = false;
    serverInfo = null;
    libraryVersion = 0;
    libraryTotal = 0;
    lastEffectiveBase = '';
    coverUrls.clear();
    updateSettingsUI();
    emit('hometunes:disconnected', { reason: 'unpaired' });
    let remoteOk = true;
    if (remote && previous) {
      try {
        // Keep the relay target until the DELETE has gone through, then close
        // the relay target so it can never be used for an unpaired server.
        await request(previous.serverUrl, '/pair', { method: 'DELETE', key: previous.key, timeout: 5000 });
      } catch {
        remoteOk = false;
      }
    }
    await clearTailscaleTarget();
    return remoteOk;
  }

  // ------------------------------------------------------------ app updates

  function showAppToast(message, duration = 2600) {
    try {
      if (typeof window.showToast === 'function') {
        window.showToast(message, duration);
        return;
      }
    } catch {}
    if (ui.updateStatus) ui.updateStatus.textContent = message;
  }

  function isNewerVersion(version) {
    if (Updates) return Updates.isNewer(version);
    return Core.compareVersions(version, APP_VERSION) > 0;
  }

  function setUpdateProgress(percent, visible) {
    if (!ui.updateSheetProgress || !ui.updateSheetProgressFill || !ui.updateProgressLabel) return;
    ui.updateSheetProgress.hidden = !visible;
    ui.updateProgressLabel.hidden = !visible;
    ui.updateProgressLabel.classList.remove('is-note');
    if (!visible) {
      ui.updateSheetProgressFill.style.width = '0%';
      ui.updateSheetProgress.removeAttribute('aria-valuenow');
      return;
    }
    const value = Math.max(0, Math.min(100, Number(percent) || 0));
    ui.updateSheetProgressFill.style.width = `${value}%`;
    ui.updateSheetProgress.setAttribute('aria-valuenow', String(Math.round(value)));
    ui.updateProgressLabel.textContent =
      value >= 100 ? 'Opening the installer\u2026' : `Downloading\u2026 ${Math.round(value)}%`;
  }

  /** Leave a readable explanation in the sheet when Android refuses the APK. */
  function showUpdateNote(text) {
    if (!ui.updateSheetProgress || !ui.updateProgressLabel) return;
    ui.updateSheetProgress.hidden = true;
    ui.updateProgressLabel.hidden = false;
    ui.updateProgressLabel.textContent = text;
    ui.updateProgressLabel.classList.add('is-note');
  }

  function renderUpdateStatus() {
    if (ui.autoUpdateToggle) {
      ui.autoUpdateToggle.checked = Updates ? Updates.isAutoCheckEnabled() : true;
    }
    if (ui.checkUpdatesButton) {
      ui.checkUpdatesButton.textContent = 'Check';
      ui.checkUpdatesButton.disabled = checkingUpdate;
    }
    if (!ui.updateStatus) return;
    const base = `Version ${APP_VERSION}`;

    if (checkingUpdate) {
      ui.updateStatus.textContent = 'Checking for updates\u2026';
      return;
    }
    if (updateRelease && isNewerVersion(updateRelease.version)) {
      ui.updateStatus.textContent = `${base} \u00b7 ${updateRelease.version} available`;
      if (ui.checkUpdatesButton) ui.checkUpdatesButton.textContent = 'Update';
      return;
    }
    if (updateError) {
      ui.updateStatus.textContent = `${base} \u00b7 ${updateError}`;
      return;
    }
    ui.updateStatus.textContent = updateChecked ? `${base} \u00b7 up to date` : base;
  }

  function renderUpdateBar() {
    if (!ui.updateBar) return;
    const show =
      Boolean(updateRelease) &&
      isNewerVersion(updateRelease.version) &&
      !(Updates && Updates.isDismissed(updateRelease.version));
    ui.updateBar.hidden = !show;
    if (!show) return;
    if (ui.updateBarTitle) ui.updateBarTitle.textContent = 'Update available';
    if (ui.updateBarNote) {
      ui.updateBarNote.textContent = updateRelease.apkUrl
        ? `MyMusic ${updateRelease.version} \u00b7 tap to install`
        : `MyMusic ${updateRelease.version} \u00b7 tap for details`;
    }
  }

  function renderUpdateSheet() {
    if (!updateRelease) return;
    if (ui.updateVersion) ui.updateVersion.textContent = `MyMusic ${updateRelease.version}`;
    const bits = [];
    if (updateRelease.publishedAt) {
      const date = new Date(updateRelease.publishedAt);
      if (!Number.isNaN(date.getTime())) {
        bits.push(
          date.toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })
        );
      }
    }
    bits.push(`you have ${APP_VERSION}`);
    if (ui.updateMeta) ui.updateMeta.textContent = bits.join(' \u00b7 ');
    if (ui.updateNotes) {
      ui.updateNotes.textContent = Updates ? Updates.notesText(updateRelease.notes) : String(updateRelease.notes || '');
    }
    if (ui.updateInstallLabel) ui.updateInstallLabel.textContent = 'Install update';
    if (ui.updateInstall) ui.updateInstall.disabled = false;
    setUpdateProgress(0, false);
  }

  function openUpdateSheet() {
    if (!updateRelease || !ui.updateSheet || updateSheetOpen) return;
    updateSheetOpen = true;
    clearTimeout(updateCloseTimer);
    renderUpdateSheet();
    ui.updateSheet.hidden = false;
    if (ui.updateBackdrop) ui.updateBackdrop.hidden = false;
    requestAnimationFrame(() => {
      if (ui.updateSheet) ui.updateSheet.classList.add('is-open');
      if (ui.updateBackdrop) ui.updateBackdrop.classList.add('is-open');
    });
  }

  function closeUpdateSheet() {
    if (!updateSheetOpen || !ui.updateSheet) return;
    updateSheetOpen = false;
    ui.updateSheet.classList.remove('is-open');
    if (ui.updateBackdrop) ui.updateBackdrop.classList.remove('is-open');
    if (!installingUpdate) setUpdateProgress(0, false);
    const finish = () => {
      if (updateSheetOpen || !ui.updateSheet) return;
      ui.updateSheet.hidden = true;
      if (ui.updateBackdrop) ui.updateBackdrop.hidden = true;
    };
    if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) finish();
    else updateCloseTimer = setTimeout(finish, 300);
  }

  function dismissUpdate() {
    if (!updateRelease) return;
    if (Updates) Updates.dismissRelease(updateRelease.version);
    if (ui.updateBar) ui.updateBar.hidden = true;
  }

  async function checkUpdates({ auto = false } = {}) {
    if (!Updates) {
      updateChecked = true;
      updateError = 'update checks are unavailable';
      renderUpdateStatus();
      if (!auto) showAppToast('Update checks are unavailable.', 2600);
      return;
    }
    if (checkingUpdate) return;
    if (auto && !Updates.isAutoCheckEnabled()) return;

    checkingUpdate = true;
    renderUpdateStatus();
    try {
      const result = await Updates.checkForUpdates({ force: !auto });
      updateChecked = true;
      updateRelease = result.release;
      updateError = result.ok ? null : result.error;
    } catch {
      updateChecked = true;
      updateError = 'could not check';
    } finally {
      checkingUpdate = false;
    }

    renderUpdateBar();
    renderUpdateStatus();

    if (auto) return;
    if (updateRelease && isNewerVersion(updateRelease.version)) {
      openUpdateSheet();
      return;
    }
    showAppToast(updateError || 'MyMusic is up to date.', updateError ? 3200 : 2000);
  }

  async function installUpdate() {
    if (installingUpdate || !updateRelease) return;
    if (!Updates) {
      showUpdateNote('In-app updates are not available in this build.');
      return;
    }
    installingUpdate = true;
    if (ui.updateInstall) ui.updateInstall.disabled = true;
    setUpdateProgress(0, true);

    try {
      const result = await Updates.installRelease(updateRelease, {
        onProgress: (percent) => setUpdateProgress(percent, true)
      });

      if (
        result.mode === 'permission' ||
        result.mode === 'blocked' ||
        result.mode === 'unavailable' ||
        result.mode === 'none'
      ) {
        setUpdateProgress(0, false);
        showUpdateNote(result.error);
        showAppToast(result.error, 8000);
        return;
      }

      if (result.mode === 'native' && result.started) {
        setUpdateProgress(100, true);
        showAppToast('Downloaded. Confirm the install prompt.', 4200);
        return;
      }

      const message = result.error || 'Could not start the update.';
      setUpdateProgress(0, false);
      showUpdateNote(message);
      showAppToast(message, 5200);
    } finally {
      installingUpdate = false;
      if (ui.updateInstall) ui.updateInstall.disabled = false;
    }
  }

  function initUpdates() {
    renderUpdateStatus();
    if (!Updates) return;

    // Show the last known result immediately (usually cached from the previous
    // launch), then confirm with the network a moment later.
    const cached = Updates.cachedRelease();
    if (cached && isNewerVersion(cached.version)) {
      updateRelease = cached;
      updateChecked = true;
      renderUpdateBar();
      renderUpdateStatus();
    }
    if (Updates.isAutoCheckEnabled()) {
      setTimeout(() => { void checkUpdates({ auto: true }); }, 1400);
    }
  }

  // ------------------------------------------------------------ native shell

  function minimizeApp() {
    try {
      const plugin = window.Capacitor && window.Capacitor.Plugins && window.Capacitor.Plugins.App;
      if (plugin && typeof plugin.minimizeApp === 'function') { plugin.minimizeApp(); return; }
    } catch {}
    if (window.matchMedia('(display-mode: standalone)').matches) window.close();
  }

  function openPairingFromLink(parsed) {
    if (!parsed) return;
    const hasSaved = Boolean(connection);
    openPairing({
      mode: 'pair',
      allowBack: hasSaved,
      title: hasSaved ? 'Connect to HomeTunes' : 'Connect to your music',
      message: hasSaved
        ? 'A pairing link was received. Enter the new 6-digit code, or confirm the details below, to pair with this PC. Pairing a different PC replaces this connection on your phone.'
        : undefined,
      serverUrl: parsed.serverUrl,
      code: parsed.code
    });
  }

  function parsePairingLink(value) {
    if (!value) return null;
    try { return Core.parsePairingUri(value); } catch { return null; }
  }

  function handleNativeBack() {
    // The pairing screen is a modal: consume Back while it is up, and only
    // close it when returning to the app behind it makes sense.
    if (ui.pairingScreen && !ui.pairingScreen.classList.contains('hidden')) {
      if (pairingAllowBack) closePairing();
      return;
    }
    const handled = typeof window.handleMyMusicBack === 'function' ? window.handleMyMusicBack() : false;
    if (!handled) minimizeApp();
  }

  async function configureNativeShell() {
    const cap = window.Capacitor;
    if (!cap || typeof cap.isNativePlatform !== 'function' || !cap.isNativePlatform()) return;
    try {
      const statusBar = cap.Plugins && cap.Plugins.StatusBar;
      if (statusBar) {
        await statusBar.setOverlaysWebView?.({ overlay: false });
        await statusBar.setBackgroundColor?.({ color: '#0b0b0e' });
        await statusBar.setStyle?.({ style: 'DARK' });
      }
    } catch {}
    try {
      const app = cap.Plugins && cap.Plugins.App;
      if (app && typeof app.addListener === 'function') {
        app.addListener('backButton', handleNativeBack);
        // The QR code in HomeTunes opens hometunes://pair?host=...&port=...&code=...
        app.addListener('appUrlOpen', (event) => {
          const parsed = parsePairingLink(event && event.url);
          if (parsed) openPairingFromLink(parsed);
        });
        // Status events can arrive while the browser is open for Tailscale
        // sign-in or while the app is in the background; refresh on return.
        app.addListener('appStateChange', (state) => {
          if (state && state.isActive) void refreshTailscaleStatus();
        });
      }
    } catch {}
  }

  async function readLaunchPairing() {
    try {
      const app = window.Capacitor && window.Capacitor.Plugins && window.Capacitor.Plugins.App;
      if (!app || typeof app.getLaunchUrl !== 'function') return null;
      const launch = await app.getLaunchUrl();
      return parsePairingLink(launch && launch.url);
    } catch {
      return null;
    }
  }

  // ------------------------------------------------------------ wiring

  function bindUi() {
    if (ui.pairingForm) ui.pairingForm.addEventListener('submit', handlePairingSubmit);
    if (ui.pairingRetry) ui.pairingRetry.addEventListener('click', retryConnection);
    if (ui.pairingLater) ui.pairingLater.addEventListener('click', () => { if (pairingAllowBack) closePairing(); });
    if (ui.pairingUri) {
      ui.pairingUri.addEventListener('input', onPairingUriInput);
      ui.pairingUri.addEventListener('change', onPairingUriInput);
    }
    if (ui.pairingCode) {
      ui.pairingCode.addEventListener('input', () => {
        // Keep digits and a single optional space; the server accepts "123 456".
        const cleaned = ui.pairingCode.value.replace(/[^\d\s]/g, '').replace(/\s+/g, ' ').slice(0, 7);
        if (cleaned !== ui.pairingCode.value) ui.pairingCode.value = cleaned;
        setPairingError('');
      });
    }
    if (ui.pairingServer) ui.pairingServer.addEventListener('input', () => setPairingError(''));

    if (ui.pairingTailscaleAction) ui.pairingTailscaleAction.addEventListener('click', () => {
      void signInTailscaleFromPairing();
    });

    if (ui.settingsFolderButton) ui.settingsFolderButton.addEventListener('click', () => {
      if (connected) {
        openPairing({
          mode: 'pair',
          allowBack: true,
          title: 'Connect to HomeTunes',
          message: 'Enter the address and 6-digit code from the HomeTunes window on your PC. Pairing a different PC replaces this connection on your phone.',
          serverUrl: connection ? connection.serverUrl : ''
        });
      } else if (connection) {
        retryConnection();
      } else {
        openPairing({ mode: 'pair', allowBack: true, title: 'Connect to your music' });
      }
    });

    if (ui.settingsPairButton) ui.settingsPairButton.addEventListener('click', async () => {
      if (!connection) {
        openPairing({ mode: 'pair', allowBack: true, title: 'Connect to your music', serverUrl: '' });
        return;
      }
      if (!window.confirm('Unpair this phone from HomeTunes? You will need a new 6-digit code from the PC to connect again.')) return;
      ui.settingsPairButton.disabled = true;
      const remoteOk = await unpairCurrent({ remote: true });
      ui.settingsPairButton.disabled = false;
      updateSettingsUI();
      openPairing({
        mode: 'pair',
        allowBack: true,
        kicker: 'UNPAIRED',
        title: 'This phone was unpaired',
        message: remoteOk
          ? 'HomeTunes generated a new 6-digit code. Enter it above to pair again.'
          : 'This phone forgot the connection. If HomeTunes still shows it as paired, press Remove Phone on the PC, then enter the new code here.',
        serverUrl: connection ? connection.serverUrl : ''
      });
    });

    if (ui.settingsTailscaleToggle) ui.settingsTailscaleToggle.addEventListener('click', () => {
      void setTailscaleEnabled(!tailscaleEnabled, { openLogin: true });
    });
    if (ui.settingsTailscaleSignIn) ui.settingsTailscaleSignIn.addEventListener('click', () => {
      void signInTailscale();
    });
    if (ui.settingsTailscaleSignOut) ui.settingsTailscaleSignOut.addEventListener('click', async () => {
      if (!window.confirm('Sign out of Tailscale on this phone? You will need to sign in again to reach HomeTunes away from home.')) return;
      await signOutTailscale();
    });

    if (ui.updateBarAction) ui.updateBarAction.addEventListener('click', openUpdateSheet);
    if (ui.updateBarDismiss) ui.updateBarDismiss.addEventListener('click', dismissUpdate);
    if (ui.updateSheetClose) ui.updateSheetClose.addEventListener('click', closeUpdateSheet);
    if (ui.updateLater) ui.updateLater.addEventListener('click', closeUpdateSheet);
    if (ui.updateBackdrop) ui.updateBackdrop.addEventListener('click', closeUpdateSheet);
    if (ui.updateInstall) ui.updateInstall.addEventListener('click', () => { void installUpdate(); });
    if (ui.checkUpdatesButton) ui.checkUpdatesButton.addEventListener('click', () => {
      if (updateRelease && isNewerVersion(updateRelease.version)) {
        openUpdateSheet();
        return;
      }
      void checkUpdates();
    });
    if (ui.autoUpdateToggle) ui.autoUpdateToggle.addEventListener('change', () => {
      const enabled = Boolean(ui.autoUpdateToggle.checked);
      if (Updates) Updates.setAutoCheckEnabled(enabled);
      showAppToast(enabled ? 'Update checks on.' : 'Update checks off.', 2000);
      if (enabled) void checkUpdates({ auto: true });
    });
    document.addEventListener('keydown', (event) => {
      if (event.key === 'Escape' && updateSheetOpen) closeUpdateSheet();
    });
  }

  async function init() {
    if (ui.aboutVersion) ui.aboutVersion.textContent = `v${APP_VERSION}`;
    updateSettingsUI();
    bindUi();
    initUpdates();
    void configureNativeShell();

    // Optional `?pairing=<encoded hometunes URI>`, `?server=&code=` links, or
    // a hometunes://pair launch URL on Android.
    const params = new URLSearchParams(location.search);
    let preset = null;
    try {
      if (params.get('pairing')) preset = Core.parsePairingUri(params.get('pairing'));
      else if (params.get('uri')) preset = Core.parsePairingUri(params.get('uri'));
      else if (params.get('server')) preset = { serverUrl: Core.normalizeServerUrl(params.get('server')), code: Core.normalizePairingCode(params.get('code') || '') };
    } catch {}
    if (!preset) preset = await readLaunchPairing();

    // Native Tailscale starts (when enabled) before any connection check, so a
    // saved 100.x server always waits for the node + relay instead of trying
    // the Tailscale address directly.
    await initTailscale();

    if (!connection) {
      openPairing({
        mode: 'pair',
        allowBack: false,
        title: 'Connect to your music',
        serverUrl: preset ? preset.serverUrl : '',
        code: preset ? preset.code : ''
      });
      appInitialized = true;
      resolveReady({ connected: false });
      return;
    }

    if (preset) {
      // Pairing links arrive from HomeTunes' QR code or a shared URL. Keep the
      // pre-filled pairing sheet open while the saved connection is checked
      // silently so the library behind it is ready if the user backs out.
      openPairingFromLink(preset);
      await verifyConnection({ resolving: true, keepPairingOpen: true });
      appInitialized = true;
      maybeAutoReconnect();
      return;
    }

    await verifyConnection({ resolving: true });
    appInitialized = true;
    maybeAutoReconnect();
  }

  // ------------------------------------------------------------ public bridge

  window.HomeTunes = {
    ready,
    version: APP_VERSION,
    isConnected: () => connected,
    getServerUrl: () => (connection ? connection.serverUrl : ''),
    getConnection: () => (connection ? { ...connection } : null),
    getServerInfo: () => (serverInfo ? { ...serverInfo } : null),
    getLibraryMeta: () => ({ count: libraryTotal, version: libraryVersion }),
    setLibraryMeta,
    status: (serverUrl) => request(Core.normalizeServerUrl(serverUrl), '/status', { auth: false, timeout: 8000 }),
    pair: pairAndConnect,
    unpair: unpairCurrent,
    verify: () => verifyConnection(),
    reconnect: () => (connection ? retryConnection() : openPairing({ mode: 'pair', allowBack: false })),
    openPairing: (options) => openPairing({ mode: 'pair', allowBack: true, ...options }),
    closePairing,
    syncLibrary,
    searchSongs,
    getTrackInfo,
    getStreamUrl,
    explainStreamError,
    isBuiltInTailscaleEnabled: () => Boolean(tailscalePlugin()) && tailscaleEnabled,
    getTailscaleStatus: () => ({ supported: Boolean(tailscalePlugin()), enabled: tailscaleEnabled, status: { ...tailscaleStatus, ips: [...tailscaleStatus.ips] } }),
    checkForUpdates: checkUpdates
  };

  // The desktop controller calls `window.player.*`; this is the mobile server
  // edition of that bridge.
  window.player = {
    ready,
    getTrackInfo: (songId) => getTrackInfo(songId),
    getTrackSearchInfo: () => Promise.resolve({}),
    chooseFolder: () => {
      openPairing({ mode: 'pair', allowBack: true, title: 'Connect to HomeTunes', message: 'Pair with the HomeTunes server on your PC to load its music library.' });
      return Promise.resolve(null);
    },
    scanFolder: () => syncLibrary().then((library) => library.tracks),
    getMiniMode: () => Promise.resolve(false),
    setMiniMode: (mini) => Promise.resolve(Boolean(mini)),
    setMiniQueue: () => Promise.resolve(),
    close: () => minimizeApp(),
    minimize: () => minimizeApp(),
    openDefaultApps: () => Promise.resolve(false)
  };

  init().catch((error) => {
    console.error('MyMusic initialization failed:', error);
    appInitialized = true;
    openPairing({ mode: 'pair', allowBack: false, title: 'Connect to your music' });
    resolveReady({ connected: false });
  });
})();
