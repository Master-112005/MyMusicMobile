// Pure helpers shared by the MyMusic mobile client and the Node tests.
// No DOM or network access lives here.
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  if (root) root.HomeTunesCore = api;
})(typeof globalThis !== 'undefined' ? globalThis : this, function () {
  'use strict';

  const DEFAULT_PORT = 8080;

  class HomeTunesError extends Error {
    constructor(code, message, status = 0, retryAfter = 0) {
      super(message || 'HomeTunes request failed.');
      this.name = 'HomeTunesError';
      this.code = code || 'network';
      this.status = status || 0;
      this.retryAfter = retryAfter || 0;
    }
  }

  function bracketHost(host) {
    const value = String(host || '').trim();
    if (value.includes(':') && !value.startsWith('[')) return `[${value}]`;
    return value;
  }

  /**
   * Turns what the user typed (or copied from the HomeTunes window) into the
   * plain origin the API lives on, e.g. `http://192.168.1.20:8080`.
   */
  function normalizeServerUrl(input) {
    let value = String(input || '').trim();
    if (!value) throw new HomeTunesError('bad_request', 'Enter the HomeTunes address shown on your PC.');
    if (/^hometunes:\/\//i.test(value)) {
      const parsed = parsePairingUri(value);
      value = parsed.serverUrl;
    }
    if (!/^[a-z][a-z0-9+.-]*:\/\//i.test(value)) value = `http://${value}`;
    let url;
    try {
      url = new URL(value);
    } catch {
      throw new HomeTunesError('bad_request', 'That does not look like a valid server address.');
    }
    if (url.protocol !== 'http:' && url.protocol !== 'https:') {
      throw new HomeTunesError('bad_request', 'HomeTunes addresses start with http:// or https://.');
    }
    if (!url.hostname) throw new HomeTunesError('bad_request', 'Enter the server address shown on your PC.');
    let port = url.port;
    if (!port && url.protocol === 'http:') port = String(DEFAULT_PORT);
    if (!port && url.protocol === 'https:') port = '443';
    const host = bracketHost(url.hostname);
    return `${url.protocol}//${host}:${port}`;
  }

  function normalizePairingCode(input) {
    return String(input || '').replace(/[\s-]+/g, '');
  }

  function isValidPairingCode(code) {
    return /^\d{6}$/.test(normalizePairingCode(code));
  }

  /**
   * Parses `hometunes://pair?host=<ip>&port=<port>&code=<code>`.
   * Returns `{ serverUrl, host, port, code }`.
   */
  function parsePairingUri(input) {
    const value = String(input || '').trim();
    if (!value) throw new HomeTunesError('bad_request', 'Paste the pairing link shown under the QR code.');
    let url;
    try {
      // URL() keeps the query string for custom schemes; the hostname is "pair".
      url = new URL(value);
    } catch {
      throw new HomeTunesError('bad_request', 'That pairing link is not valid.');
    }
    if (url.protocol !== 'hometunes:') {
      throw new HomeTunesError('bad_request', 'Pairing links start with hometunes://.');
    }
    const host = (url.searchParams.get('host') || '').trim();
    const port = (url.searchParams.get('port') || String(DEFAULT_PORT)).trim();
    const code = normalizePairingCode(url.searchParams.get('code') || '');
    if (!host) throw new HomeTunesError('bad_request', 'The pairing link is missing the server address.');
    const portNumber = Number(port);
    if (!Number.isInteger(portNumber) || portNumber < 1 || portNumber > 65535) {
      throw new HomeTunesError('bad_request', 'The pairing link has an invalid port.');
    }
    const serverUrl = normalizeServerUrl(`http://${bracketHost(host)}:${portNumber}`);
    return { serverUrl, host, port: String(portNumber), code };
  }

  function hostPort(serverUrl) {
    try {
      const url = new URL(serverUrl);
      return `${url.hostname}${url.port ? `:${url.port}` : ''}`;
    } catch {
      return String(serverUrl || '');
    }
  }

  /**
   * Splits a saved HomeTunes origin into the host/port the built-in Tailscale
   * relay needs. Returns null for anything that is not an http(s) origin.
   */
  function parseServerTarget(serverUrl) {
    let url;
    try {
      url = new URL(String(serverUrl || '').trim());
    } catch {
      return null;
    }
    if (url.protocol !== 'http:' && url.protocol !== 'https:') return null;
    if (!url.hostname) return null;
    let host = url.hostname;
    if (host.startsWith('[') && host.endsWith(']')) host = host.slice(1, -1);
    const port = Number(url.port || (url.protocol === 'https:' ? 443 : 80));
    if (!Number.isInteger(port) || port < 1 || port > 65535) return null;
    return {
      host,
      port,
      protocol: url.protocol.slice(0, -1),
      origin: `${url.protocol}//${bracketHost(host)}:${port}`
    };
  }

  /** Tailscale's CGNAT range, 100.64.0.0/10 (100.64.0.0-100.127.255.255). */
  function isTailscaleIpv4(host) {
    const value = String(host || '').trim();
    const parts = value.split('.');
    if (parts.length !== 4) return false;
    const octets = [];
    for (const part of parts) {
      if (!/^\d{1,3}$/.test(part)) return false;
      if (part.length > 1 && part.startsWith('0')) return false;
      const number = Number(part);
      if (number > 255) return false;
      octets.push(number);
    }
    return octets[0] === 100 && octets[1] >= 64 && octets[1] <= 127;
  }

  /** Loopback relay origin, or '' if the native port is not usable. */
  function relayBaseUrl(port) {
    const value = Number(port);
    if (!Number.isInteger(value) || value < 1 || value > 65535) return '';
    return `http://127.0.0.1:${value}`;
  }

  /**
   * The single address-switching decision used for every HomeTunes request,
   * cover and audio URL.
   *
   * The saved serverUrl is never rewritten. A Tailscale 100.64.0.0/10 server
   * is sent through the loopback relay only inside the Android app while the
   * built-in Tailscale switch is on; all other combinations (home Wi-Fi,
   * browser build, built-in off, or a relay that is not ready) stay direct.
   * When the relay is required but not ready, `base` is empty and `reason`
   * says why; callers wait for the node and then ask again.
   */
  function resolveServerBase(serverUrl, options = {}) {
    let normalized = '';
    let target = null;
    try {
      normalized = normalizeServerUrl(serverUrl);
      target = parseServerTarget(normalized);
    } catch {
      return { base: '', relay: false, pending: false, ready: false, reason: 'bad_server', target: null };
    }
    if (!target) return { base: '', relay: false, pending: false, ready: false, reason: 'bad_server', target: null };

    const native = options.native === true;
    const enabled = options.enabled === true;
    if (!native || !enabled || !isTailscaleIpv4(target.host)) {
      return {
        base: normalized,
        relay: false,
        pending: false,
        ready: true,
        reason: native && enabled ? 'lan' : 'direct',
        target
      };
    }

    const status = options.status || {};
    const relayBase = relayBaseUrl(status.relayPort);
    const nodeConnected = status.connected === true || status.state === 'Running';
    const targetMatches = status.targetHost === target.host && Number(status.targetPort) === target.port;
    const relayReady = status.relayReady === true && Boolean(relayBase);
    if (nodeConnected && relayReady && targetMatches) {
      return {
        base: relayBase,
        relay: true,
        pending: false,
        ready: true,
        reason: 'relay',
        target,
        targetMatches
      };
    }

    let reason = 'starting';
    if (status.state === 'NeedsLogin') reason = 'needs_login';
    else if (status.state === 'NeedsMachineAuth') reason = 'needs_machine_auth';
    else if (nodeConnected && !relayReady) reason = 'relay_unavailable';
    else if (nodeConnected && !targetMatches) reason = 'target_mismatch';
    else if (status.state === 'Stopped' && status.error) reason = 'error';
    return {
      base: '',
      relay: true,
      pending: true,
      ready: false,
      reason,
      target,
      targetMatches,
      nodeConnected,
      relayReady
    };
  }

  function parseErrorBody(status, text, retryAfterHeader) {
    let code = '';
    let message = '';
    try {
      const body = JSON.parse(text);
      if (body && typeof body === 'object') {
        code = typeof body.error === 'string' ? body.error : '';
        message = typeof body.message === 'string' ? body.message : '';
      }
    } catch {}
    const retryAfter = Number.parseInt(retryAfterHeader || '0', 10);
    if (!code) code = status === 401 ? 'unauthorized' : status === 403 ? 'forbidden' : status === 404 ? 'not_found' : 'http_error';
    if (!message) {
      if (code === 'forbidden') message = 'HomeTunes only accepts phones on the same Wi-Fi or Tailscale network.';
      else if (code === 'network') message = 'Could not reach HomeTunes. Check that the PC is awake and on the same Wi-Fi or Tailscale network.';
      else if (status >= 500) message = 'HomeTunes ran into a problem. Check the HomeTunes window on your PC.';
      else message = `HomeTunes returned an error (${status}).`;
    }
    return new HomeTunesError(code, message, status, Number.isFinite(retryAfter) ? retryAfter : 0);
  }

  function friendlyPairingError(error) {
    const code = error && error.code;
    if (code === 'network' || code === 'timeout') {
      return 'Could not reach HomeTunes. Make sure the server is started, the address is right, and this phone is on the same Wi-Fi or Tailscale network.';
    }
    if (code === 'forbidden') return 'This phone is not on the home Wi-Fi or Tailscale network that HomeTunes accepts.';
    if (code === 'already_paired') return 'HomeTunes is already paired with another phone. Press Remove Phone in the HomeTunes window, then try again with the new code.';
    if (code === 'invalid_code') return 'That pairing code is incorrect. Check the 6-digit code shown in the HomeTunes window.';
    if (code === 'too_many_attempts') {
      const wait = error.retryAfter > 0 ? ` Try again in ${error.retryAfter} seconds with the new code shown in HomeTunes.` : ' Wait for the new code shown in HomeTunes and try again.';
      return `Too many wrong codes.${wait}`;
    }
    if (code === 'bad_request') return error.message || 'Check the server address, code, and phone name.';
    if (code === 'unauthorized') return 'HomeTunes does not recognize this phone anymore. Press Remove Phone on the PC, then pair again with the new code.';
    return (error && error.message) || 'Could not pair with HomeTunes.';
  }

  /**
   * Runs at most `max` async jobs at once, newest first, so cover downloads
   * never take every connection the audio stream needs.
   */
  function createLimiter(max) {
    const waiting = [];
    let active = 0;
    const next = () => {
      while (active < max && waiting.length) {
        const { job, resolve, reject } = waiting.pop();
        active++;
        Promise.resolve().then(job).then(resolve, reject).finally(() => { active--; next(); });
      }
    };
    return job => new Promise((resolve, reject) => { waiting.push({ job, resolve, reject }); next(); });
  }

  function segments(version) {
    return String(version || '')
      .replace(/^v/i, '')
      .split(/[^0-9]+/)
      .filter(Boolean)
      .map(Number);
  }

  function compareVersions(a, b) {
    const left = segments(a);
    const right = segments(b);
    const length = Math.max(left.length, right.length);
    for (let index = 0; index < length; index++) {
      const x = left[index] || 0;
      const y = right[index] || 0;
      if (x !== y) return x > y ? 1 : -1;
    }
    return 0;
  }

  function defaultDeviceName(userAgent) {
    const ua = String(userAgent || '');
    const match = ua.match(/Android[^;]*;\s*([^;)]+?)(?:\s+Build\/|\)|;)/i);
    if (match && match[1]) {
      const name = match[1].trim();
      if (name && !/^wv$/i.test(name) && name.length <= 40) return name;
    }
    if (/android/i.test(ua)) return 'Android phone';
    return 'MyMusic Mobile';
  }

  return {
    DEFAULT_PORT,
    HomeTunesError,
    normalizeServerUrl,
    normalizePairingCode,
    isValidPairingCode,
    parsePairingUri,
    hostPort,
    parseServerTarget,
    isTailscaleIpv4,
    relayBaseUrl,
    resolveServerBase,
    parseErrorBody,
    friendlyPairingError,
    compareVersions,
    createLimiter,
    defaultDeviceName
  };
});
