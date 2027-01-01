import assert from 'node:assert/strict';
import test from 'node:test';
import request from 'supertest';

import { createApp } from './app.js';
import { sharedCache, FRESH_SECONDS, STEADY_SECONDS } from './routes/common.js';
import { LOCATION_CACHE_CONTROL } from './routes/stream.js';

const FILE = 'https://aac.saavncdn.com/123/abc_320.mp4';

interface Host {
  /** The song's file address, as the catalog gives it. */
  readonly file?: string;
  /** The file host's answers, first to last; the last one repeats. */
  readonly statuses?: readonly number[];
  readonly anyOrigin?: boolean;
}

function harness({ file = FILE, statuses = [206], anyOrigin = true }: Host = {}) {
  const fileRequests: Array<string | null> = [];
  const song = { id: 'song-1', name: 'Test Song', duration: 180, downloadUrl: [{ quality: '160kbps', url: file.replace('_320', '_160') }, { quality: '320kbps', url: file }] };
  const fetchImpl = async (input: RequestInfo | URL, init?: RequestInit): Promise<Response> => {
    const url = String(input);
    if (new URL(url).hostname === 'aac.saavncdn.com') {
      const status = statuses[Math.min(fileRequests.length, statuses.length - 1)] ?? 206;
      fileRequests.push(new Headers(init?.headers).get('range'));
      return new Response('audio-bytes', {
        status,
        headers: {
          'content-type': 'audio/mp4',
          'accept-ranges': 'bytes',
          ...(status === 206 ? { 'content-range': 'bytes 0-10/100' } : {}),
          ...(anyOrigin ? { 'access-control-allow-origin': '*' } : {})
        }
      });
    }
    const body = url.includes('/search/') ? { success: true, data: { results: [song] } } : { success: true, data: song };
    return new Response(JSON.stringify(body), { headers: { 'content-type': 'application/json' } });
  };
  const app = createApp({
    version: 'test',
    jwtSecret: 'test-secret',
    saavnApiUrl: 'https://saavn.test/api',
    gaanaApiUrl: 'https://gaana.test/api',
    lrclibApiUrl: 'https://lrclib.test/api',
    fetchImpl,
    rateLimit: false,
    allowedOrigin: 'http://localhost:5173'
  });
  return { app, fileRequests };
}

test('a song is answered with where it is, and none of its bytes pass through', async () => {
  const { app, fileRequests } = harness();
  const reply = await request(app).get('/api/stream/song-1').set('Range', 'bytes=5000000-').redirects(0);
  assert.equal(reply.status, 302);
  assert.equal(reply.headers.location, FILE);
  assert.equal(reply.headers['cache-control'], LOCATION_CACHE_CONTROL);
  assert.equal(reply.headers['referrer-policy'], 'no-referrer');
  assert.equal(reply.text.includes('audio-bytes'), false);
  // One byte to see that the file answers, whatever part of the song the player wants.
  assert.deepEqual(fileRequests, ['bytes=0-0']);

  // Asked again, on this instance, nothing is fetched at all.
  assert.equal((await request(app).get('/api/stream/song-1').redirects(0)).status, 302);
  assert.equal(fileRequests.length, 1);
});

test('a smaller version has an address of its own', async () => {
  const { app } = harness();
  const reply = await request(app).get('/api/stream/song-1?quality=160').redirects(0);
  assert.equal(reply.headers.location, FILE.replace('_320', '_160'));
});

test('a signed address is never shared between listeners', async () => {
  const { app } = harness({ file: `${FILE}?Expires=1&Signature=x` });
  const reply = await request(app).get('/api/stream/song-1').redirects(0);
  assert.equal(reply.status, 302);
  assert.equal(reply.headers['cache-control'], 'private, no-store');
});

test('a web page still plays a file its browser may not read, and seeking survives', async () => {
  const { app } = harness({ anyOrigin: false });
  const page = await request(app).get('/api/stream/song-1').set('Range', 'bytes=0-10').set('Sec-Fetch-Mode', 'cors').redirects(0);
  assert.equal(page.status, 206);
  assert.equal(page.headers['content-range'], 'bytes 0-10/100');
  assert.equal(page.headers['accept-ranges'], 'bytes');

  // The apps are not held to that rule, so they go to the file. The answer may not be kept: a page would be handed it.
  const phone = await request(app).get('/api/stream/song-1').redirects(0);
  assert.equal(phone.status, 302);
  assert.equal(phone.headers['cache-control'], 'private, no-store');
});

test('a file that is gone is a clear failure, not an address that does not answer', async () => {
  const { app } = harness({ statuses: [404] });
  const reply = await request(app).get('/api/stream/song-1').redirects(0);
  assert.equal(reply.status, 502);
  assert.equal(reply.headers.location, undefined);
  assert.equal(reply.headers['cache-control'], 'no-store');
  assert.equal(reply.body.success, false);
});

test('an address inside our own network is never handed out', async () => {
  const { app } = harness({ file: 'https://127.0.0.1/secret' });
  const reply = await request(app).get('/api/stream/song-1').redirects(0);
  assert.equal(reply.headers.location, undefined);
  assert.notEqual(reply.status, 302);
});

test('what is the same for everyone is shared at the edge; failures and accounts are not', async () => {
  const { app } = harness();
  const cacheOf = async (path: string): Promise<string | undefined> => (await request(app).get(path)).headers['cache-control'];
  assert.equal(await cacheOf('/api/search?q=test'), sharedCache(FRESH_SECONDS));
  assert.equal(await cacheOf('/api/songs/song-1'), sharedCache(STEADY_SECONDS));
  assert.equal(await cacheOf('/api/songs?ids=song-1'), sharedCache(FRESH_SECONDS));
  assert.equal(await cacheOf('/api/search'), 'no-store');
  assert.equal(await cacheOf('/api/me/likes'), 'no-store');
});

test('home is shared only between listeners in the same place', async () => {
  const { app } = harness();
  const reply = await request(app).get('/api/home');
  assert.equal(reply.headers['cache-control'], sharedCache(FRESH_SECONDS));
  assert.match(String(reply.headers.vary), /X-Vercel-IP-Country-Region/i);
});
