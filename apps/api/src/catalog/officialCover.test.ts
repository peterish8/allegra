import assert from 'node:assert/strict';
import test from 'node:test';

import { MemoryCacheStore } from '../lib/cache.js';
import { GaanaProvider } from '../providers/gaana.js';
import { ItunesProvider, type StoreRelease } from '../providers/itunes.js';
import { SaavnProvider } from '../providers/saavn.js';
import type { UnifiedSong } from '../types.js';
import { CatalogService } from './catalog.js';
import { withOfficialCover } from './officialCover.js';

// Names and lengths as the store answered on 2026-12-30; the pictures are stand-ins.
const release = (title: string, artist: string, album: string, duration: number, albumArtist = ''): StoreRelease =>
  ({ title, artist, album, duration, albumArtist, artwork: `https://store.example/${album}.jpg` });
const song = (title: string, artist: string, album: string, duration: number): UnifiedSong => ({
  id: 's', title, artist, album, albumId: 'a1', duration, artwork: 'https://provider.example/playlist.jpg',
  streamUrl: '/api/stream/s', hasLyrics: false, playCount: 1, source: 'Saavn'
});

test('a song listed on a playlist takes the cover and name of the record it came out on', () => {
  const found = withOfficialCover(song('Heat Waves', 'Glass Animals', 'relaxing girly shower', 239), [
    release('Heat Waves (Slowed)', 'Glass Animals', 'Heat Waves (Expansion Pack) - Single', 262),
    release('Heat Waves', 'Glass Animals & iann dior', 'Dreamland (+ Bonus Levels)', 175),
    release('Heat Waves', 'Glass Animals', 'Dreamland', 239),
    release('Heat Waves', 'Harrison', 'Heat Waves - Single', 172)
  ]);
  assert.equal(found?.album, 'Dreamland');
  assert.equal(found?.artwork, 'https://store.example/Dreamland.jpg');
  assert.equal(found?.albumId, undefined);
});

test('the same record keeps the provider\'s album, so its album page still opens', () => {
  const found = withOfficialCover(song('Tum Hi Ho', 'Mithoon, Arijit Singh', 'Aashiqui 2', 262), [
    release('Tum Hi Ho (From "Aashiqui 2")', 'Arijit Singh', 'Best of Arijit Singh', 262),
    release('Tum Hi Ho', 'Mithoon & Arijit Singh', 'Aashiqui 2 (Original Motion Picture Soundtrack)', 262)
  ]);
  assert.equal(found?.album, 'Aashiqui 2');
  assert.equal(found?.albumId, 'a1');
  assert.match(found?.artwork ?? '', /Aashiqui 2 \(Original/u);
});

test('the plain record wins over its expansion pack and over another take\'s single', () => {
  assert.equal(withOfficialCover(song('Heat Waves', 'Glass Animals', 'relaxing girly shower', 239), [
    release('Heat Waves', 'Glass Animals', 'Heat Waves (Expansion Pack) - Single', 239),
    release('Heat Waves', 'Glass Animals', 'Dreamland', 239)
  ])?.album, 'Dreamland');
  const perfect = withOfficialCover(song('Perfect', 'Ed Sheeran', '÷', 263), [
    release('Perfect', 'Ed Sheeran', 'Perfect (Acoustic) - Single', 263),
    release('Perfect', 'Ed Sheeran', '÷ (Deluxe)', 263)
  ]);
  assert.equal(perfect?.album, '÷');
  assert.match(perfect?.artwork ?? '', /÷ \(Deluxe\)/u);
});

test('a song already on its film\'s record stays there when the store knows only the single', () => {
  const rangu = song('Kesariya Rangu', 'Pritam, Sanjith Hegde, Sid Sriram', 'Brahmastra (Kannada)', 268);
  assert.equal(withOfficialCover(rangu, [
    release('Kesariya Rangu [From "Brahmastra (Kannada)"]', 'Pritam, Sanjith Hegde & Sid Sriram', 'Kesariya Rangu [From "Brahmastra (Kannada)"] - Single', 268)
  ]), rangu);
});

test('a set is never the real record, whatever it is called', () => {
  const sets = [
    release('Munbe Vaa (From "Sillunu Oru Kadhal")', 'Naresh Iyer & Shreya Ghoshal', 'Kollywood\'s Most Romantic Songs', 357, 'Various Artists'),
    release('Munbe Vaa', 'Naresh Iyer & Shreya Ghoshal', 'A. R. Rahman Vibration', 357, 'A.R. Rahman'),
    release('Munbe Vaa', 'Naresh Iyer & Shreya Ghoshal', 'Valentine Special Vol 2', 357),
    release('Munbe Vaa (From "Sillunu Oru Kadhal")', 'Naresh Iyer & Shreya Ghoshal', 'Love Dose', 357)
  ];
  assert.equal(withOfficialCover(song('Munbe Vaa', 'Naresh Iyer, Shreya Ghoshal', 'Love Hits', 357), sets), null);
});

test('one film song in two languages keeps two covers', () => {
  const tamil = release('Hukum - Thalaivar Alappara', 'Anirudh Ravichander & Super Subu', 'Jailer Tamil', 208);
  const telugu = release('Hukum', 'Anirudh Ravichander, Dinker Kalvala & Bhaskarabhatla Ravi Kumar', 'Jailer Telugu', 208);
  const wanted = song('Hukum', 'Dinker kalvala, Anirudh Ravichander', '2026 Party Anthems', 208);
  assert.equal(withOfficialCover(wanted, [tamil, telugu])?.album, 'Jailer Telugu');
  assert.equal(withOfficialCover(wanted, [tamil]), null);
});

test('an edit does not borrow the original\'s cover, nor the other way round', () => {
  const original = release('Until I Found You', 'Stephen Sanchez', 'Until I Found You - Single', 178);
  const slowed = release('Until I Found You (Slowed Reverb)', 'Stephen Sanchez', 'Slowed - Single', 178);
  assert.equal(withOfficialCover(song('Until I Found You (Slowed)', 'Stephen Sanchez', 'x', 178), [original]), null);
  assert.equal(withOfficialCover(song('Until I Found You', 'Stephen Sanchez', 'x', 178), [slowed]), null);
});

test('accents do not make two artists', () => {
  const found = withOfficialCover(song('Blinding Lights (Remix)', 'The Weeknd, Rosalia', 'x', 216), [
    release('Blinding Lights (Remix)', 'The Weeknd & ROSALÍA', 'Blinding Lights (Remix) - Single', 216)
  ]);
  assert.equal(found?.album, 'Blinding Lights (Remix)');
});

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json' } });
}

const row = (id: string, name: string, album: string, duration: number) => ({
  id, name, primaryArtists: 'Glass Animals', album: { name: album, url: '' }, duration,
  image: [{ quality: '500x500', url: 'https://provider.example/playlist.jpg' }],
  downloadUrl: [{ quality: '320kbps', url: `https://cdn.example/${id}.mp4` }]
});
const sold = (trackName: string, collectionName: string, seconds: number) => ({
  trackName, artistName: 'Glass Animals', collectionName, trackTimeMillis: seconds * 1000,
  artworkUrl100: `https://store.example/${collectionName}/100x100bb.jpg`
});

function catalog(store: typeof fetch, releaseWaitMs?: number): CatalogService {
  const provider: typeof fetch = async () => json({ success: true, data: { results: [
    row('a', 'Heat Waves', 'relaxing girly shower', 239), row('b', 'Tokyo Drifting', 'Gym Playlist', 210)
  ] } });
  return new CatalogService({
    saavn: new SaavnProvider({ baseUrl: 'https://saavn.example/api', fetchImpl: provider }),
    gaana: new GaanaProvider({ baseUrl: 'https://gaana.example/api', fetchImpl: provider }),
    cache: new MemoryCacheStore(),
    store: new ItunesProvider({ fetchImpl: store }),
    ...(releaseWaitMs !== undefined ? { releaseWaitMs } : {})
  });
}

test('one store request covers every row of a search', async () => {
  let asked = 0;
  const service = catalog(async () => {
    asked += 1;
    return json({ results: [sold('Heat Waves', 'Dreamland', 239), sold('Tokyo Drifting', 'Dreamland', 210)] });
  });
  const { results } = await service.search('glass animals', 20, 0);
  assert.deepEqual(results.map((found) => found.artwork), Array(2).fill('https://store.example/Dreamland/600x600bb.jpg'));
  assert.equal(asked, 1);
});

test('a slow store does not hold the search up, and its answer shows on the next one', async () => {
  let answer!: () => void;
  const gate = new Promise<void>((resolve) => { answer = resolve; });
  const service = catalog(async () => {
    await gate;
    return json({ results: [sold('Heat Waves', 'Dreamland', 239)] });
  }, 10);
  assert.equal((await service.search('heat waves', 20, 0)).results[0]?.album, 'relaxing girly shower');
  answer();
  await new Promise((resolve) => { setTimeout(resolve, 20); });
  assert.equal((await service.search('heat waves', 20, 0)).results[0]?.album, 'Dreamland');
});

test('a store that refuses is left alone for a while and search still answers', async () => {
  let asked = 0;
  const service = catalog(async () => { asked += 1; return json({}, 403); });
  for (const query of ['one', 'two', 'three', 'four']) {
    assert.equal((await service.search(query, 20, 0)).results.length, 2);
  }
  assert.equal(asked, 2);
});
