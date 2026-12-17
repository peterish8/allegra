import { createHash, randomBytes } from 'node:crypto';
import { existsSync } from 'node:fs';
import { performance } from 'node:perf_hooks';
import { setTimeout as delay } from 'node:timers/promises';
import { Client } from '@modelcontextprotocol/sdk/client/index.js';
import { StreamableHTTPClientTransport } from '@modelcontextprotocol/sdk/client/streamableHttp.js';
import type { Transport } from '@modelcontextprotocol/sdk/shared/transport.js';
import type { Page } from '@playwright/test';

import { expect, expectPlaying, startPlayback, test } from './helpers';

const session = process.env.E2E_CONNECT_STATE ?? 'output/playwright/connect-state.json';
const api = 'http://localhost:8080';
const resource = `${api}/api/mcp`;

test.use({ storageState: session });

test.beforeAll(() => {
  test.skip(!existsSync(session), 'A signed-in local Allegra session is required.');
});

async function authorize(page: Page): Promise<string> {
  const sessionToken = await page.evaluate(() => Object.entries(localStorage)
    .find(([key]) => key.startsWith('__convexAuthJWT'))?.[1]);
  expect(Boolean(sessionToken), 'A signed-in local session is required.').toBe(true);
  const redirect = 'http://localhost:9999/mcp-test';
  const registered = await fetch(`${api}/api/oauth/register`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ client_name: 'Allegra local playback test', redirect_uris: [redirect] })
  });
  expect(registered.status).toBe(201);
  const { client_id: client } = await registered.json() as { client_id: string };
  const verifier = randomBytes(48).toString('base64url');
  const params = new URLSearchParams({
    response_type: 'code', client_id: client, redirect_uri: redirect,
    code_challenge: createHash('sha256').update(verifier).digest('base64url'),
    code_challenge_method: 'S256', resource
  });
  const consent = await fetch(`${api}/api/oauth/authorize?${params}`, { redirect: 'manual' });
  expect(consent.status).toBe(302);
  const request = new URL(consent.headers.get('location') ?? '').searchParams.get('request');
  expect(Boolean(request)).toBe(true);
  const approved = await fetch(`${api}/api/oauth/approve`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${sessionToken}` },
    body: JSON.stringify({ request, decision: 'allow', approvePlayback: true })
  });
  expect(approved.status).toBe(200);
  const { data: { redirectTo } } = await approved.json() as { data: { redirectTo: string } };
  const code = new URL(redirectTo).searchParams.get('code');
  expect(Boolean(code)).toBe(true);
  const token = await fetch(`${api}/api/oauth/token`, {
    method: 'POST',
    body: new URLSearchParams({
      grant_type: 'authorization_code', code: code ?? '', client_id: client,
      redirect_uri: redirect, code_verifier: verifier, resource
    })
  });
  expect(token.status).toBe(200);
  const grant = await token.json() as { access_token: string; scope: string };
  expect(grant.scope.split(' ')).toContain('playback');
  return grant.access_token;
}

interface Track { ref: string }
interface Playing { nowPlaying: { song: Track; isPlaying: boolean; deviceId: string; volume: number } | null }
interface Device { deviceId: string; isActive: boolean; isOnline: boolean }
interface Queue { songs: Array<Track & { index: number }> }

test('an authorized MCP client controls and transfers the real web player', async ({ page, context, baseURL }, info) => {
  test.skip(baseURL !== 'http://localhost:5173', 'The MCP benchmark uses the local development app.');
  test.setTimeout(180_000);
  await startPlayback(page);
  const client = new Client({ name: 'Allegra playback benchmark', version: '1' });
  const token = await authorize(page);
  await client.connect(new StreamableHTTPClientTransport(new URL(resource), {
    requestInit: { headers: { authorization: `Bearer ${token}` } }
  }) as unknown as Transport);
  async function call<T>(name: string, args: Record<string, unknown> = {}): Promise<T> {
    const response = await client.callTool({ name, arguments: args });
    const output = Array.isArray(response.content) ? response.content[0] : undefined;
    expect(output?.type).toBe('text');
    if (output?.type !== 'text') throw new Error(`No tool response from ${name}`);
    expect(response.isError, output.text).not.toBe(true);
    return JSON.parse(output.text) as T;
  }

  const times: number[] = [];
  const seen: number[] = [];
  try {
    await expect.poll(async () => (await call<Playing>('get_now_playing')).nowPlaying?.isPlaying).toBe(true);
    // Warm the route and observer once before taking the samples.
    const initial = await call<Playing>('get_now_playing');
    expect(initial.nowPlaying?.isPlaying).toBe(true);
    for (let index = 0; index < 16; index++) {
      const paused = index % 2 === 0;
      const at = performance.now();
      const visible = page.waitForFunction((expected) => document.querySelector('audio')?.paused === expected, paused);
      const observe = visible.then(() => seen.push(performance.now() - at));
      const reply = await call<Playing>(paused ? 'pause' : 'play');
      times.push(performance.now() - at);
      expect(reply.nowPlaying?.isPlaying).toBe(!paused);
      await observe;
    }
    const stat = (items: number[], part: number) => {
      const values = [...items].sort((a, b) => a - b);
      return Math.round(values[Math.ceil(part * values.length) - 1] ?? 0);
    };
    info.annotations.push({
      type: 'MCP latency',
      description: `16 alternating pause/play commands. Acknowledgement p50 ${stat(times, 0.5)} ms, p95 ${stat(times, 0.95)} ms. Browser state p50 ${stat(seen, 0.5)} ms, p95 ${stat(seen, 0.95)} ms.`
    });
    await delay(10_000);
    const queue = await call<Queue>('get_queue');
    if (queue.songs.length > 1) {
      const first = queue.songs[0]!;
      const moved = await call<Queue>('move_in_queue', { from: first.index, to: 1, ref: first.ref });
      expect(moved.songs[1]?.ref).toBe(first.ref);
    }
    const second = await context.newPage();
    await second.goto('/?connectDevice=mcp-benchmark');
    const deviceId = `${initial.nowPlaying?.deviceId}:mcp-benchmark`;
    await expect.poll(async () => {
      const devices = await call<Device[]>('list_devices');
      return devices.some((device) => device.deviceId === deviceId && device.isOnline && !device.isActive);
    }).toBe(true);
    const moved = await call<Playing>('transfer_playback', { deviceId });
    expect(moved.nowPlaying?.deviceId).toBe(deviceId);
    await expectPlaying(second);
    await page.waitForFunction(() => document.querySelector('audio')?.paused === true);
  } finally {
    await client.close();
  }
});
