// Keep every version number derived from package.json.
//
//   www/js/config.js         APP_VERSION read by the running app
//   package-lock.json        root version recorded by npm
//   android/app/build.gradle versionCode / versionName for Android builds
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const pkg = JSON.parse(readFileSync(join(root, 'package.json'), 'utf8'));
const version = String(pkg.version ?? '').trim();

if (!/^\d+\.\d+\.\d+$/.test(version)) {
  console.error(`package.json needs a "version" like 1.0.0 (found "${version}").`);
  process.exit(1);
}

const [major, minor, patchVersion] = version.split('.').map(Number);
const versionCode = major * 10000 + minor * 100 + patchVersion;
const updated = [];

function patch(relativePath, transform, { optional = false } = {}) {
  const file = join(root, relativePath);
  if (optional && !existsSync(file)) return;
  const before = readFileSync(file, 'utf8');
  const after = transform(before);
  if (after == null) {
    console.error(`Could not find a version to update in ${relativePath}.`);
    process.exitCode = 1;
    return;
  }
  if (after !== before) {
    writeFileSync(file, after);
    updated.push(relativePath);
  }
}

patch('www/js/config.js', (source) => {
  const next = source.replace(/(APP_VERSION:\s*')([^']*)(')/, `$1${version}$3`);
  return next.includes(`APP_VERSION: '${version}'`) ? next : null;
});

patch(
  'package-lock.json',
  (source) => {
    const rootMatch = /^(\{\s*\n\s*"name":\s*"[^"]*",\s*\n\s*"version":\s*")[^"]*(")/.exec(source);
    const packageMatch = /\n(\s*"":\s*\{\s*\n\s*"name":\s*"[^"]*",\s*\n\s*"version":\s*")[^"]*(")/.exec(source);
    if (!rootMatch || !packageMatch) return null;
    return source
      .replace(rootMatch[0], `${rootMatch[1]}${version}${rootMatch[2]}`)
      .replace(packageMatch[0], `\n${packageMatch[1]}${version}${packageMatch[2]}`);
  },
  { optional: true }
);

patch(
  'android/app/build.gradle',
  (source) => {
    const next = source
      .replace(/\bversionCode \d+/, `versionCode ${versionCode}`)
      .replace(/\bversionName "[^"]*"/, `versionName "${version}"`);
    return /\bversionCode \d+/.test(next) && next.includes(`versionName "${version}"`) ? next : null;
  },
  { optional: true }
);

console.log(
  updated.length
    ? `Version ${version} (${versionCode}): updated ${updated.join(', ')}`
    : `Version ${version} (${versionCode}): already in sync`
);
