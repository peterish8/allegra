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
let host = '';

const LANGUAGE = [[/[\u0B80-\u0BFF]/, 'tamil'], [/[\u0900-\u097F]/, 'hindi']];
const languageOf = (row) => LANGUAGE.find(([test]) => test.test(row.title))?.[1] ?? row.language ?? 'english';
const songs = library.map((row) => ({
  id: row.id, title: row.title, artist: row.artist, album: row.album, albumId: `al-${slug(row.album)}`,
  artwork: `/art/${row.id}-500x500.svg`, streamUrl: `/api/stream/${row.id}`, duration: row.durationSec,
  cover: row.cover, hasLyrics: true, language: languageOf(row), playCount: 1000, source: 'Saavn',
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
const json = (response, status, value) => send(response, status, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' }, Buffer.from(JSON.stringify(value).replaceAll('"/art/', `"http://${host}/art/`)));
/** For the tests themselves, at full speed whatever the line is said to be. */
const tell = (response, value) => { response.writeHead(200, { 'content-type': 'application/json; charset=utf-8', 'x-content-type-options': 'nosniff' }); response.end(JSON.stringify(value)); };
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

/** Words made up for this server, timed one by one. The breaks are the places nobody sings. */
const VERSE = ['Streetlights hum along the river', 'I kept your letter in my coat', 'Every window holds a little weather', 'and every bridge a paper boat', '♪', 'So turn the radio down low', 'let the slow rain keep the time', 'If the morning wants to find us', 'it can wait outside a while', '♪', 'We were never good at leaving', 'only good at standing near', 'You say nothing, I say nothing', 'and the whole room starts to hear'];
function verses() {
  const out = []; let at = 2;
  for (let i = 0; i < 56; i += 1) {
    const text = VERSE[i % VERSE.length]; const long = text === '♪' ? 5 : 3.4; const parts = text.split(' '); const last = i % 4 === 3 ? 1.6 : 0; const each = (long - 0.5 - last) / (parts.length - (last ? 1 : 0)); const end = at + long - 0.5; // every fourth line ends on a long held word
    out.push({ timestamp: at, text, lineOrder: i, ...(text !== '♪' && { words: parts.map((t, k) => ({ text: t, start: at + k * each, end: k === parts.length - 1 ? end : at + (k + 1) * each })) }) }); at += long;
  }
  return out;
}

function clip(request, response, file) {
  const range = /^bytes=(\d+)-(\d*)$/.exec(request.headers.range ?? ''); const from = range ? Number(range[1]) : 0; const to = range?.[2] ? Math.min(Number(range[2]), file.length - 1) : file.length - 1;
  response.writeHead(range ? 206 : 200, { 'content-type': 'video/mp4', 'accept-ranges': 'bytes', 'content-length': to - from + 1, ...(range && { 'content-range': `bytes ${from}-${to}/${file.length}` }) }); response.end(file.subarray(from, to + 1));
}

/** Invented covers with something in them, so blurs, washes and travelling pictures can be judged: five scenes in many colours, with the album's name on them. */
function art(id) {
  const seed = Math.imul(parseInt(slug(id), 36), 2654435761) >>> 0; const hue = seed % 360; const n = (k, span) => ((seed >> k) & 255) / 255 * span; const c = (turn, sat, light) => `hsl(${(hue + turn) % 360} ${sat}% ${light}%)`;
  const song = songs.find((s) => id.startsWith(s.id)); const name = (song?.album ?? '').replace(/[<>&"]/g, ''); const by = (song?.artist ?? '').replace(/[<>&"]/g, '');
  // The brightest covers there are. Words on top of them have to stay readable.
  if (song?.cover) return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 500 500"><rect width="500" height="500" fill="${song.cover}"/><circle cx="250" cy="270" r="120" fill="#fff" opacity=".55"/><text x="30" y="64" font-family="sans-serif" font-weight="700" font-size="36" fill="#222">${name}</text></svg>`;
  const hills = (y, tall, fill) => `<path d="M0 ${y}C90 ${y - tall} 160 ${y + tall * 0.4} 250 ${y - tall * 0.5}S420 ${y - tall} 500 ${y}V500H0Z" fill="${fill}"/>`;
  const scenes = [
    () => `<circle cx="${150 + n(3, 200)}" cy="190" r="${66 + n(5, 34)}" fill="${c(40, 95, 72)}"/>${hills(330, 70, c(320, 55, 34))}${hills(385, 60, c(300, 55, 24))}${hills(440, 40, c(280, 50, 13))}`,
    () => `<circle cx="360" cy="130" r="52" fill="${c(20, 60, 90)}"/>${Array.from({ length: 9 }, (_, i) => `<rect x="${360 - 60 - i * 9 + (i % 2) * 26}" y="${290 + i * 22}" width="${120 + i * 16 - (i % 3) * 30}" height="7" rx="3.5" fill="${c(20, 60, 90)}" opacity="${0.75 - i * 0.07}"/>`).join('')}<rect y="270" width="500" height="230" fill="${c(200, 60, 12)}" opacity=".45"/>`,
    () => Array.from({ length: 13 }, (_, i) => { const h = 90 + (((seed >> (i % 9)) & 15) * 14); return `<rect x="${i * 40 - 8}" y="${500 - h}" width="34" height="${h}" fill="${c(230, 45, 8 + (i % 3) * 5)}"/>` + Array.from({ length: Math.floor(h / 34) }, (_, j) => `<rect x="${i * 40 + 2 + (j % 2) * 12}" y="${512 - h + j * 32}" width="6" height="10" fill="${c(45, 95, 70)}" opacity="${(i + j) % 3 ? 0.9 : 0.15}"/>`).join(''); }).join(''),
    () => Array.from({ length: 7 }, (_, i) => `<circle cx="250" cy="250" r="${225 - i * 32}" fill="${c(i * 26, 78, 24 + i * 8)}"/>`).join(''),
    () => Array.from({ length: 8 }, (_, i) => `<ellipse cx="250" cy="170" rx="44" ry="125" transform="rotate(${i * 45} 250 260)" fill="${c(i % 2 ? 24 : 330, 82, 62)}" opacity=".62"/>`).join('') + `<circle cx="250" cy="260" r="40" fill="${c(60, 92, 74)}"/>`,
  ];
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 500 500"><defs><linearGradient id="g" x1="0" y1="0" x2=".35" y2="1"><stop stop-color="${c(0, 66, 30)}"/><stop offset=".55" stop-color="${c(24, 72, 48)}"/><stop offset="1" stop-color="${c(48, 72, 58)}"/></linearGradient></defs><rect width="500" height="500" fill="url(#g)"/>${scenes[seed % scenes.length]()}<text x="30" y="64" font-family="sans-serif" font-weight="700" font-size="36" fill="#fff">${name.slice(0, 22)}</text><text x="30" y="94" font-family="sans-serif" font-size="19" fill="#fff" opacity=".85">${by.slice(0, 34)}</text></svg>`;
}

const server = createServer(async (request, response) => {
  host = request.headers.host ?? host;
  const url = new URL(request.url ?? '/', 'http://local'); const path = decodeURIComponent(url.pathname); const q = url.searchParams;
  if (path === '/__net') {
    if (q.has('hold')) { const [text, ms] = q.get('hold').split(':'); if (Number(ms)) net.hold.set(fold(text), Number(ms)); else net.hold.clear(); }
    for (const key of ['kbps', 'rtt', 'loss']) if (q.has(key)) net[key] = Number(q.get(key));
    if (q.has('offline')) net.offline = q.get('offline') === '1';
    return tell(response, { ...net, hold: [...net.hold] });
  }
  if (path === '/__log') { const said = log; log = []; return tell(response, said); }
  if (net.offline) { request.socket.destroy(); return; }
  log.push({ at: Date.now(), path, q: q.get('q') ?? undefined, range: request.headers.range });
  try {
    if (path === '/api/health') return void response.end(JSON.stringify({ ok: true, version: 'mock' }));
    // The mood pages ask in plain words that are in no title here, so each one gets its own handful.
    const mood = /calm|road trip|party|lofi|sad|romantic|workout|devotional/.exec(fold(q.get('q') ?? q.get('query') ?? ''));
    if (mood && path === '/api/search') return ok(response, { results: songs.filter((_, i) => (i + mood[0].length) % 4 === 0), source: 'Saavn' });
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
    // A scannable code holds eight letters, which no id here has: this one stands for the first song.
    if (path === '/api/songs') return ok(response, (q.get('ids') ?? '').split(',').map((id) => id.replace(/^saavn:/, '')).map((id) => songs.find((s) => s.id === (id === 'aRZbUYD7' ? 'fx-001' : id))).filter(Boolean));
    if (path.startsWith('/api/shared/')) return path.endsWith('gone') ? no(response, 404, 'This playlist isn’t shared any more.') : ok(response, { name: 'Songs for the last bus', ownerName: 'Meera', coverUrl: null, songs: songs.slice(4, 18) });
    if (/^\/api\/songs\/[^/]+\/suggestions$/.test(path)) { const at = songs.findIndex((s) => s.id === path.split('/')[3]); return ok(response, songs.slice(at + 1, at + 13)); }
    if (path.startsWith('/api/radio/')) { const at = songs.findIndex((s) => s.id === path.slice(11)); return ok(response, { candidates: songs.slice(at + 1, at + 16).map((song, rank) => ({ song, source: 'similar', rank })), taste: null }); }
    if (path === '/api/lyrics') return ok(response, { source: 'mock', type: 'synced', matchScore: 100, matchReason: 'mock', lines: verses() });
    if (path === '/api/lyrics/alternatives') return ok(response, [{ source: 'mock, by hand', type: 'synced', lines: verses().slice(3) }, { source: 'mock', type: 'plain', lines: VERSE.filter((t) => t !== '♪').reverse().map((text, lineOrder) => ({ timestamp: 0, text, lineOrder })) }]);
    if (/^\/api\/shared\/[^/]+$/.test(path)) return ok(response, { name: 'Rain on the roof', ownerName: 'A friend', songs: songs.slice(20, 31) });
    if (path.startsWith('/api/stream/')) { const song = songs.find((s) => s.id === path.slice(12).replace(/^saavn:/, '')); return song ? await stream(request, response, song) : no(response, 404, 'We could not find that.'); }
    if (path === '/api/lyrics/alternatives') { const all = verses(); const cut = (n) => all.slice(0, n).map(({ words, ...l }) => l); return ok(response, /nobody/i.test(q.get('title') ?? '') ? [] : [{ source: 'mock', type: 'synced', lines: all }, { source: 'mock two', type: 'synced', lines: cut(24) }, { source: 'mock plain', type: 'plain', lines: cut(30).filter((l) => l.text !== '♪').map((l) => ({ ...l, timestamp: 0 })) }]); }
    // Moving covers: MOCK_CANVAS is any short silent mp4. Every second song has one, so both kinds can be looked at.
    if (path === '/canvas.json') return void response.end(JSON.stringify({ items: process.env.MOCK_CANVAS ? songs.filter((_, i) => i % 2 === 0).map((s) => ({ song: s.title, artist: s.artist, url: '/canvas.mp4' })) : [] }));
    if (path === '/canvas.mp4' && process.env.MOCK_CANVAS) return clip(request, response, readFileSync(process.env.MOCK_CANVAS));
    if (path.startsWith('/art/')) return send(response, 200, { 'content-type': 'image/svg+xml', 'cache-control': 'max-age=86400' }, Buffer.from(art(path.slice(5).replace(/-\d+x\d+\.svg$/, ''))));
    return no(response, 404, 'We could not find that.');
  } catch (error) { if (!response.headersSent) no(response, 500, 'The test server failed.'); process.stderr.write(`${error}\n`); }
});
function summary(s) { return { id: s.albumId, name: s.album, artist: s.artist, artwork: s.artwork, year: '2026', language: s.language }; }
server.listen(port, () => process.stdout.write(`mock api on :${port}, ${songs.length} invented songs\n`));
