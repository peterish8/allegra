import assert from 'node:assert/strict';
import { test } from 'node:test';

import { readSearches, withSearch } from './recentSearches';

test('the newest search leads, once, whatever its case or spacing', () => {
  assert.deepEqual(withSearch(['Anirudh', 'kesariya'], '  KESARIYA '), ['KESARIYA', 'Anirudh']);
  assert.deepEqual(withSearch(['a b'], 'A   B'), ['A B']);
});

test('a single letter is not a search, and the list stays short', () => {
  assert.deepEqual(withSearch(['one'], 'a'), ['one']);
  assert.equal(withSearch(['1a', '2a', '3a', '4a', '5a', '6a', '7a', '8a'], 'new').length, 8);
});

test('broken storage reads as empty', () => {
  assert.deepEqual(readSearches({ getItem: () => '{oops' }), []);
  assert.deepEqual(readSearches({ getItem: () => '[1,"ok",null]' }), ['ok']);
  assert.deepEqual(readSearches({ getItem: () => null }), []);
});
