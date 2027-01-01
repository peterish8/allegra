import { normalizeQuery } from '@shared/typeahead';

/** What was searched for in this browser, newest first. It stays here and is forgotten on sign-out. */
const KEY = 'allegra.recent-searches';
const LIMIT = 8;
const MAX_LENGTH = 80;

export function withSearch(list: readonly string[], query: string): string[] {
  const text = query.trim().replace(/\s+/g, ' ').slice(0, MAX_LENGTH);
  // One letter is a step on the way to a search, not a search.
  if (text.length < 2) return [...list];
  const key = normalizeQuery(text);
  return [text, ...list.filter((old) => normalizeQuery(old) !== key)].slice(0, LIMIT);
}

export function readSearches(store: Pick<Storage, 'getItem'>): string[] {
  try {
    const value: unknown = JSON.parse(store.getItem(KEY) ?? '[]');
    return Array.isArray(value) ? value.filter((entry): entry is string => typeof entry === 'string').slice(0, LIMIT) : [];
  } catch {
    return [];
  }
}

/** Storage can be full or blocked. Search works the same without it. */
export function rememberSearch(query: string): void {
  try {
    window.localStorage.setItem(KEY, JSON.stringify(withSearch(readSearches(window.localStorage), query)));
  } catch { /* nothing to keep it in */ }
}

export function recentSearches(): string[] {
  try {
    return readSearches(window.localStorage);
  } catch {
    return [];
  }
}

export function forgetSearches(): void {
  try {
    window.localStorage.removeItem(KEY);
  } catch { /* nothing was kept */ }
}
