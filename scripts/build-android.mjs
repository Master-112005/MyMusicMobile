// Run Gradle's assembleDebug from Node so Windows and POSIX shells behave the
// same way. `npm run build:android` runs `cap sync android` first.
import { spawn } from 'node:child_process';
import { existsSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const android = join(root, 'android');
const gradlew = join(android, process.platform === 'win32' ? 'gradlew.bat' : 'gradlew');
const task = process.argv[2] || 'assembleDebug';

if (!existsSync(gradlew)) {
  console.error('android/ has not been generated yet. Run `npm run add:android` first.');
  process.exit(1);
}

const child = spawn(gradlew, [task], {
  cwd: android,
  stdio: 'inherit',
  shell: process.platform === 'win32'
});

child.on('exit', (code) => {
  if (code === 0) {
    const apk = join(android, 'app', 'build', 'outputs', 'apk', 'debug', 'app-debug.apk');
    if (existsSync(apk)) console.log(`\nAPK: ${apk}`);
  }
  process.exit(code ?? 1);
});
