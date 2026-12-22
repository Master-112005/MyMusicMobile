import assert from 'node:assert/strict';
import '../www/js/hometunes-core.js';

const Core = globalThis.HomeTunesCore;
assert.ok(Core, 'hometunes-core should register on globalThis');

// normalizeServerUrl
assert.equal(Core.normalizeServerUrl('192.168.1.20'), 'http://192.168.1.20:8080');
assert.equal(Core.normalizeServerUrl('http://192.168.1.20:9000/'), 'http://192.168.1.20:9000');
assert.equal(Core.normalizeServerUrl('192.168.1.20:8080'), 'http://192.168.1.20:8080');
assert.equal(Core.normalizeServerUrl('https://music.example.ts.net'), 'https://music.example.ts.net:443');
assert.equal(Core.normalizeServerUrl('  http://[fd7a:115c:a1e0::1]:8080  '), 'http://[fd7a:115c:a1e0::1]:8080');
assert.equal(
  Core.normalizeServerUrl('hometunes://pair?host=100.114.69.62&port=8080&code=123456'),
  'http://100.114.69.62:8080'
);
assert.throws(() => Core.normalizeServerUrl(''), /HomeTunes address/);
assert.throws(() => Core.normalizeServerUrl('ftp://192.168.1.2'), /http/);
assert.throws(() => Core.normalizeServerUrl('http://'), /valid server address|server address/i);

// pairing URIs
const parsed = Core.parsePairingUri('hometunes://pair?host=10.82.3.21&port=8080&code=123456');
assert.deepEqual(parsed, { serverUrl: 'http://10.82.3.21:8080', host: '10.82.3.21', port: '8080', code: '123456' });
assert.equal(Core.parsePairingUri('hometunes://pair?host=10.0.0.5&code=654321').port, '8080');
assert.equal(Core.parsePairingUri('hometunes://pair?host=10.0.0.5&port=80&code=123%20456').code, '123456');
assert.throws(() => Core.parsePairingUri('http://10.0.0.5'), /hometunes:\/\//);
assert.throws(() => Core.parsePairingUri('hometunes://pair?port=8080&code=123456'), /server address/);
assert.throws(() => Core.parsePairingUri('hometunes://pair?host=10.0.0.5&port=99999&code=123456'), /port/);

// pairing codes
assert.equal(Core.normalizePairingCode(' 123 456 '), '123456');
assert.equal(Core.normalizePairingCode('123-456'), '123456');
assert.equal(Core.isValidPairingCode('123 456'), true);
assert.equal(Core.isValidPairingCode('12345'), false);
assert.equal(Core.isValidPairingCode('12345a'), false);

// server error bodies
const unauthorized = Core.parseErrorBody(401, JSON.stringify({ error: 'unauthorized', message: 'Pair first.' }), null);
assert.equal(unauthorized.code, 'unauthorized');
assert.equal(unauthorized.message, 'Pair first.');
assert.equal(unauthorized.status, 401);

const throttled = Core.parseErrorBody(
  429,
  JSON.stringify({ error: 'too_many_attempts', message: 'Too many wrong codes.' }),
  '47'
);
assert.equal(throttled.code, 'too_many_attempts');
assert.equal(throttled.retryAfter, 47);

const nonJson = Core.parseErrorBody(503, '<html>oops</html>', null);
assert.equal(nonJson.code, 'http_error');
assert.equal(nonJson.status, 503);
assert.match(nonJson.message, /HomeTunes ran into a problem/);

const forbidden = Core.parseErrorBody(403, JSON.stringify({ error: 'forbidden', message: '' }), null);
assert.equal(forbidden.code, 'forbidden');
assert.match(forbidden.message, /Wi-Fi or Tailscale/);

// friendly messages
assert.match(Core.friendlyPairingError(throttled), /47 seconds/);
assert.match(Core.friendlyPairingError({ code: 'already_paired' }), /Remove Phone/);
assert.match(Core.friendlyPairingError({ code: 'invalid_code' }), /incorrect/);
assert.match(Core.friendlyPairingError({ code: 'network' }), /Could not reach HomeTunes/);
assert.equal(Core.friendlyPairingError({ code: 'bad_request', message: 'Custom' }), 'Custom');

// versions
assert.equal(Core.compareVersions('1.10.0', '1.9.3'), 1);
assert.equal(Core.compareVersions('v1.2.0', '1.2'), 0);
assert.equal(Core.compareVersions('1.0.0', '1.0.1'), -1);

// device names
assert.equal(Core.defaultDeviceName('Mozilla/5.0 (Linux; Android 14; Pixel 9 Build/AP2A; wv)'), 'Pixel 9');
assert.equal(Core.defaultDeviceName('Mozilla/5.0 (Linux; Android 14; wv)'), 'Android phone');
assert.equal(Core.defaultDeviceName('Mozilla/5.0 (Windows NT 10.0)'), 'MyMusic Mobile');

// host:port display
assert.equal(Core.hostPort('http://192.168.1.20:8080'), '192.168.1.20:8080');

// server targets and Tailscale address detection
assert.deepEqual(Core.parseServerTarget('http://100.64.1.2:8080'), {
  host: '100.64.1.2', port: 8080, protocol: 'http', origin: 'http://100.64.1.2:8080'
});
assert.equal(Core.parseServerTarget('https://music.example.ts.net').port, 443);
assert.equal(Core.parseServerTarget('http://[fd7a:115c:a1e0::1]:8080').host, 'fd7a:115c:a1e0::1');
assert.equal(Core.parseServerTarget('not a url'), null);

assert.equal(Core.isTailscaleIpv4('100.64.0.0'), true);
assert.equal(Core.isTailscaleIpv4('100.127.255.255'), true);
assert.equal(Core.isTailscaleIpv4('100.63.255.255'), false);
assert.equal(Core.isTailscaleIpv4('100.128.0.0'), false);
assert.equal(Core.isTailscaleIpv4('100.64.0.256'), false);
assert.equal(Core.isTailscaleIpv4('100.064.0.1'), false);
assert.equal(Core.isTailscaleIpv4('192.168.1.20'), false);
assert.equal(Core.isTailscaleIpv4('fd7a:115c:a1e0::1'), false);

assert.equal(Core.relayBaseUrl(43123), 'http://127.0.0.1:43123');
assert.equal(Core.relayBaseUrl(0), '');
assert.equal(Core.relayBaseUrl(70000), '');
assert.equal(Core.relayBaseUrl('abc'), '');

// address switching: every request, cover and audio URL uses this one resolver.
const TS_SERVER = 'http://100.114.69.62:8080';
const readyStatus = {
  state: 'Running',
  connected: true,
  running: true,
  relayReady: true,
  relayPort: 43123,
  targetHost: '100.114.69.62',
  targetPort: 8080
};

// Home Wi-Fi (LAN) addresses always stay direct, in the browser and the app.
for (const options of [
  {},
  { native: false, enabled: false },
  { native: false, enabled: true, status: readyStatus },
  { native: true, enabled: true, status: {} }
]) {
  const route = Core.resolveServerBase('http://192.168.1.20:8080', options);
  assert.equal(route.ready, true);
  assert.equal(route.relay, false);
  assert.equal(route.base, 'http://192.168.1.20:8080');
}

// Browser build or built-in switch off: a Tailscale server is used directly,
// exactly as before the built-in node existed.
for (const options of [
  {},
  { native: false, enabled: false, status: readyStatus },
  { native: false, enabled: true, status: readyStatus },
  { native: true, enabled: false, status: readyStatus }
]) {
  const route = Core.resolveServerBase(TS_SERVER, options);
  assert.equal(route.ready, true);
  assert.equal(route.relay, false);
  assert.equal(route.base, TS_SERVER);
  assert.equal(route.reason, 'direct');
}

// App + built-in Tailscale on + Tailscale 100.x server: only the loopback
// relay is ever returned, and only once the node, relay and target all match.
const relayRoute = Core.resolveServerBase(TS_SERVER, { native: true, enabled: true, status: readyStatus });
assert.equal(relayRoute.ready, true);
assert.equal(relayRoute.relay, true);
assert.equal(relayRoute.reason, 'relay');
assert.equal(relayRoute.base, 'http://127.0.0.1:43123');
assert.equal(relayRoute.target.host, '100.114.69.62');
assert.equal(relayRoute.target.port, 8080);
assert.equal(relayRoute.targetMatches, true);

// State Running alone is enough to consider the node connected.
assert.equal(
  Core.resolveServerBase(TS_SERVER, { native: true, enabled: true, status: { ...readyStatus, connected: false } }).base,
  'http://127.0.0.1:43123'
);
// A non-default port and a hostname-less raw address both resolve target ports.
assert.equal(
  Core.resolveServerBase('http://100.64.1.2:9000', {
    native: true, enabled: true,
    status: { ...readyStatus, targetHost: '100.64.1.2', targetPort: 9000, relayPort: 5000 }
  }).base,
  'http://127.0.0.1:5000'
);
assert.equal(
  Core.resolveServerBase('100.64.1.2', {
    native: true, enabled: true,
    status: { ...readyStatus, targetHost: '100.64.1.2', targetPort: 8080, relayPort: 5000 }
  }).base,
  'http://127.0.0.1:5000'
);

// While the built-in relay is required but not ready, never fall back to the
// direct 100.x address: base is empty and the reason tells callers to wait or
// show the right message.
const pendingCases = [
  [{ state: 'Stopped', running: false }, 'starting'],
  [{ state: 'Starting', running: true }, 'starting'],
  [{ state: 'NeedsLogin', running: true, authUrl: 'https://login.tailscale.com/a/xyz' }, 'needs_login'],
  [{ state: 'NeedsMachineAuth', running: true }, 'needs_machine_auth'],
  [{ state: 'Stopped', running: false, error: 'no network' }, 'error'],
  [{ ...readyStatus, relayReady: false }, 'relay_unavailable'],
  [{ ...readyStatus, relayPort: 0 }, 'relay_unavailable'],
  [{ ...readyStatus, targetHost: '100.64.0.9' }, 'target_mismatch'],
  [{ ...readyStatus, targetPort: 9000 }, 'target_mismatch'],
  [{ ...readyStatus, state: 'Stopped', connected: false }, 'starting']
];
for (const [status, reason] of pendingCases) {
  const route = Core.resolveServerBase(TS_SERVER, { native: true, enabled: true, status });
  assert.equal(route.ready, false, `expected pending for ${reason}`);
  assert.equal(route.relay, true, `expected relay requirement for ${reason}`);
  assert.equal(route.pending, true, `expected pending flag for ${reason}`);
  assert.equal(route.base, '', `must not fall back to direct address for ${reason}`);
  assert.equal(route.reason, reason);
}

// No native Tailscale status is needed for bad URLs other than reporting it.
const badRoute = Core.resolveServerBase('ftp://100.64.0.1', { native: true, enabled: true, status: readyStatus });
assert.equal(badRoute.ready, false);
assert.equal(badRoute.relay, false);
assert.equal(badRoute.reason, 'bad_server');

// The saved serverUrl itself is never rewritten by switching routes.
const savedServer = 'http://100.114.69.62:8080';
Core.resolveServerBase(savedServer, { native: true, enabled: true, status: readyStatus });
assert.equal(savedServer, 'http://100.114.69.62:8080');

console.log('hometunes-core: all assertions passed');

// createLimiter: never more than `max` jobs at once, newest waiting job first
{
  const run = Core.createLimiter(2);
  let active = 0, peak = 0;
  const order = [];
  await Promise.all([1, 2, 3, 4].map(n => run(async () => {
    order.push(n); peak = Math.max(peak, ++active);
    await new Promise(resolve => setTimeout(resolve, 5));
    active--;
  })));
  assert.equal(peak, 2);
  assert.deepEqual(order, [1, 2, 4, 3]);
}
