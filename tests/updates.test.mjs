import assert from 'node:assert/strict';

// The updates module is a classic browser IIFE that hangs its API off `window`.
globalThis.window = globalThis;

function makeStorage() {
  const values = new Map();
  return {
    getItem: (key) => (values.has(key) ? values.get(key) : null),
    setItem: (key, value) => values.set(key, String(value)),
    removeItem: (key) => values.delete(key),
    clear: () => values.clear()
  };
}

globalThis.localStorage = makeStorage();
globalThis.MYMUSIC_CONFIG = {
  APP_VERSION: '1.0.0',
  UPDATE_API: 'https://api.example.test/repos/demo/releases/latest',
  UPDATE_FEED: 'https://example.test/releases/latest/download/update.json',
  UPDATE_INTERVAL: 60000
};

await import('../www/js/updates.js');
const Updates = globalThis.MyMusicUpdates;
assert.ok(Updates, 'updates.js should register window.MyMusicUpdates');

// ---------- versions ----------
assert.equal(Updates.compareVersions('1.10.0', '1.9.3'), 1);
assert.equal(Updates.compareVersions('v1.2.3', '1.2.3'), 0);
assert.equal(Updates.compareVersions('1.2.3', '1.2.4'), -1);
assert.equal(Updates.isNewer('2.0.0'), true);
assert.equal(Updates.isNewer('1.0.0'), false);
assert.equal(Updates.currentVersion(), '1.0.0');

// ---------- release normalisation and notes ----------
const githubRelease = Updates.normalise({
  tag_name: 'v2.0.0',
  body: '## What is new\n- Faster sync\n- **Fixed** playback',
  published_at: '2026-12-20T10:00:00Z',
  html_url: 'https://example.test/releases/v2.0.0',
  assets: [
    { name: 'notes.txt', browser_download_url: 'https://example.test/notes.txt', size: 10 },
    { name: 'MyMusic-2.0.0.apk', browser_download_url: 'https://example.test/MyMusic-2.0.0.apk', size: 1234 }
  ]
});
assert.equal(githubRelease.version, '2.0.0');
assert.equal(githubRelease.apkUrl, 'https://example.test/MyMusic-2.0.0.apk');
assert.equal(githubRelease.apkName, 'MyMusic-2.0.0.apk');
assert.equal(githubRelease.source, 'github');

const manifestRelease = Updates.normalise({
  version: '1.1.0',
  apkUrl: 'https://example.test/download/MyMusic-1.1.0.apk',
  notes: 'Manifest notes'
});
assert.equal(manifestRelease.version, '1.1.0');
assert.equal(manifestRelease.apkName, 'MyMusic-1.1.0.apk');
assert.equal(manifestRelease.source, 'manifest');

assert.equal(
  Updates.notesText('## Fixes\r\n- one\r\n- **two** [link](https://example.test)'),
  'Fixes\n\u2022 one\n\u2022 two link'
);

// ---------- checking, caching and manifest fallback ----------
let fetchImpl = async () => {
  throw new Error('unexpected fetch');
};
globalThis.fetch = (...args) => fetchImpl(...args);

fetchImpl = async (url, options) => {
  assert.equal(url, 'https://api.example.test/repos/demo/releases/latest');
  assert.equal(options.headers.Accept, 'application/vnd.github+json');
  return {
    ok: true,
    status: 200,
    json: async () => ({
      tag_name: 'v2.0.0',
      body: 'New release',
      published_at: '2026-12-20T10:00:00Z',
      assets: [{ name: 'MyMusic-2.0.0.apk', browser_download_url: 'https://example.test/MyMusic-2.0.0.apk' }]
    })
  };
};

const first = await Updates.checkForUpdates({ force: true });
assert.equal(first.ok, true);
assert.equal(first.available, true);
assert.equal(first.release.version, '2.0.0');
assert.equal(first.fromCache, false);

// Cached result is reused without touching the network.
fetchImpl = async () => {
  throw new Error('network should not be called for a fresh cache');
};
const cached = await Updates.checkForUpdates();
assert.equal(cached.ok, true);
assert.equal(cached.fromCache, true);
assert.equal(cached.release.version, '2.0.0');
assert.equal(Updates.cachedRelease().version, '2.0.0');

// A failing API falls back to update.json.
fetchImpl = async (url) => {
  if (url.includes('api.example.test')) {
    return { ok: false, status: 503, json: async () => ({}) };
  }
  assert.equal(url, 'https://example.test/releases/latest/download/update.json');
  return {
    ok: true,
    status: 200,
    json: async () => ({
      version: '1.1.0',
      apkUrl: 'https://example.test/download/MyMusic-1.1.0.apk',
      notes: 'Manifest notes'
    })
  };
};
const fallback = await Updates.checkForUpdates({ force: true });
assert.equal(fallback.ok, true);
assert.equal(fallback.release.version, '1.1.0');
assert.equal(fallback.release.source, 'manifest');

// A failed check keeps the previous release but reports the error.
fetchImpl = async () => {
  throw new Error('offline');
};
const failed = await Updates.checkForUpdates({ force: true });
assert.equal(failed.ok, false);
assert.ok(failed.error);
assert.equal(failed.release.version, '1.1.0');

// ---------- dismissal and auto-check setting ----------
assert.equal(Updates.isDismissed('2.0.0'), false);
Updates.dismissRelease('2.0.0');
assert.equal(Updates.isDismissed('v2.0.0'), true);
assert.equal(Updates.isDismissed('2.0.1'), false);

assert.equal(Updates.isAutoCheckEnabled(), true);
Updates.setAutoCheckEnabled(false);
assert.equal(Updates.isAutoCheckEnabled(), false);
Updates.setAutoCheckEnabled(true);
assert.equal(Updates.isAutoCheckEnabled(), true);

// ---------- install without native plugin never opens a browser ----------
// `document` is intentionally undefined in this test: the old browser fallback
// would throw, while the native-only path returns a readable message.
const unavailable = await Updates.installRelease({
  apkUrl: 'https://example.test/MyMusic-2.0.0.apk',
  apkName: 'MyMusic-2.0.0.apk'
});
assert.equal(unavailable.started, false);
assert.equal(unavailable.mode, 'unavailable');
assert.match(unavailable.error, /MyMusic Android app/);

const noApk = await Updates.installRelease({ apkUrl: '' });
assert.equal(noApk.mode, 'none');

// ---------- install through the native MusicUpdater plugin ----------
let listener = null;
let listenerRemoved = false;
let installArgs = null;
let pluginResult = { started: true };

globalThis.Capacitor = {
  Plugins: {
    MusicUpdater: {
      addListener: async (eventName, callback) => {
        assert.equal(eventName, 'updateProgress');
        listener = callback;
        return {
          remove: async () => {
            listenerRemoved = true;
          }
        };
      },
      installUpdate: async (args) => {
        installArgs = args;
        listener({ percent: 42 });
        return pluginResult;
      }
    }
  }
};

const progress = [];
const installed = await Updates.installRelease(
  { apkUrl: 'https://example.test/MyMusic-2.0.0.apk', apkName: 'MyMusic-2.0.0.apk' },
  { onProgress: (value) => progress.push(value) }
);
assert.equal(installed.started, true);
assert.equal(installed.mode, 'native');
assert.deepEqual(installArgs, {
  url: 'https://example.test/MyMusic-2.0.0.apk',
  name: 'MyMusic-2.0.0.apk'
});
assert.deepEqual(progress, [42, 100]);
assert.equal(listenerRemoved, true);

pluginResult = { needsPermission: true };
const permission = await Updates.installRelease({ apkUrl: 'https://example.test/app.apk' });
assert.equal(permission.mode, 'permission');
assert.match(permission.error, /Allow installs from MyMusic/);

pluginResult = { blocked: true, error: 'Android blocked this update.' };
const blocked = await Updates.installRelease({ apkUrl: 'https://example.test/app.apk' });
assert.equal(blocked.mode, 'blocked');
assert.equal(blocked.error, 'Android blocked this update.');

pluginResult = { started: false, error: 'The installer did not start.' };
const notStarted = await Updates.installRelease({ apkUrl: 'https://example.test/app.apk' });
assert.equal(notStarted.started, false);
assert.equal(notStarted.error, 'The installer did not start.');

globalThis.Capacitor.Plugins.MusicUpdater.installUpdate = async () => {
  throw new Error('network dropped');
};
const thrown = await Updates.installRelease({ apkUrl: 'https://example.test/app.apk' });
assert.equal(thrown.started, false);
assert.equal(thrown.mode, 'native');
assert.equal(thrown.error, 'network dropped');

console.log('updates: all assertions passed');
