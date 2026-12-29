/**
 * A private stand-in for Allegra's API, for tests and emulators. Invented songs, generated tones, no providers.
 *
 *   node tools/mock-api.mjs                     fast network on :9099
 *   curl "localhost:9099/__net?kbps=256&rtt=350&loss=2"   shape everything after it
 *   curl "localhost:9099/__net?offline=1"       refuse connections at the HTTP layer (0 undoes it)
 *   curl "localhost:9099/__net?hold=ani:900"    answer the query "ani" 900 ms late (out-of-order tests)
 *   curl localhost:9099/__log                   every request so far, then forgets them
 *
 * Shaping happens per response inside this process: it covers speed and delay, not real packet loss.
 * `loss` drops that percentage of responses half-way instead.
 */
import { createServer } from 'node:http';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { setTimeout as wait } from 'node:timers/promises';

const port = Number(process.env.MOCK_PORT ?? 9099);
const library = JSON.parse(readFileSync(fileURLToPath(new URL('./fixtures/library.json', import.meta.url)), 'utf8'));
let net = { kbps: 0, rtt: 0, loss: 0, offline: false, hold: new Map() };
let log = [];

const LANGUAGE = [[/[\u0B80-\u0BFF]/, 'tamil'], [/[\u0900-\u097F]/, 'hindi']];
const languageOf = (row) => LANGUAGE.find(([test]) => test.test(row.title))?.[1] ?? row.language ?? 'english';
const songs = library.map((row) => ({
  id: row.id, title: row.title, artist: row.artist, album: row.album, albumId: `al-${slug(row.album)}`,
  artwork: `/art/${row.id}-500x500.svg`, streamUrl: `/api/stream/${row.id}`, duration: row.durationSec,
  hasLyrics: true, language: languageOf(row), playCount: 1000, source: 'Saavn',
}));

function slug(text) { let h = 0; for (const c of text) h = (h * 31 + c.codePointAt(0)) >>> 0; return h.toString(36); }
const fold = (text) => text.normalize('NFKC').toLocaleLowerCase();
const words = (text) => fold(text).split(/[^\p{L}\p{M}\p{N}]+/u).filter(Boolean);
function find(query, limit) {
  const wanted = words(query);
  if (!wanted.length) return [];
  return songs.filter((s) => { const have = words(`${s.title} ${s.artist} ${s.album}`); return wanted.every((w) => have.some((h) => h.startsWith(w))); }).slice(0, limit);
}

/** A mono 16-bit WAV: one pitch per song, a click each second, so a jump or a repeat can be heard and measured. */
const RATE = 16000;
const audioSize = (song) => 44 + song.duration * RATE * 2;
function audioBytes(song, from, to) {
  const out = Buffer.alloc(to - from + 1);
  const head = Buffer.alloc(44);
  const data = song.duration * RATE * 2;
  head.write('RIFF', 0); head.writeUInt32LE(36 + data, 4); head.write('WAVEfmt ', 8); head.writeUInt32LE(16, 16); head.writeUInt16LE(1, 20); head.writeUInt16LE(1, 22);
  head.writeUInt32LE(RATE, 24); head.writeUInt32LE(RATE * 2, 28); head.writeUInt16LE(2, 32); head.writeUInt16LE(16, 34); head.write('data', 36); head.writeUInt32LE(data, 40);
  const pitch = 220 + (parseInt(slug(song.id), 36) % 12) * 25;
  for (let i = 0; i < out.length; i += 1) {
    const at = from + i;
    if (at < 44) { out[i] = head[at]; continue; }
    const n = (at - 44) >> 1;
    const value = Math.round(5000 * Math.sin((2 * Math.PI * pitch * n) / RATE) + (n % RATE < 80 ? 6000 : 0));
    out[i] = (at - 44) % 2 ? (value >> 8) & 255 : value & 255;
  }
  return out;
}

/** Sends a body at the shaped speed. Stops when the client leaves. */
async function send(response, status, headers, body) {
  if (net.rtt) await wait(net.rtt);
  const drop = Math.random() * 100 < net.loss;
  response.writeHead(status, { 'access-control-allow-origin': '*', 'content-length': body.length, ...headers });
  if (!net.kbps && !drop) { response.end(body); return; }
  const step = net.kbps ? Math.max(256, Math.round((net.kbps * 125) / 20)) : 16384;
  for (let at = 0; at < body.length && !response.destroyed; at += step) {
    if (drop && at > body.length / 2) { response.destroy(); return; }
    if (!response.write(body.subarray(at, at + step))) await new Promise((done) => { response.once('drain', done); response.once('close', done); });
    if (net.kbps) await wait(50);
  }
  response.end();
}
const json = (response, status, value) => send(response, status, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' }, Buffer.from(JSON.stringify(value)));
const ok = (response, data) => json(response, 200, { success: true, data });
const no = (response, status, error) => json(response, status, { success: false, data: null, error });

async function stream(request, response, song) {
  const size = audioSize(song); const type = { 'content-type': 'audio/wav', 'accept-ranges': 'bytes' };
  const range = /^bytes=(\d*)-(\d*)$/.exec(request.headers.range ?? '');
  const chunk = async (status, from, to, extra) => {
    if (net.rtt) await wait(net.rtt);
    response.writeHead(status, { ...type, 'content-length': to - from + 1, ...extra });
    const step = net.kbps ? Math.max(512, Math.round((net.kbps * 125) / 20)) : 65536;
    for (let at = from; at <= to && !response.destroyed; at += step) {
      if (net.offline) { response.destroy(); return; }
      if (!response.write(audioBytes(song, at, Math.min(to, at + step - 1)))) await new Promise((done) => { response.once('drain', done); response.once('close', done); });
      if (net.kbps) await wait(50);
    }
    response.end();
  };
  if (!range) return chunk(200, 0, size - 1, {});
  const from = range[1] ? Number(range[1]) : Math.max(0, size - Number(range[2] || 0));
  const to = range[1] && range[2] ? Math.min(Number(range[2]), size - 1) : size - 1;
  if (from >= size || from > to) { response.writeHead(416, { 'content-range': `bytes */${size}` }); response.end(); return; }
  return chunk(206, from, to, { 'content-range': `bytes ${from}-${to}/${size}` });
}

function art(id) {
  const hue = parseInt(slug(id), 36) % 360;
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 500 500"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop stop-color="hsl(${hue} 70% 55%)"/><stop offset="1" stop-color="hsl(${(hue + 50) % 360} 65% 22%)"/></linearGradient></defs><rect width="500" height="500" fill="url(#g)"/><circle cx="${120 + (hue % 260)}" cy="${170 + (hue % 160)}" r="${90 + (hue % 70)}" fill="hsl(${(hue + 25) % 360} 80% 72% / .55)"/></svg>`;
}

const server = createServer(async (request, response) => {
  const url = new URL(request.url ?? '/', 'http://local'); const path = decodeURIComponent(url.pathname); const q = url.searchParams;
  if (path === '/__net') {
    if (q.has('hold')) { const [text, ms] = q.get('hold').split(':'); if (Number(ms)) net.hold.set(fold(text), Number(ms)); else net.hold.clear(); }
    for (const key of ['kbps', 'rtt', 'loss']) if (q.has(key)) net[key] = Number(q.get(key));
    if (q.has('offline')) net.offline = q.get('offline') === '1';
    response.end(JSON.stringify({ ...net, hold: [...net.hold] })); return;
  }
  if (path === '/__log') { response.end(JSON.stringify(log)); log = []; return; }
  if (net.offline) { request.socket.destroy(); return; }
  log.push({ at: Date.now(), path, q: q.get('q') ?? undefined, range: request.headers.range });
  try {
    if (path === '/api/health') return void response.end(JSON.stringify({ ok: true, version: 'mock' }));
    if (path === '/api/search' || path === '/api/search/suggest') {
      const query = q.get('q') ?? ''; const late = net.hold.get(fold(query)); if (late) await wait(late);
      return ok(response, { results: find(query, Number(q.get('limit') ?? 20)), source: 'Saavn' });
    }
    if (path === '/api/search/albums') {
      const seen = new Map(); for (const s of find(q.get('q') ?? '', 60)) if (!seen.has(s.albumId)) seen.set(s.albumId, summary(s));
      return ok(response, { results: [...seen.values()].slice(0, Number(q.get('limit') ?? 8)) });
    }
    if (path === '/api/home') { const by = (n) => songs.filter((_, i) => i % 3 === n).slice(0, 12); return ok(response, { trending: by(0), madeForYou: by(1), recommended: by(2) }); }
    if (path.startsWith('/api/albums/')) {
      const list = songs.filter((s) => s.albumId === path.slice(12)); if (!list.length) return no(response, 404, 'We could not find that album.');
      return ok(response, { ...summary(list[0]), songCount: list.length, songs: list });
    }
    if (path === '/api/artists/faces') return ok(response, (q.get('names') ?? '').split(',').filter(Boolean).map((name) => ({ id: slug(name), name, image: `/art/${slug(name)}-500x500.svg` })));
    if (path.startsWith('/api/artists/')) {
      const name = path.slice(13); const list = songs.filter((s) => fold(s.artist) === fold(name)); if (!list.length) return no(response, 404, 'We could not find that artist.');
      const albums = new Map(); for (const s of list) if (!albums.has(s.albumId)) albums.set(s.albumId, summary(s));
      return ok(response, { name: list[0].artist, image: `/art/${slug(name)}-500x500.svg`, isVerified: false, followerCount: 1200, songs: list, albums: [...albums.values()], similar: [] });
    }
    if (path === '/api/songs') return ok(response, (q.get('ids') ?? '').split(',').map((id) => songs.find((s) => s.id === id.replace(/^saavn:/, ''))).filter(Boolean));
    if (/^\/api\/songs\/[^/]+\/suggestions$/.test(path)) { const at = songs.findIndex((s) => s.id === path.split('/')[3]); return ok(response, songs.slice(at + 1, at + 13)); }
    if (path.startsWith('/api/radio/')) { const at = songs.findIndex((s) => s.id === path.slice(11)); return ok(response, { candidates: songs.slice(at + 1, at + 16).map((song, rank) => ({ song, source: 'similar', rank })), taste: null }); }
    if (path === '/api/lyrics') { const lines = Array.from({ length: 24 }, (_, i) => ({ timestamp: i * 4, text: `Invented line ${i + 1}`, lineOrder: i })); return ok(response, { source: 'mock', type: 'synced', matchScore: 100, matchReason: 'mock', lines }); }
    if (path.startsWith('/api/stream/')) { const song = songs.find((s) => s.id === path.slice(12).replace(/^saavn:/, '')); return song ? await stream(request, response, song) : no(response, 404, 'We could not find that.'); }
    if (path.startsWith('/art/')) return send(response, 200, { 'content-type': 'image/svg+xml', 'cache-control': 'max-age=86400' }, Buffer.from(art(path.slice(5).replace(/-\d+x\d+\.svg$/, ''))));
    return no(response, 404, 'We could not find that.');
  } catch (error) { if (!response.headersSent) no(response, 500, 'The test server failed.'); process.stderr.write(`${error}\n`); }
});
function summary(s) { return { id: s.albumId, name: s.album, artist: s.artist, artwork: s.artwork, year: '2026', language: s.language }; }
server.listen(port, () => process.stdout.write(`mock api on :${port}, ${songs.length} invented songs\n`));
