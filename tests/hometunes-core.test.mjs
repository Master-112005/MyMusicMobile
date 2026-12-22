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

console.log('hometunes-core: all assertions passed');
