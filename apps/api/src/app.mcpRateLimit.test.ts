import assert from 'node:assert/strict';
import test from 'node:test';
import request from 'supertest';

import { createApp } from './app.js';

const app = () => createApp({
  version: 'test', jwtSecret: 'test-secret', saavnApiUrl: 'https://saavn.test/api', gaanaApiUrl: 'https://gaana.test/api',
  fetchImpl: (async () => { throw new Error('no network in this test'); }) as typeof fetch,
  rateLimit: {
    mcp: { windowMs: 60_000, limit: 1 },
    mcpPerIp: { windowMs: 60_000, limit: 3 }
  }
});

const call = (server: ReturnType<typeof app>, token: string) =>
  request(server).post('/api/mcp').set('authorization', `Bearer ${token}`).send({ jsonrpc: '2.0', id: 1, method: 'tools/list' });

test('each connected assistant has its own MCP bucket, even from one shared IP', async () => {
  const server = app();
  // Unknown tokens fail auth (401), but the request still counts against that token's bucket.
  assert.equal((await call(server, 'token-a')).status, 401);
  assert.equal((await call(server, 'token-a')).status, 429);
  assert.equal((await call(server, 'token-b')).status, 401, 'a second assistant is not throttled by the first');
});

test('a looser per-IP ceiling still caps a flood of different tokens', async () => {
  const server = app();
  for (const token of ['t1', 't2', 't3']) assert.equal((await call(server, token)).status, 401);
  assert.equal((await call(server, 't4')).status, 429);
});

test('a trailing slash or other casing still lands in the MCP buckets', async () => {
  const server = app();
  assert.equal((await call(server, 'token-c')).status, 401);
  const slashed = await request(server).post('/api/MCP/').set('authorization', 'Bearer token-c').send({ jsonrpc: '2.0', id: 1, method: 'tools/list' });
  assert.equal(slashed.status, 429);
});
