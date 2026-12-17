import assert from 'node:assert/strict';
import test from 'node:test';

import { safeRedirect, sealedRequestFrom } from './assistantConnect.ts';
import { parseRoute, paths } from './routes.ts';

test('the connect page has its own route and nothing below it', () => {
  assert.equal(parseRoute(paths.connect).view, 'connect');
  assert.equal(parseRoute('/connect/extra').view, 'home');
});

test('the connect page reads the sealed request from the address', () => {
  assert.equal(sealedRequestFrom('?request=abc.def.ghi'), 'abc.def.ghi');
  assert.equal(sealedRequestFrom('?other=1'), null);
  assert.equal(sealedRequestFrom('?request='), null);
  assert.equal(sealedRequestFrom(`?request=${'a'.repeat(5000)}`), null);
});

test('after an answer the browser only goes to a web address', () => {
  assert.equal(safeRedirect('https://claude.ai/api/mcp/auth_callback?code=x&state=y'), 'https://claude.ai/api/mcp/auth_callback?code=x&state=y');
  assert.equal(safeRedirect('http://localhost:9999/callback?code=x'), 'http://localhost:9999/callback?code=x');
  assert.equal(safeRedirect('javascript:alert(1)'), null);
  assert.equal(safeRedirect('data:text/html,hi'), null);
  assert.equal(safeRedirect('not a url'), null);
});
