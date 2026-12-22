// In-app update checks for MyMusic Mobile.
//
// Android has no updater service, so this does the same job by hand: read the
// latest GitHub release (with update.json as a fallback), compare versions,
// and hand the APK to the native MusicUpdater plugin, which downloads it with
// progress events and opens the system installer. The browser is never opened
// from here.
//
// This is the only network call in the app, it carries no identifiers, and it
// can be switched off in Settings.
(function () {
  'use strict';

  const config = window.MYMUSIC_CONFIG || {};
  const Core = window.HomeTunesCore || {};
  const APP_VERSION = config.APP_VERSION || '1.0.0';
  const STATE_KEY = 'mymusic.update.state.v1';
  const DISMISS_KEY = 'mymusic.update.dismissed.v1';
  const AUTO_KEY = 'mymusic.update.auto.v1';
  const FEED_KEY = 'mymusic.updateFeed';
  const TIMEOUT_MS = 9000;
  const UPDATE_INTERVAL = Number(config.UPDATE_INTERVAL) || 6 * 60 * 60 * 1000;

  let inflight = null;

  // ---------- storage ----------

  function storageGet(key) {
    try {
      return window.localStorage ? window.localStorage.getItem(key) : null;
    } catch {
      return null;
    }
  }

  function storageSet(key, value) {
    try {
      if (window.localStorage) window.localStorage.setItem(key, value);
    } catch {
      /* private mode or full storage: updates still work for this session */
    }
  }

  function storageRemove(key) {
    try {
      if (window.localStorage) window.localStorage.removeItem(key);
    } catch {
      /* ignore */
    }
  }

  function readState() {
    try {
      const state = JSON.parse(storageGet(STATE_KEY) || 'null');
      return state && typeof state === 'object' ? state : null;
    } catch {
      return null;
    }
  }

  function writeState(state) {
    storageSet(STATE_KEY, JSON.stringify(state));
  }

  // ---------- versions ----------

  function segments(version) {
    return String(version || '')
      .replace(/^v/i, '')
      .split(/[^0-9]+/)
      .filter(Boolean)
      .map(Number);
  }

  /** Numeric, segment-by-segment comparison — `1.10.0` is newer than `1.9.3`. */
  function compareVersions(a, b) {
    if (typeof Core.compareVersions === 'function') return Core.compareVersions(a, b);
    const left = segments(a);
    const right = segments(b);
    const length = Math.max(left.length, right.length);
    for (let index = 0; index < length; index += 1) {
      const x = left[index] || 0;
      const y = right[index] || 0;
      if (x !== y) return x > y ? 1 : -1;
    }
    return 0;
  }

  function isNewer(version, than = APP_VERSION) {
    return compareVersions(version, than) > 0;
  }

  function currentVersion() {
    return APP_VERSION;
  }

  function cleanVersion(value) {
    return String(value || '').replace(/^v/i, '').trim();
  }

  // ---------- release manifests ----------

  function fileNameFrom(url) {
    return String(url || '').split('?')[0].split('/').pop() || '';
  }

  function normalise(raw) {
    if (!raw || typeof raw !== 'object') return null;

    // A GitHub release object (api.github.com/repos/.../releases/latest).
    if (raw.tag_name) {
      const apk = (Array.isArray(raw.assets) ? raw.assets : []).find((asset) =>
        /\.apk$/i.test((asset && (asset.name || asset.browser_download_url)) || '')
      );
      const version = cleanVersion(raw.tag_name);
      if (!version) return null;
      return {
        version,
        tag: raw.tag_name,
        notes: String(raw.body || '').trim(),
        publishedAt: raw.published_at || '',
        page: raw.html_url || '',
        apkUrl: (apk && apk.browser_download_url) || '',
        apkName: (apk && apk.name) || '',
        size: Number(apk && apk.size) || 0,
        source: 'github'
      };
    }

    // update.json, attached to every release by the CI workflow.
    const version = cleanVersion(raw.version || raw.tag);
    if (!version) return null;
    const apkUrl = raw.apkUrl || raw.apk_url || raw.url || '';
    return {
      version,
      tag: raw.tag || `v${version}`,
      notes: String(raw.notes || raw.body || '').trim(),
      publishedAt: raw.publishedAt || raw.published_at || '',
      page: raw.page || '',
      apkUrl,
      apkName: raw.apkName || raw.apk || fileNameFrom(apkUrl),
      size: Number(raw.size) || 0,
      source: 'manifest'
    };
  }

  /** Turn GitHub-flavoured release notes into plain text for the sheet. */
  function notesText(notes) {
    return String(notes || '')
      .replace(/\r\n/g, '\n')
      .replace(/^#{1,6}\s*/gm, '')
      .replace(/\[([^\]]+)\]\([^)]+\)/g, '$1')
      .replace(/\*\*([^*]+)\*\*/g, '$1')
      .replace(/^\s*[-*]\s+/gm, '\u2022 ')
      .trim();
  }

  // ---------- cache ----------

  /** The last known result, without touching the network. */
  function cachedRelease() {
    const state = readState();
    return state && state.release ? { ...state.release, checkedAt: state.checkedAt } : null;
  }

  function dismissRelease(version) {
    storageSet(DISMISS_KEY, cleanVersion(version));
  }

  function isDismissed(version) {
    const dismissed = cleanVersion(storageGet(DISMISS_KEY));
    if (!dismissed) return false;
    // Only that exact release is silenced. The next version shows again, and a
    // manual check still opens the update sheet.
    return compareVersions(version, dismissed) === 0;
  }

  function isAutoCheckEnabled() {
    return storageGet(AUTO_KEY) !== 'off';
  }

  function setAutoCheckEnabled(enabled) {
    if (enabled) storageRemove(AUTO_KEY);
    else storageSet(AUTO_KEY, 'off');
  }

  // ---------- network ----------

  function customFeed() {
    const custom = storageGet(FEED_KEY);
    return typeof custom === 'string' && custom.trim() ? custom.trim() : '';
  }

  async function fetchJson(url, accept = 'application/json') {
    const controller = new window.AbortController();
    const timer = window.setTimeout(() => controller.abort(), TIMEOUT_MS);
    try {
      const response = await window.fetch(url, {
        headers: { Accept: accept },
        cache: 'no-store',
        signal: controller.signal
      });
      if (response.status === 404) return null;
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      return await response.json();
    } finally {
      window.clearTimeout(timer);
    }
  }

  /**
   * Read the release feed.
   *
   * The GitHub API is the default source: `api.github.com` sends CORS headers,
   * so the WebView can read it, and it carries the APK asset URL. If the API is
   * unavailable, fall back to the update.json manifest published with the
   * release. A custom `mymusic.updateFeed` URL is used as-is (handy for
   * testing or a self-hosted feed).
   */
  async function readFeed() {
    const custom = customFeed();
    if (custom) {
      const manifest = await fetchJson(custom);
      return manifest ? normalise(manifest) : null;
    }

    let firstError = null;
    if (config.UPDATE_API) {
      try {
        const api = await fetchJson(config.UPDATE_API, 'application/vnd.github+json');
        const release = api ? normalise(api) : null;
        if (release) return release;
      } catch (error) {
        firstError = error;
      }
    }

    if (config.UPDATE_FEED) {
      try {
        const manifest = await fetchJson(config.UPDATE_FEED);
        const release = manifest ? normalise(manifest) : null;
        if (release) return release;
      } catch (error) {
        if (!firstError) firstError = error;
      }
    }

    if (firstError) throw firstError;
    return null;
  }

  // ---------- public check ----------

  /**
   * Look for a newer build.
   *
   * Returns `{ ok, release, available, current, error, fromCache }`. Results are
   * cached for UPDATE_INTERVAL so opening the app repeatedly costs one request
   * every six hours at most; `force` skips the cache (the Settings button does).
   */
  async function checkForUpdates({ force = false } = {}) {
    const state = readState();
    const fresh = state && state.checkedAt && Date.now() - state.checkedAt < UPDATE_INTERVAL;

    if (!force && fresh) {
      return {
        ok: !state.error,
        release: state.release || null,
        available: Boolean(state.release && isNewer(state.release.version)),
        current: APP_VERSION,
        error: state.error || null,
        fromCache: true
      };
    }

    if (inflight) {
      // A check is already running. Reuse it — unless the caller asked for a
      // fresh answer, in which case wait for it to finish and look again.
      if (!force) return inflight;
      await inflight.catch(() => {});
    }

    inflight = (async () => {
      try {
        const release = await readFeed();
        writeState({ checkedAt: Date.now(), release, error: null });
        return {
          ok: true,
          release,
          available: Boolean(release && isNewer(release.version)),
          current: APP_VERSION,
          error: null,
          fromCache: false
        };
      } catch (error) {
        const message =
          error && error.name === 'AbortError'
            ? 'The update server took too long to answer.'
            : 'Could not reach the update server.';
        // Do not start the six-hour window on a failure: an offline launch
        // should not hide a new build until tomorrow. The next launch tries again.
        writeState({ checkedAt: (state && state.checkedAt) || 0, release: (state && state.release) || null, error: message });
        return {
          ok: false,
          release: (state && state.release) || null,
          available: false,
          current: APP_VERSION,
          error: message,
          fromCache: false
        };
      } finally {
        inflight = null;
      }
    })();

    return inflight;
  }

  // ---------- install ----------

  function updaterPlugin() {
    const cap = window.Capacitor;
    const updater = cap && cap.Plugins && cap.Plugins.MusicUpdater;
    return updater && typeof updater.installUpdate === 'function' ? updater : null;
  }

  /**
   * Download the APK inside the app and open the system installer.
   *
   * Never opens a browser: the native plugin handles the download with progress
   * events and the installer prompt. Every failure comes back as a readable
   * message for the update sheet.
   */
  async function installRelease(release, { onProgress } = {}) {
    if (!release || !release.apkUrl) {
      return { started: false, mode: 'none', error: 'This release has no APK attached.' };
    }

    const api = updaterPlugin();
    if (!api) {
      return {
        started: false,
        mode: 'unavailable',
        error: 'In-app installs are available in the MyMusic Android app.'
      };
    }

    let handle = null;
    try {
      if (typeof api.addListener === 'function') {
        handle = await api.addListener('updateProgress', (event) => {
          const percent = Number(event && event.percent);
          if (Number.isFinite(percent) && typeof onProgress === 'function') {
            onProgress(Math.max(0, Math.min(100, percent)));
          }
        });
      }
      const result = await api.installUpdate({ url: release.apkUrl, name: release.apkName || '' });
      if (result && result.needsPermission) {
        return {
          started: false,
          mode: 'permission',
          error: 'Allow installs from MyMusic in the settings screen, then tap Install update again.'
        };
      }
      if (result && result.blocked) {
        return {
          started: false,
          mode: 'blocked',
          error: result.error || 'Android blocked this update.'
        };
      }
      if (result && result.started === false) {
        return {
          started: false,
          mode: 'native',
          error: result.error || 'The installer did not start.'
        };
      }
      if (typeof onProgress === 'function') onProgress(100);
      return { started: true, mode: 'native', error: null };
    } catch (error) {
      return {
        started: false,
        mode: 'native',
        error: (error && error.message) || 'The update download failed. Check your connection and try again.'
      };
    } finally {
      try {
        if (handle && typeof handle.remove === 'function') await handle.remove();
      } catch {
        /* ignore */
      }
    }
  }

  window.MyMusicUpdates = {
    APP_VERSION,
    currentVersion,
    compareVersions,
    isNewer,
    normalise,
    notesText,
    cachedRelease,
    dismissRelease,
    isDismissed,
    isAutoCheckEnabled,
    setAutoCheckEnabled,
    checkForUpdates,
    installRelease
  };
})();
