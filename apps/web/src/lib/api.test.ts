import assert from 'node:assert/strict';
import test from 'node:test';
import { isShared } from './api';

test('only public catalog reads can omit the listener token', () => {
  for (const path of ['search?q=test', 'albums/a', 'artists/a', 'songs/a', 'home', 'charts', 'artwork/a']) {
    assert.equal(isShared('/api/' + path), true, path);
    assert.equal(isShared('/api/' + path, 'POST'), false, path);
  }
  for (const path of ['me', 'me/library', 'libraries', 'radio', 'lyrics/a', 'search-history']) {
    assert.equal(isShared('/api/' + path), false, path);
  }
});
