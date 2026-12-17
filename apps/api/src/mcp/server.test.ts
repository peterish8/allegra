import assert from 'node:assert/strict';
import { createHash, randomBytes } from 'node:crypto';
import { createServer, type Server } from 'node:http';
import test from 'node:test';

import { Client } from '@modelcontextprotocol/sdk/client/index.js';
import { StreamableHTTPClientTransport } from '@modelcontextprotocol/sdk/client/streamableHttp.js';
import type { Transport } from '@modelcontextprotocol/sdk/shared/transport.js';

import { createApp } from '../app.js';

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
export async function connectToken(baseUrl: string, sessionToken: string): Promise<{ accessToken: string; refreshToken: string; clientId: string }> {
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
    body: JSON.stringify({ request, decision: 'allow' })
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
async function withServer(run: (baseUrl: string, accessToken: string, sessionToken: string) => Promise<void>): Promise<void> {
  const app = createApp({
    version: 'test',
    jwtSecret: 'test-secret',
    saavnApiUrl: 'https://saavn.test/api',
    gaanaApiUrl: 'https://gaana.test/api',
    lrclibApiUrl: 'https://lrclib.test/api',
    fetchImpl: fakeFetch,
    rateLimit: false,
    allowedOrigin: 'http://localhost:5173'
  });
  const server: Server = createServer(app);
  await new Promise<void>((resolve) => server.listen(0, resolve));
  const address = server.address();
  const port = typeof address === 'object' && address ? address.port : 0;
  const baseUrl = `http://127.0.0.1:${port}`;
  try {
    const authResponse = await fetch(`${baseUrl}/api/auth/anon`, { method: 'POST' });
    const authBody = (await authResponse.json()) as { data: { token: string } };
    const { accessToken } = await connectToken(baseUrl, authBody.data.token);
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
    for (const expected of ['get_taste_profile', 'get_listening_stats', 'search_catalog', 'get_recommendations', 'log_listen', 'record_feedback', 'list_playlists', 'get_playlist', 'get_liked_songs', 'create_playlist', 'rename_playlist', 'delete_playlist', 'add_song_to_playlist', 'remove_song_from_playlist', 'share_playlist']) {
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
