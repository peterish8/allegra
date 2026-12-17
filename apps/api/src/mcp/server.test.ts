import assert from 'node:assert/strict';
import { createHash, randomBytes } from 'node:crypto';
import { createServer, type Server } from 'node:http';
import test from 'node:test';

import { Client } from '@modelcontextprotocol/sdk/client/index.js';
import { StreamableHTTPClientTransport } from '@modelcontextprotocol/sdk/client/streamableHttp.js';
import type { Transport } from '@modelcontextprotocol/sdk/shared/transport.js';
import { z } from 'zod';

import { createApp } from '../app.js';
import { createServices } from '../services.js';
import type { McpConnectGateway } from './connect.js';

/** Same exactOptionalPropertyTypes friction as server.ts — see the comment there. */
async function connectClient(baseUrl: string, token?: string): Promise<Client> {
  const client = new Client({ name: 'test-client', version: '1.0.0' });
  const transport = new StreamableHTTPClientTransport(new URL(`${baseUrl}/api/mcp`), {
    ...(token ? { requestInit: { headers: { Authorization: `Bearer ${token}` } } } : {})
  });
  await client.connect(transport as unknown as Transport);
  return client;
}

const rawSong = {
  id: 'song-1',
  name: 'Test Song',
  primaryArtists: 'Test Artist',
  duration: 180,
  image: [{ quality: '500x500', url: 'https://img/song.jpg' }],
  downloadUrl: [{ quality: '320kbps', url: 'https://cdn.example/song.mp4' }]
};

function fakeFetch(input: RequestInfo | URL): Promise<Response> {
  const url = String(input);
  if (url.includes('/songs/')) {
    return Promise.resolve(new Response(JSON.stringify({ success: true, data: rawSong }), { headers: { 'content-type': 'application/json' } }));
  }
  return Promise.resolve(new Response(JSON.stringify({ success: true, data: { results: [] } }), { headers: { 'content-type': 'application/json' } }));
}

/**
 * The whole connect flow an assistant runs: register, authorize (PKCE), the listener approves on
 * /connect (here: the approve call the page makes with their app session), then the code exchange.
 */
export async function connectToken(baseUrl: string, sessionToken: string, approvePlayback = false): Promise<{ accessToken: string; refreshToken: string; clientId: string }> {
  const redirectUri = 'http://localhost:9999/callback';
  const registered = await fetch(`${baseUrl}/api/oauth/register`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ client_name: 'Test Assistant', redirect_uris: [redirectUri] })
  });
  const { client_id: clientId } = (await registered.json()) as { client_id: string };
  const verifier = randomBytes(48).toString('base64url');
  const challenge = createHash('sha256').update(verifier).digest('base64url');
  const authorize = new URL(`${baseUrl}/api/oauth/authorize`);
  for (const [key, value] of Object.entries({ response_type: 'code', client_id: clientId, redirect_uri: redirectUri, code_challenge: challenge, code_challenge_method: 'S256', state: 'xyz', resource: `${baseUrl}/api/mcp` })) {
    authorize.searchParams.set(key, value);
  }
  const consent = await fetch(authorize, { redirect: 'manual' });
  const request = new URL(consent.headers.get('location') ?? '').searchParams.get('request') ?? '';
  const approved = await fetch(`${baseUrl}/api/oauth/approve`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${sessionToken}` },
    body: JSON.stringify({ request, decision: 'allow', approvePlayback })
  });
  const { data } = (await approved.json()) as { data: { redirectTo: string } };
  const code = new URL(data.redirectTo).searchParams.get('code') ?? '';
  const token = await fetch(`${baseUrl}/api/oauth/token`, {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'authorization_code', code, redirect_uri: redirectUri, client_id: clientId, code_verifier: verifier, resource: `${baseUrl}/api/mcp` })
  });
  const tokens = (await token.json()) as { access_token: string; refresh_token: string };
  return { accessToken: tokens.access_token, refreshToken: tokens.refresh_token, clientId };
}

/** Real HTTP server + the real MCP client SDK — this is the same handshake ChatGPT would perform. */
async function withServer(run: (baseUrl: string, accessToken: string, sessionToken: string) => Promise<void>, fetchImpl: typeof fetch = fakeFetch, gateway?: McpConnectGateway): Promise<void> {
  const options = {
    version: 'test',
    jwtSecret: 'test-secret',
    saavnApiUrl: 'https://saavn.test/api',
    gaanaApiUrl: 'https://gaana.test/api',
    lrclibApiUrl: 'https://lrclib.test/api',
    fetchImpl,
    rateLimit: false,
    allowedOrigin: 'http://localhost:5173'
  } as const;
  const app = createApp({ ...options, ...(gateway ? { services: { ...createServices(options), connectGateway: gateway } } : {}) });
  const server: Server = createServer(app);
  await new Promise<void>((resolve) => server.listen(0, resolve));
  const address = server.address();
  const port = typeof address === 'object' && address ? address.port : 0;
  const baseUrl = `http://127.0.0.1:${port}`;
  try {
    const authResponse = await fetch(`${baseUrl}/api/auth/anon`, { method: 'POST' });
    const authBody = (await authResponse.json()) as { data: { token: string } };
    const { accessToken } = await connectToken(baseUrl, authBody.data.token, Boolean(gateway));
    await run(baseUrl, accessToken, authBody.data.token);
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
}

function textOf(result: { content: Array<{ type: string; text?: string }> }): string {
  const first = result.content[0];
  if (!first || first.type !== 'text' || typeof first.text !== 'string') throw new Error('expected a text content block');
  return first.text;
}

test('a request with no Authorization header is rejected at the HTTP layer, per the MCP auth spec', async () => {
  await withServer(async (baseUrl) => {
    const response = await fetch(`${baseUrl}/api/mcp`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', accept: 'application/json, text/event-stream' },
      body: JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'tools/list', params: {} })
    });
    assert.equal(response.status, 401);
    const challenge = response.headers.get('www-authenticate') ?? '';
    assert.match(challenge, /^Bearer /);
    assert.match(challenge, /resource_metadata="http:\/\/127\.0\.0\.1:\d+\/\.well-known\/oauth-protected-resource\/api\/mcp"/);
  });
});

test('an app session token is refused at the MCP endpoint: only tokens issued for it are accepted', async () => {
  await withServer(async (baseUrl, _accessToken, sessionToken) => {
    await assert.rejects(() => connectClient(baseUrl, sessionToken));
  });
});

test('lists every registered tool over a real Streamable HTTP handshake', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const { tools } = await client.listTools();
    const names = tools.map((tool) => tool.name);
    for (const expected of ['get_taste_profile', 'get_listening_stats', 'search_catalog', 'get_recommendations', 'log_listen', 'record_feedback', 'create_world_cup', 'list_world_cups', 'get_world_cup', 'submit_world_cup_vote', 'get_world_cup_results', 'list_playlists', 'get_playlist', 'get_liked_songs', 'create_playlist', 'rename_playlist', 'delete_playlist', 'add_song_to_playlist', 'remove_song_from_playlist', 'share_playlist']) {
      assert.ok(names.includes(expected), `missing tool: ${expected}`);
    }
    // The token never appears in a tool's input schema — it travels only in the Authorization header.
    for (const tool of tools) {
      assert.ok(!Object.keys(tool.inputSchema?.properties ?? {}).includes('authToken'), `${tool.name} still takes authToken as an argument`);
    }
    await client.close();
  });
});

test('rejects a bad token instead of throwing', async () => {
  await withServer(async (baseUrl) => {
    await assert.rejects(() => connectClient(baseUrl, 'not-a-real-token'));
  });
});

test('log_listen updates taste, and get_taste_profile reads the update back — same connection, two calls, no shared session state', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);

    const before = JSON.parse(textOf(await client.callTool({ name: 'get_taste_profile', arguments: {} }) as never));
    assert.equal(before.signals, 0);

    const logged = await client.callTool({ name: 'log_listen', arguments: { songId: 'song-1', playedSeconds: 170 } });
    assert.notEqual(logged.isError, true);

    const after = JSON.parse(textOf(await client.callTool({ name: 'get_taste_profile', arguments: {} }) as never));
    assert.equal(after.signals, 1);
    assert.ok(after.topArtists.some((artist: { name: string }) => artist.name === 'Test Artist'));

    await client.close();
  });
});

test('record_feedback like/unlike round-trips through the library', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);

    const liked = JSON.parse(textOf(await client.callTool({ name: 'record_feedback', arguments: { songId: 'song-1', action: 'like' } }) as never));
    assert.equal(liked.liked, true);

    const unliked = JSON.parse(textOf(await client.callTool({ name: 'record_feedback', arguments: { songId: 'song-1', action: 'unlike' } }) as never));
    assert.equal(unliked.liked, false);

    await client.close();
  });
});

test('a second listener never sees the first listener\'s taste — no cross-request state', async () => {
  await withServer(async (baseUrl, tokenA) => {
    const secondAuth = await fetch(`${baseUrl}/api/auth/anon`, { method: 'POST' });
    const { data: { token: sessionB } } = (await secondAuth.json()) as { data: { token: string } };
    const { accessToken: tokenB } = await connectToken(baseUrl, sessionB);

    const clientA = await connectClient(baseUrl, tokenA);
    await clientA.callTool({ name: 'log_listen', arguments: { songId: 'song-1', playedSeconds: 170 } });
    await clientA.close();

    const clientB = await connectClient(baseUrl, tokenB);
    const tasteB = JSON.parse(textOf(await clientB.callTool({ name: 'get_taste_profile', arguments: {} }) as never));
    assert.equal(tasteB.signals, 0);
    await clientB.close();
  });
});

function parsed(result: unknown): Record<string, unknown> {
  return JSON.parse(textOf(result as never)) as Record<string, unknown>;
}

test('tool annotations tell the host which calls change or remove something', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const { tools } = await client.listTools();
    const byName = new Map(tools.map((tool) => [tool.name, tool.annotations ?? {}] as const));
    for (const name of ['list_playlists', 'get_playlist', 'get_liked_songs', 'search_catalog', 'get_taste_profile']) {
      assert.equal(byName.get(name)?.readOnlyHint, true, `${name} should be read-only`);
    }
    for (const name of ['delete_playlist', 'remove_song_from_playlist']) {
      assert.equal(byName.get(name)?.destructiveHint, true, `${name} should be marked destructive`);
    }
    for (const name of ['create_playlist', 'rename_playlist', 'add_song_to_playlist']) {
      assert.equal(byName.get(name)?.readOnlyHint, false);
      assert.equal(byName.get(name)?.destructiveHint, false, `${name} should not be marked destructive`);
    }
    await client.close();
  });
});

test('playlist lifecycle: create, add, page, rename, remove a song, share, delete', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const created = parsed(await client.callTool({ name: 'create_playlist', arguments: { name: 'Road trip', description: 'Long drives' } }));
    const id = String(created.id);
    assert.equal(created.songCount, 0);

    const added = parsed(await client.callTool({ name: 'add_song_to_playlist', arguments: { playlistId: id, songId: 'song-1' } }));
    assert.equal(added.songCount, 1);
    assert.ok(!('songIds' in added), 'summaries leave the song list to get_playlist');

    const listed = JSON.parse(textOf(await client.callTool({ name: 'list_playlists', arguments: {} }) as never)) as Array<Record<string, unknown>>;
    const entry = listed.find((playlist) => playlist.id === id);
    assert.equal(entry?.songCount, 1);
    assert.ok(entry && !('songIds' in entry));

    const page = parsed(await client.callTool({ name: 'get_playlist', arguments: { playlistId: id } }));
    assert.equal(page.total, 1);
    assert.equal((page.songs as Array<{ id: string; title?: string }>)[0]?.id, 'song-1');
    assert.equal((page.songs as Array<{ id: string; title?: string }>)[0]?.title, 'Test Song');
    assert.ok(!('nextOffset' in page));

    // Paging: three songs at two a page.
    for (const songId of ['song-2', 'song-3']) {
      await client.callTool({ name: 'add_song_to_playlist', arguments: { playlistId: id, songId } });
    }
    const first = parsed(await client.callTool({ name: 'get_playlist', arguments: { playlistId: id, limit: 2 } }));
    assert.equal(first.total, 3);
    assert.deepEqual((first.songs as Array<{ id: string }>).map((song) => song.id), ['song-1', 'song-2']);
    assert.equal(first.nextOffset, 2);
    const second = parsed(await client.callTool({ name: 'get_playlist', arguments: { playlistId: id, limit: 2, offset: 2 } }));
    assert.deepEqual((second.songs as Array<{ id: string }>).map((song) => song.id), ['song-3']);
    assert.ok(!('nextOffset' in second));
    for (const songId of ['song-2', 'song-3']) {
      await client.callTool({ name: 'remove_song_from_playlist', arguments: { playlistId: id, songId } });
    }

    const renamed = parsed(await client.callTool({ name: 'rename_playlist', arguments: { playlistId: id, name: 'Night drive', description: '' } }));
    assert.equal(renamed.name, 'Night drive');
    assert.ok(!('description' in renamed), 'an empty description clears it');

    const missing = await client.callTool({ name: 'remove_song_from_playlist', arguments: { playlistId: id, songId: 'song-404' } });
    assert.equal(missing.isError, true);
    const removed = parsed(await client.callTool({ name: 'remove_song_from_playlist', arguments: { playlistId: id, songId: 'song-1' } }));
    assert.equal(removed.songCount, 0);

    const shared = parsed(await client.callTool({ name: 'share_playlist', arguments: { playlistId: id } }));
    assert.match(String(shared.path), /^\/shared\//);

    const deleted = parsed(await client.callTool({ name: 'delete_playlist', arguments: { playlistId: id } }));
    assert.deepEqual(deleted, { deleted: true, id, name: 'Night drive' });
    const after = JSON.parse(textOf(await client.callTool({ name: 'list_playlists', arguments: {} }) as never)) as Array<{ id: string }>;
    assert.ok(!after.some((playlist) => playlist.id === id));
    await client.close();
  });
});

test('get_liked_songs pages through likes', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    for (const songId of ['song-1', 'song-2', 'song-3']) {
      await client.callTool({ name: 'record_feedback', arguments: { songId, action: 'like' } });
    }
    const first = parsed(await client.callTool({ name: 'get_liked_songs', arguments: { limit: 2 } }));
    assert.equal(first.total, 3);
    assert.equal((first.songs as unknown[]).length, 2);
    assert.equal(first.nextOffset, 2);
    const second = parsed(await client.callTool({ name: 'get_liked_songs', arguments: { limit: 2, offset: Number(first.nextOffset) } }));
    assert.equal((second.songs as unknown[]).length, 1);
    assert.ok(!('nextOffset' in second));
    const ids = [...(first.songs as Array<{ id: string }>), ...(second.songs as Array<{ id: string }>)].map((song) => song.id).sort();
    assert.deepEqual(ids, ['song-1', 'song-2', 'song-3']);
    await client.close();
  });
});

test('one listener cannot read, rename, delete or edit another listener\'s playlist', async () => {
  await withServer(async (baseUrl, tokenA) => {
    const clientA = await connectClient(baseUrl, tokenA);
    const created = parsed(await clientA.callTool({ name: 'create_playlist', arguments: { name: 'Private mix' } }));
    const id = String(created.id);
    await clientA.callTool({ name: 'add_song_to_playlist', arguments: { playlistId: id, songId: 'song-1' } });

    const secondAuth = await fetch(`${baseUrl}/api/auth/anon`, { method: 'POST' });
    const { data: { token: sessionB } } = (await secondAuth.json()) as { data: { token: string } };
    const { accessToken: tokenB } = await connectToken(baseUrl, sessionB);
    const clientB = await connectClient(baseUrl, tokenB);
    for (const [name, args] of [
      ['get_playlist', { playlistId: id }],
      ['rename_playlist', { playlistId: id, name: 'Mine now' }],
      ['delete_playlist', { playlistId: id }],
      ['add_song_to_playlist', { playlistId: id, songId: 'song-1' }],
      ['remove_song_from_playlist', { playlistId: id, songId: 'song-1' }],
      ['share_playlist', { playlistId: id }]
    ] as const) {
      const result = await clientB.callTool({ name, arguments: args });
      assert.equal(result.isError, true, `${name} should refuse someone else's playlist`);
    }
    await clientB.close();

    const still = parsed(await clientA.callTool({ name: 'get_playlist', arguments: { playlistId: id } }));
    assert.equal(still.name, 'Private mix');
    assert.equal(still.total, 1);
    await clientA.close();
  });
});

test('tool calls answer as plain JSON, not an event stream', async () => {
  await withServer(async (baseUrl, token) => {
    const response = await fetch(`${baseUrl}/api/mcp`, {
      method: 'POST',
      headers: { authorization: `Bearer ${token}`, 'content-type': 'application/json', accept: 'application/json, text/event-stream' },
      body: JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'initialize', params: { protocolVersion: '2025-06-18', capabilities: {}, clientInfo: { name: 't', version: '1' } } })
    });
    assert.equal(response.status, 200);
    assert.match(response.headers.get('content-type') ?? '', /application\/json/);
    const body = (await response.json()) as { result?: { serverInfo?: { name?: string } } };
    assert.ok(body.result?.serverInfo?.name);
  });
});

// ── Batch tools ──────────────────────────────────────────────────────────────

const CATALOG_SIZE = 60;
const rawSongs = Array.from({ length: CATALOG_SIZE }, (_, index) => ({
  id: `s${index + 1}`,
  name: `Song ${index + 1}`,
  primaryArtists: `Artist ${index + 1}`,
  duration: 200,
  language: 'tamil',
  image: [{ quality: '500x500', url: `https://img/s${index + 1}.jpg` }],
  downloadUrl: [{ quality: '320kbps', url: `https://cdn.example/s${index + 1}.mp4` }]
}));

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify({ success: status === 200, data }), { status, headers: { 'content-type': 'application/json' } });
}

/** A catalog of 60 songs: "Song N" by "Artist N". A query containing FAIL makes the provider answer 500. */
function catalogFetch(searches: string[] = []): typeof fetch {
  return ((input: RequestInfo | URL): Promise<Response> => {
    const url = new URL(String(input));
    if (url.hostname === 'rss.marketingtools.apple.com') {
      const results = rawSongs.slice(0, 8).map((song) => ({ name: song.name, artistName: song.primaryArtists }));
      return Promise.resolve(new Response(JSON.stringify({ feed: { updated: '2026-12-01T00:00:00Z', results } }), { headers: { 'content-type': 'application/json' } }));
    }
    if (url.pathname.endsWith('/search/songs')) {
      const query = (url.searchParams.get('query') ?? '').toLowerCase();
      searches.push(query);
      if (query.includes('fail')) return Promise.resolve(json(null, 500));
      return Promise.resolve(json({ results: rawSongs.filter((song) => new RegExp(`\\b${song.name.toLowerCase()}\\b`).test(query) || new RegExp(`\\b${song.primaryArtists.toLowerCase()}\\b`).test(query)) }));
    }
    if (url.pathname.endsWith('/songs')) {
      const ids = (url.searchParams.get('ids') ?? '').split(',');
      return Promise.resolve(json(rawSongs.filter((song) => ids.includes(song.id))));
    }
    const single = url.pathname.match(/\/songs\/([^/]+)$/);
    const found = single ? rawSongs.find((song) => song.id === single[1]) : undefined;
    if (found) return Promise.resolve(json(found));
    return Promise.resolve(json({ results: [] }));
  }) as typeof fetch;
}

const ids = (from: number, to: number): string[] => Array.from({ length: to - from + 1 }, (_, i) => `s${from + i}`);

async function songIdsOf(client: Client, playlistId: string): Promise<string[]> {
  const page = parsed(await client.callTool({ name: 'get_playlist', arguments: { playlistId, limit: 100 } }));
  return (page.songs as Array<{ id: string }>).map((song) => song.id);
}

test('lists the batch tools with annotations that match what they do', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const { tools } = await client.listTools();
    const byName = new Map(tools.map((tool) => [tool.name, tool.annotations ?? {}] as const));
    for (const name of ['search_catalog_batch', 'add_songs_to_playlist', 'remove_songs_from_playlist', 'reorder_playlist', 'update_playlist', 'discover_music']) {
      assert.ok(byName.has(name), `missing tool: ${name}`);
    }
    assert.equal(byName.get('search_catalog_batch')?.readOnlyHint, true);
    assert.equal(byName.get('remove_songs_from_playlist')?.destructiveHint, true);
    for (const name of ['add_songs_to_playlist', 'reorder_playlist', 'update_playlist']) {
      assert.equal(byName.get(name)?.destructiveHint, false, `${name} should not be marked destructive`);
      assert.equal(byName.get(name)?.idempotentHint, true, `${name} repeats safely`);
    }
    assert.equal(byName.get('create_playlist')?.idempotentHint, false);
    await client.close();
  }, catalogFetch());
});

test('search_catalog_batch answers 30 queries in order, runs a repeated query once, and isolates one provider failure', async () => {
  const searches: string[] = [];
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const queries = [
      ...Array.from({ length: 28 }, (_, i) => ({ queryId: `q${i + 1}`, title: `Song ${i + 1}`, artist: `Artist ${i + 1}` })),
      { queryId: 'again', title: 'Song 1', artist: 'Artist 1' },
      { queryId: 'broken', title: 'FAIL', artist: 'Nobody' }
    ];
    const result = await client.callTool({ name: 'search_catalog_batch', arguments: { queries } });
    assert.notEqual(result.isError, true);
    const text = textOf(result as never);
    const body = JSON.parse(text) as { total: number; matched: number; error: number; unmatched: number; results: Array<{ queryId: string; status: string; best?: Record<string, unknown>; alternatives: unknown[] }> };
    assert.deepEqual(body.results.map((entry) => entry.queryId), queries.map((query) => query.queryId));
    assert.equal(body.total, 30);
    assert.equal(body.matched, 29);
    assert.equal(body.error, 1);
    assert.equal(body.results[29]?.status, 'error');
    assert.equal(body.results[0]?.best?.id, 's1');
    assert.equal(body.results[27]?.best?.id, 's28');
    assert.equal(body.results[28]?.best?.id, 's1', 'the repeated query gets the same answer under its own id');
    assert.deepEqual(Object.keys(body.results[0]?.best ?? {}).sort(), ['artist', 'confidence', 'duration', 'id', 'language', 'title', 'version']);
    assert.equal(body.results[0]?.best?.confidence, 1);
    assert.equal(body.results[0]?.best?.duration, 200);
    assert.ok(!/artwork|https:\/\/img|streamUrl/.test(text), 'the compact shape carries no artwork or stream URLs');
    assert.equal(searches.filter((query) => query.includes('song 1 artist 1')).length, 1, 'identical queries cost one search');
    await client.close();
  }, catalogFetch(searches));
});

test('search_catalog_batch never substitutes another song, falls back to the title alone, and rejects a query with nothing to search', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const body = JSON.parse(textOf(await client.callTool({
      name: 'search_catalog_batch',
      arguments: { queries: [{ queryId: 'a', title: 'Song 5', artist: 'Zed Zorro' }, { queryId: 'b', title: 'Song 500', artist: 'Artist 500' }, { queryId: 'c', query: 'Song 9' }] }
    }) as never)) as { results: Array<{ queryId: string; status: string; best?: { id: string } }> };
    assert.equal(body.results[0]?.status, 'unmatched', 'a song by a different artist than asked for is not the song');
    assert.equal(body.results[1]?.status, 'unmatched');
    assert.equal(body.results[1]?.best, undefined);
    assert.equal(body.results[2]?.best?.id, 's9');
    const empty = await client.callTool({ name: 'search_catalog_batch', arguments: { queries: [{ artist: 'Only an artist' }] } });
    assert.equal(empty.isError, true);
    await client.close();
  }, catalogFetch());
});

test('search_catalog keeps its old shape and gains version, artist and excludeVersions', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const plain = JSON.parse(textOf(await client.callTool({ name: 'search_catalog', arguments: { query: 'Song 3', limit: 5 } }) as never)) as Array<Record<string, unknown>>;
    assert.equal(plain[0]?.id, 's3');
    assert.equal(plain[0]?.artwork, 'https://img/s3.jpg');
    assert.equal(plain[0]?.version, 'original');
    const refined = JSON.parse(textOf(await client.callTool({ name: 'search_catalog', arguments: { query: 'Song 3 Song 4', artist: 'Artist 4', excludeVersions: ['karaoke'] } }) as never)) as Array<{ id: string }>;
    assert.equal(refined[0]?.id, 's4', 'the named artist ranks first');
    await client.close();
  }, catalogFetch());
});

test('create_playlist with 30 ordered ids stores exactly that order, privately, in one call', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const order = ids(1, 30).reverse();
    const created = parsed(await client.callTool({ name: 'create_playlist', arguments: { name: 'Thirty', songIds: order } }));
    assert.equal(created.songCount, 30);
    assert.equal(created.requested, 30);
    assert.equal(created.added, 30);
    assert.equal(created.duplicates, 0);
    assert.equal(created.invalid, 0);
    assert.equal(created.isPublic, false);
    assert.equal(created.totalDurationSeconds, 6000);
    assert.equal(created.path, `/playlist/${String(created.id)}`);
    const stored: string[] = [];
    for (let offset = 0; offset < 30; offset += 100) {
      const page = parsed(await client.callTool({ name: 'get_playlist', arguments: { playlistId: String(created.id), offset, limit: 100 } }));
      stored.push(...(page.songs as Array<{ id: string }>).map((song) => song.id));
    }
    assert.deepEqual(stored, order);
    await client.close();
  }, catalogFetch());
});

test('create_playlist without songIds still makes an empty playlist, and drops repeated ids keeping the first', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const empty = parsed(await client.callTool({ name: 'create_playlist', arguments: { name: 'Empty' } }));
    assert.equal(empty.songCount, 0);
    const deduped = parsed(await client.callTool({ name: 'create_playlist', arguments: { name: 'Dupes', songIds: ['s3', 's1', 's3', 's2', 's1'] } }));
    assert.equal(deduped.added, 3);
    assert.equal(deduped.duplicates, 2);
    assert.deepEqual(await songIdsOf(client, String(deduped.id)), ['s3', 's1', 's2']);
    const pub = parsed(await client.callTool({ name: 'create_playlist', arguments: { name: 'Open', isPublic: true, songIds: ['s1'] } }));
    assert.equal(pub.isPublic, true);
    await client.close();
  }, catalogFetch());
});

test('create_playlist with an invalid id creates nothing; skipInvalid adds the valid ones', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const refused = await client.callTool({ name: 'create_playlist', arguments: { name: 'Bad', songIds: ['s1', 'bad:id', 's2'] } });
    assert.equal(refused.isError, true);
    assert.match(textOf(refused as never), /bad:id/);
    const before = JSON.parse(textOf(await client.callTool({ name: 'list_playlists', arguments: {} }) as never)) as unknown[];
    assert.equal(before.length, 0, 'nothing was created');

    const skipped = parsed(await client.callTool({ name: 'create_playlist', arguments: { name: 'Partly', songIds: ['s1', 'bad:id', 's2'], skipInvalid: true } }));
    assert.equal(skipped.added, 2);
    assert.equal(skipped.invalid, 1);
    assert.deepEqual(skipped.invalidIds, ['bad:id']);
    assert.deepEqual(await songIdsOf(client, String(skipped.id)), ['s1', 's2']);
    await client.close();
  }, catalogFetch());
});

test('add_songs_to_playlist honours position, skips songs already there, and reports invalid ids', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const { id } = parsed(await client.callTool({ name: 'create_playlist', arguments: { name: 'Mix', songIds: ['s1', 's2', 's3'] } }));
    const playlistId = String(id);

    const end = parsed(await client.callTool({ name: 'add_songs_to_playlist', arguments: { playlistId, songIds: ['s4', 's5'] } }));
    assert.equal(end.added, 2);
    assert.deepEqual(await songIdsOf(client, playlistId), ['s1', 's2', 's3', 's4', 's5']);

    await client.callTool({ name: 'add_songs_to_playlist', arguments: { playlistId, songIds: ['s9', 's8'], position: 'start' } });
    assert.deepEqual(await songIdsOf(client, playlistId), ['s9', 's8', 's1', 's2', 's3', 's4', 's5']);

    await client.callTool({ name: 'add_songs_to_playlist', arguments: { playlistId, songIds: ['s6'], position: 2 } });
    assert.deepEqual(await songIdsOf(client, playlistId), ['s9', 's8', 's6', 's1', 's2', 's3', 's4', 's5']);

    const again = parsed(await client.callTool({ name: 'add_songs_to_playlist', arguments: { playlistId, songIds: ['s1', 's20', 'nope:1', 's20'] } }));
    assert.equal(again.added, 1);
    assert.equal(again.alreadyInPlaylist, 1);
    assert.equal(again.duplicates, 1);
    assert.deepEqual(again.invalidIds, ['nope:1']);
    assert.equal((await songIdsOf(client, playlistId)).at(-1), 's20');

    const none = await client.callTool({ name: 'add_songs_to_playlist', arguments: { playlistId, songIds: ['nope:1'] } });
    assert.equal(none.isError, true);
    await client.close();
  }, catalogFetch());
});

test('remove_songs_from_playlist removes what is there, reports the rest, and keeps the order', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const { id } = parsed(await client.callTool({ name: 'create_playlist', arguments: { name: 'Trim', songIds: ids(1, 6) } }));
    const playlistId = String(id);
    const result = parsed(await client.callTool({ name: 'remove_songs_from_playlist', arguments: { playlistId, songIds: ['s2', 's5', 's40'] } }));
    assert.equal(result.removed, 2);
    assert.deepEqual(result.notFound, ['s40']);
    assert.equal(result.songCount, 4);
    assert.deepEqual(await songIdsOf(client, playlistId), ['s1', 's3', 's4', 's6']);
    await client.close();
  }, catalogFetch());
});

test('reorder_playlist accepts an exact permutation and refuses anything else without changing the playlist', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const { id } = parsed(await client.callTool({ name: 'create_playlist', arguments: { name: 'Shuffle', songIds: ids(1, 8) } }));
    const playlistId = String(id);

    const order = ['s1', 's2', 's8', 's7', 's6', 's5', 's4', 's3'];
    const done = parsed(await client.callTool({ name: 'reorder_playlist', arguments: { playlistId, songIds: order, expectedSongCount: 8 } }));
    assert.equal(done.reordered, true);
    assert.deepEqual(await songIdsOf(client, playlistId), order);

    const full = ids(1, 8).reverse();
    const reversed = parsed(await client.callTool({ name: 'reorder_playlist', arguments: { playlistId, songIds: full } }));
    assert.equal(reversed.reordered, true);
    assert.deepEqual(await songIdsOf(client, playlistId), full);

    for (const songIds of [ids(1, 7), [...ids(1, 8), 's9'], [...ids(1, 7), 's9'], [...ids(1, 7), 's1']]) {
      const refused = await client.callTool({ name: 'reorder_playlist', arguments: { playlistId, songIds } });
      assert.equal(refused.isError, true, `${songIds.join(',')} is not a permutation`);
    }
    const stale = await client.callTool({ name: 'reorder_playlist', arguments: { playlistId, songIds: full, expectedSongCount: 9 } });
    assert.equal(stale.isError, true);
    assert.deepEqual(await songIdsOf(client, playlistId), full, 'a refused reorder changes nothing');
    await client.close();
  }, catalogFetch());
});

test('update_playlist changes only the fields passed, and rename_playlist still works', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const { id } = parsed(await client.callTool({ name: 'create_playlist', arguments: { name: 'Before', description: 'old', songIds: ['s1'] } }));
    const playlistId = String(id);
    const nothing = await client.callTool({ name: 'update_playlist', arguments: { playlistId } });
    assert.equal(nothing.isError, true);
    const renamed = parsed(await client.callTool({ name: 'update_playlist', arguments: { playlistId, name: 'After' } }));
    assert.equal(renamed.name, 'After');
    assert.equal(renamed.description, 'old');
    assert.equal(renamed.isPublic, false);
    const cleared = parsed(await client.callTool({ name: 'update_playlist', arguments: { playlistId, description: '', isPublic: true } }));
    assert.ok(!('description' in cleared));
    assert.equal(cleared.isPublic, true);
    const old = parsed(await client.callTool({ name: 'rename_playlist', arguments: { playlistId, name: 'Old tool' } }));
    assert.equal(old.name, 'Old tool');
    assert.deepEqual(await songIdsOf(client, playlistId), ['s1']);
    await client.close();
  }, catalogFetch());
});

test('the bulk playlist tools refuse another listener\'s playlist', async () => {
  await withServer(async (baseUrl, tokenA) => {
    const clientA = await connectClient(baseUrl, tokenA);
    const { id } = parsed(await clientA.callTool({ name: 'create_playlist', arguments: { name: 'Mine', songIds: ids(1, 3) } }));
    const playlistId = String(id);

    const secondAuth = await fetch(`${baseUrl}/api/auth/anon`, { method: 'POST' });
    const { data: { token: sessionB } } = (await secondAuth.json()) as { data: { token: string } };
    const { accessToken: tokenB } = await connectToken(baseUrl, sessionB);
    const clientB = await connectClient(baseUrl, tokenB);
    for (const [name, args] of [
      ['add_songs_to_playlist', { playlistId, songIds: ['s9'] }],
      ['remove_songs_from_playlist', { playlistId, songIds: ['s1'] }],
      ['reorder_playlist', { playlistId, songIds: ['s3', 's2', 's1'] }],
      ['update_playlist', { playlistId, name: 'Stolen' }]
    ] as const) {
      const result = await clientB.callTool({ name, arguments: args });
      assert.equal(result.isError, true, `${name} should refuse someone else's playlist`);
    }
    await clientB.close();
    assert.deepEqual(await songIdsOf(clientA, playlistId), ['s1', 's2', 's3']);
    assert.equal(parsed(await clientA.callTool({ name: 'get_playlist', arguments: { playlistId } })).name, 'Mine');
    await clientA.close();
  }, catalogFetch());
});

test('discover_music returns the country chart with its source and fetch time', async () => {
  await withServer(async (baseUrl, token) => {
    const client = await connectClient(baseUrl, token);
    const chart = parsed(await client.callTool({ name: 'discover_music', arguments: { category: 'top_songs', country: 'in' } }));
    assert.equal(chart.country, 'IN');
    assert.match(String(chart.source), /Apple/);
    assert.ok(Number.isFinite(Date.parse(String(chart.fetchedAt))));
    assert.equal(chart.chartUpdatedAt, '2026-12-01T00:00:00.000Z');
    const songs = chart.songs as Array<{ id: string; artwork?: string }>;
    assert.ok(songs.length >= 5);
    assert.equal(songs[0]?.id, 's1');
    assert.ok(!('artwork' in (songs[0] ?? {})));
    await client.close();
  }, catalogFetch());
});

test('Connect MCP tools route commands for the token account and return device-confirmed state', async () => {
  const state = {
    activeDeviceId: 'browser', isPlaying: true, positionSec: 3, positionAt: Date.now(),
    volume: 0.8, shuffle: false, repeat: 'off', ownershipEpoch: 2, rev: 1, queue: []
  };
  const devices = [{ deviceId: 'browser', name: 'Browser', kind: 'web', isOnline: true, isActive: true, canPlay: true, protocolVersion: 3 }];
  const writes: Array<{ name: string; args: Record<string, unknown> }> = [];
  const users = new Set<unknown>();
  let outcomeReads = 0;
  const gateway: McpConnectGateway = {
    async query(name, args) {
      users.add(args?.userId);
      if (name === 'connect:mcpDevices') return devices;
      if (name === 'connect:mcpState') return state;
      assert.equal(name, 'connect:mcpOutcome');
      assert.equal(args?.commandId, 'receipt');
      outcomeReads++;
      return outcomeReads % 2 === 1 ? { status: 'pending' } : { status: 'done', state: { ...state, isPlaying: false } };
    },
    async mutation(name, args = {}) {
      users.add(args.userId);
      writes.push({ name, args });
      return { commandId: 'receipt' };
    }
  };
  await withServer(async (baseUrl, accessToken) => {
    const client = await connectClient(baseUrl, accessToken);
    try {
      const listed = await client.callTool({ name: 'list_devices', arguments: {} });
      assert.deepEqual(JSON.parse(textOf(asTextResult(listed))), devices);
      const playing = await client.callTool({ name: 'get_now_playing', arguments: {} });
      assert.equal(JSON.parse(textOf(asTextResult(playing))).device.name, 'Browser');
      const steps: Array<[string, Record<string, unknown>, string, unknown?]> = [
        ['pause', {}, 'pause'],
        ['play', {}, 'play'],
        ['next_track', {}, 'next'],
        ['previous_track', {}, 'prev'],
        ['seek', { seconds: 40 }, 'seek', { sec: 40 }],
        ['set_volume', { volume: 0.3 }, 'volume', { v: 0.3 }],
        ['set_shuffle', { enabled: true }, 'shuffle', { on: true }],
        ['set_repeat', { mode: 'one' }, 'repeat', { mode: 'one' }],
        ['transfer_playback', { deviceId: 'phone' }, 'take_over']
      ];
      for (const [name, args, kind, payload] of steps) {
        const response = await client.callTool({ name, arguments: args });
        assert.equal(response.isError, undefined);
        assert.equal(JSON.parse(textOf(asTextResult(response))).nowPlaying.isPlaying, false);
        const written = writes.at(-1);
        if (kind === 'take_over') {
          assert.equal(written?.name, 'connect:mcpTransfer');
          assert.equal(written.args.targetDeviceId, 'phone');
        } else {
          assert.equal(written?.name, 'connect:mcpSend');
          assert.equal(written.args.targetDeviceId, undefined);
          assert.equal(written.args.kind, kind);
          assert.deepEqual(written.args.args, payload);
        }
        assert.equal(written.args.expectedOwnershipEpoch, undefined);
        assert.equal(typeof written.args.requestId, 'string');
      }
      assert.equal(writes.length, 9);
      assert.equal(outcomeReads, 18);
      assert.equal(users.size, 1);
      assert.equal(typeof [...users][0], 'string');
    } finally {
      await client.close();
    }
  }, fakeFetch, gateway);
});

function asTextResult(value: unknown): Parameters<typeof textOf>[0] {
  assert.ok(value && typeof value === 'object' && 'content' in value && Array.isArray(value.content));
  return { content: value.content };
}

test('MCP saves the live queue and sends protocol-fenced edits as one command each', async () => {
  const track = { ref: 'saavn:song-1', title: 'Test Song', artist: 'Test Artist', artwork: '', duration: 180 };
  const state = {
    activeDeviceId: 'browser', song: track, isPlaying: true, positionSec: 3, positionAt: Date.now(),
    volume: 0.8, shuffle: false, repeat: 'off', ownershipEpoch: 4, rev: 2, queue: [track]
  };
  const writes: Array<Record<string, unknown>> = [];
  let outdated = false;
  const gateway: McpConnectGateway = {
    async query(name) {
      if (name === 'connect:mcpState') return state;
      assert.equal(name, 'connect:mcpOutcome');
      return { status: 'done', state };
    },
    async mutation(name, args = {}) {
      assert.equal(name, 'connect:mcpSend');
      if (outdated) throw Object.assign(new Error('must not leak'), { data: { code: 'update_required' } });
      writes.push(args);
      return { commandId: 'receipt' };
    }
  };
  await withServer(async (baseUrl, accessToken) => {
    const client = await connectClient(baseUrl, accessToken);
    try {
      const get = await client.callTool({ name: 'get_queue', arguments: {} });
      assert.deepEqual(JSON.parse(textOf(asTextResult(get))).songs, [{ ...track, index: 0 }]);
      const steps: Array<[string, Record<string, unknown>, string]> = [
        ['add_to_queue', { songIds: ['song-1'], position: 'next' }, 'queue_add'],
        ['remove_from_queue', { index: 0, ref: track.ref }, 'queue_remove'],
        ['move_in_queue', { from: 0, to: 1, ref: track.ref }, 'queue_move'],
        ['clear_queue', {}, 'queue_clear']
      ];
      for (const [name, args, kind] of steps) {
        const reply = await client.callTool({ name, arguments: args });
        assert.equal(reply.isError, undefined, textOf(asTextResult(reply)));
        assert.equal(writes.at(-1)?.kind, kind);
        assert.equal(writes.at(-1)?.expectedOwnershipEpoch, undefined);
        assert.deepEqual(JSON.parse(textOf(asTextResult(reply))).songs, [{ ...track, index: 0 }]);
      }
      assert.deepEqual(writes[0]?.args, {
        song: { ...track, artwork: 'https://img/song.jpg' }, more: [], next: true
      });
      const saved = await client.callTool({ name: 'save_queue_as_playlist', arguments: { name: 'Live selection' } });
      const entry = JSON.parse(textOf(asTextResult(saved)));
      assert.equal(entry.added, 1);
      const playlist = await client.callTool({ name: 'get_playlist', arguments: { playlistId: entry.id } });
      assert.equal(JSON.parse(textOf(asTextResult(playlist))).total, 1);
      outdated = true;
      const error = await client.callTool({ name: 'clear_queue', arguments: {} });
      assert.equal(error.isError, true);
      assert.match(textOf(asTextResult(error)), /Update Allegra/);
      assert.equal(writes.length, 4);
    } finally {
      await client.close();
    }
  }, fakeFetch, gateway);
});

test('a library-only grant cannot expose playback tools or add playback through refresh', async () => {
  await withServer(async (baseUrl, accessToken, sessionToken) => {
    const client = await connectClient(baseUrl, accessToken);
    try {
      const { tools } = await client.listTools();
      assert.ok(tools.some(({ name }) => name === 'list_playlists'));
      assert.ok(!tools.some(({ name }) => name === 'list_devices'));
    } finally {
      await client.close();
    }
    const { refreshToken, clientId } = await connectToken(baseUrl, sessionToken);
    const token = await fetch(`${baseUrl}/api/oauth/token`, {
      method: 'POST',
      headers: { 'content-type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ grant_type: 'refresh_token', refresh_token: refreshToken, client_id: clientId, scope: 'music playback' })
    });
    assert.equal(token.status, 400);
    assert.equal((await token.json() as { error: string }).error, 'invalid_scope');
  });
});

test('play-anything resolves an ordered selection and sends one Connect command per tool', async () => {
  const second = { ...rawSong, id: 'song-2', name: 'Second Track', downloadUrl: [{ quality: '320kbps', url: 'https://cdn.example/second.mp4' }] };
  const apiSongs = [rawSong, second];
  const fetchCatalog: typeof fetch = async (input) => {
    const url = new URL(String(input));
    const json = (data: unknown) => new Response(JSON.stringify({ success: true, data }), {
      headers: { 'content-type': 'application/json' }
    });
    if (url.pathname.endsWith('/search/artists')) return json({ results: [{ id: 'artist-1', name: 'Test Artist' }] });
    if (url.pathname.endsWith('/artists')) return json({ id: 'artist-1', name: 'Test Artist', topSongs: apiSongs });
    if (url.pathname.endsWith('/albums')) return json({ id: 'album-1', name: 'Album', songs: apiSongs });
    if (url.pathname.endsWith('/suggestions')) return json({ results: [second] });
    if (url.pathname.endsWith('/search/songs')) return json({ results: apiSongs });
    if (url.pathname.endsWith('/songs')) {
      const ids = url.searchParams.get('ids')?.split(',') ?? [];
      return json(apiSongs.filter(({ id }) => ids.includes(id)));
    }
    if (url.pathname.endsWith('/songs/song-2')) return json(second);
    if (url.pathname.endsWith('/songs/song-1')) return json(rawSong);
    return json({ results: [] });
  };
  const writes: Array<{ song: { ref: string }; queue: Array<{ ref: string }> }> = [];
  const selection = z.object({ song: z.object({ ref: z.string() }), queue: z.array(z.object({ ref: z.string() })) });
  const gateway: McpConnectGateway = {
    async query(name) {
      assert.equal(name, 'connect:mcpOutcome');
      return { status: 'done', state: null };
    },
    async mutation(name, args) {
      assert.equal(name, 'connect:mcpSend');
      assert.equal(args?.kind, 'play_song');
      writes.push(selection.parse(args?.args));
      return { commandId: `receipt-${writes.length}` };
    }
  };
  await withServer(async (baseUrl, accessToken) => {
    const client = await connectClient(baseUrl, accessToken);
    try {
      const call = async (name: string, args: Record<string, unknown> = {}) => {
        const value = await client.callTool({ name, arguments: args });
        assert.equal(value.isError, undefined, textOf(asTextResult(value)));
        return value;
      };
      const created = await call('create_playlist', { name: 'Album order', songIds: ['song-1', 'song-2'] });
      const playlist = JSON.parse(textOf(asTextResult(created))) as { id: string };
      await call('record_feedback', { songId: 'song-2', action: 'like' });
      await call('play_song', { songId: 'song-2' });
      await call('play_song', { query: 'Test Song', artist: 'Test Artist' });
      await call('play_playlist', { playlistId: playlist.id });
      await call('play_liked_songs');
      await call('play_album', { albumId: 'album-1', fromSongId: 'song-2' });
      await call('play_artist', { artist: 'Test Artist', fromSongId: 'song-1', shuffle: true });
      const mix = await call('play_mix', { playlistIds: [playlist.id], artists: ['Test Artist'], saveAs: 'Saved mix' });
      assert.ok(asTextResult(mix).content.some((content) => content.text?.includes('playlistId')));
      await call('play_radio', { songId: 'song-1' });
      assert.deepEqual(writes.map(({ song, queue }) => [song.ref, ...queue.map(({ ref }) => ref)]), [
        ['saavn:song-2'], ['saavn:song-1'], ['saavn:song-1', 'saavn:song-2'], ['saavn:song-2'],
        ['saavn:song-2'], ['saavn:song-1', 'saavn:song-2'],
        [writes[6]?.song.ref, writes[6]?.queue[0]?.ref], ['saavn:song-1', 'saavn:song-2']
      ]);
      assert.deepEqual(new Set([writes[6]?.song.ref, writes[6]?.queue[0]?.ref]), new Set(['saavn:song-1', 'saavn:song-2']));
    } finally {
      await client.close();
    }
  }, fetchCatalog, gateway);
});
