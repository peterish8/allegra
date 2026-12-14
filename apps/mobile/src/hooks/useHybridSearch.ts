/**
 * One tab of the hybrid search for a screen: waits for a pause in typing, shows the engine's answer as it
 * grows (cached, partial, then done), and loads the next page on request. Each place that shows results passes
 * its own `owner`, so two screens searching the same tab never cancel each other.
 */
import { useCallback, useEffect, useState } from 'react';
import { SEARCH_TIMINGS, searchDelayMs } from '../services/search/hybrid/config';
import type { SearchSnapshot, SearchTab } from '../services/search/hybrid/engine';
import { restoreRecentSearches, searchEngine } from '../services/search/hybrid/searchService';

/** Letters, not UTF-16 units, so a two-letter Tamil or Hindi query counts as two. */
export const letterCount = (text: string): number => [...text.trim()].length;

export function useHybridSearch(query: string, tab: SearchTab, enabled: boolean, owner: string) {
  const q = query.trim();
  const [snapshot, setSnapshot] = useState<SearchSnapshot | null>(null);
  const [attempt, setAttempt] = useState(0);
  const active = enabled && letterCount(q) >= SEARCH_TIMINGS.minChars;

  useEffect(() => {
    if (!active) return;
    // A query with a fresh answer kept is shown at once; anything else waits for a pause in typing.
    const delay = searchDelayMs(q, 'full', SEARCH_TIMINGS, searchEngine.cacheState(q, tab) === 'fresh');
    if (delay === null) return;
    let stop: (() => void) | null = null;
    let live = true;
    const timer = setTimeout(() => {
      // Answers saved by the last launch are read first, so a repeated search can show at once.
      restoreRecentSearches().then(() => {
        if (live) stop = searchEngine.search(q, tab, setSnapshot, owner);
      });
    }, delay);
    return () => {
      live = false;
      clearTimeout(timer);
      stop?.();
    };
  }, [active, q, tab, owner, attempt]);

  const loadMore = useCallback(() => searchEngine.loadMore(tab, owner), [tab, owner]);
  const retry = useCallback(() => setAttempt(n => n + 1), []);
  const current = active && snapshot && snapshot.query === q && snapshot.tab === tab ? snapshot : null;
  return { snapshot: current, loadMore, retry, active };
}
