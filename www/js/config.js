// App identity and update feed. `scripts/sync-version.mjs` keeps APP_VERSION,
// package.json and the Android versionName in step.
window.MYMUSIC_CONFIG = {
  APP_NAME: 'MyMusic',
  APP_VERSION: '1.0.2',
  APP_ID: 'com.myplayer.music',
  UPDATE_REPO: 'Master-112005/MyMusicMobile',
  UPDATE_FEED: 'https://github.com/Master-112005/MyMusicMobile/releases/latest/download/update.json',
  UPDATE_API: 'https://api.github.com/repos/Master-112005/MyMusicMobile/releases/latest',
  DEFAULT_DEVICE_NAME: 'MyMusic Mobile'
};
