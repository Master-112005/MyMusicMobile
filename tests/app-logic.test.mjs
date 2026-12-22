import assert from 'node:assert/strict';

// The recommendation module is a browser IIFE that hangs its API off `window`.
globalThis.window = globalThis;
await import('../www/js/recommendation.js');
const Recommendation = globalThis.Recommendation;
assert.ok(Recommendation, 'recommendation.js should register window.Recommendation');

function makeStorage() {
  const values = new Map();
  return {
    getItem: (key) => (values.has(key) ? values.get(key) : null),
    setItem: (key, value) => values.set(key, String(value)),
    removeItem: (key) => values.delete(key)
  };
}

const tracks = [
  { id: 's1', path: 's1', title: 'Midnight City', artist: 'M83', album: 'Hurry Up, We\'re Dreaming', genre: 'Synthwave', year: 2011, duration: 243 },
  { id: 's2', path: 's2', title: 'Nightcall', artist: 'Kavinsky', album: 'OutRun', genre: 'Synthwave', year: 2013, duration: 258 },
  { id: 's3', path: 's3', title: 'Intro', artist: 'The xx', album: 'xx', genre: 'Indie', year: 2009, duration: 128 },
  { id: 's4', path: 's4', title: 'Sunset Lover', artist: 'Petit Biscuit', album: 'Presence', genre: 'Electronic', year: 2017, duration: 238 },
  { id: 's5', path: 's5', title: 'Redbone', artist: 'Childish Gambino', album: 'Awaken, My Love!', genre: 'Funk', year: 2016, duration: 327 }
];
const storage = makeStorage();
const favorites = new Set(['s1']);
const playlists = [{ id: 'p1', name: 'Night drive', tracks: ['s1', 's2'] }];

const recommender = Recommendation.create({
  getTracks: () => tracks,
  getFavorites: () => favorites,
  getPlaylists: () => playlists,
  storage
});

// Cold-start picks use the server IDs stored in `path` and never include the
// current song or duplicates.
const picks = recommender.recommend(0);
assert.ok(Array.isArray(picks) && picks.length > 0 && picks.length <= 10);
assert.equal(new Set(picks).size, picks.length, 'recommendations should not contain duplicates');
assert.ok(!picks.includes('s1'), 'the current song should not be recommended back immediately');
for (const id of picks) assert.ok(tracks.some((track) => track.path === id), `unknown track id ${id}`);

// Listening sessions feed the recommender and are persisted under the
// desktop-compatible localStorage keys.
recommender.start('s1');
assert.equal(recommender.isTracking('s1'), true);
assert.equal(recommender.isTracking('s2'), false);
recommender.recordProgress('s1', 2);
recommender.finish(true, false, 240);
recommender.start('s2');
recommender.finish(false, true, 240);
recommender.flush();

const savedStats = JSON.parse(storage.getItem('musicListeningStats'));
assert.ok(savedStats && Object.keys(savedStats).length >= 2, 'stats should be saved');
assert.ok(savedStats.s1 || savedStats.S1, 'a stat row for s1 should exist');

// Pruning removed server songs drops their stats without touching live songs.
recommender.prune((id) => id === 's1' || id === 's2');
const afterPrune = JSON.parse(storage.getItem('musicListeningStats'));
assert.ok(Object.keys(afterPrune).length >= 1, 'kept songs should remain after prune');
assert.ok(!Object.keys(afterPrune).some((key) => key.toLocaleLowerCase() === 's5'), 'removed song stats should be pruned');

// Invalidating metadata still yields valid recommendations.
recommender.invalidate(tracks[0]);
assert.ok(Array.isArray(recommender.recommend(-1)));

// Empty library is safe.
const empty = Recommendation.create({
  getTracks: () => [],
  getFavorites: () => new Set(),
  getPlaylists: () => [],
  storage: makeStorage()
});
assert.deepEqual(empty.recommend(0), []);

console.log('app-logic: all assertions passed');
