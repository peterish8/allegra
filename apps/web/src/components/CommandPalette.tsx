import { paths } from '../lib/routes';
import { ArrowRight, Clock, Compass, Disc3, Heart, House, Library, ListMusic, Search, Settings, Sparkles, User } from 'lucide-react';
import { AnimatePresence, motion, useReducedMotion } from 'motion/react';
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import type { KeyboardEvent, ReactNode } from 'react';
import { createPortal } from 'react-dom';

import type { UnifiedSong } from '@shared/types';
import type { PerformanceAttempt } from '@shared/performanceTrace';
import { PrefixCache, TYPEAHEAD_DEBOUNCE_MS, matchesQuery } from '@shared/typeahead';

import { useFocusTrap } from '../hooks/useFocusTrap';
import { suggestSongs } from '../lib/api';
import { webPerformanceTrace } from '../lib/performanceTrace';
import { forgetSearches, recentSearches, rememberSearch } from '../lib/recentSearches';
import { onBeforeSignOut } from '../lib/signOutHooks';
import { motionTokens, spring } from '../motion';

/**
 * Global command palette, after Watermelon's "Command Search": the search pill morphs into a sheet
 * (shared layoutId), results are grouped into sections, and a highlight slides between rows.
 * Songs are searched on every keystroke: the longest prefix already answered shows at once,
 * narrowed to what still matches, and the live answer replaces it. Enter plays what you typed
 * without leaving the page, as a song radio.
 */

interface CommandPaletteProps {
  readonly open: boolean;
  readonly onOpen: () => void;
  readonly onClose: () => void;
  /** What the pill shows when a Discover search is active. */
  readonly activeQuery: string;
  readonly recent: readonly UnifiedSong[];
  readonly onPlaySong: (song: UnifiedSong, queue: UnifiedSong[]) => void;
  /** A search hit: plays the song and starts its radio. */
  readonly onPlayFromSearch: (song: UnifiedSong) => void;
  readonly onOpenArtist: (name: string) => void;
  readonly onNavigate: (path: string) => void;
  readonly onSearchAll: (query: string) => void;
  readonly onClearSearch: () => void;
  /** Sends what was typed to the DJ as a request, without leaving the page. */
  readonly onAskDj?: (query: string) => void;
  /** `icon` shows only the magnifier (the DJ page keeps its top clear); the default is the full pill. */
  readonly variant?: 'pill' | 'icon';
}

interface CommandItem {
  readonly id: string;
  readonly section: string;
  readonly title: string;
  readonly hint?: string;
  readonly icon: ReactNode;
  readonly art?: string;
  readonly run: () => void;
  /** Only fills the field: the sheet stays open. */
  readonly stays?: boolean;
}

const SHEET_ID = 'command-palette';
/** Typeahead answers for the whole visit, so backspacing and retyping never waits. */
const answers = new PrefixCache<UnifiedSong>();
/** Reopening soon carries on where it was left; later it starts clean. */
const RESUME_MS = 30 * 60_000;
let left: { readonly query: string; readonly at: number } | null = null;
const songText = (song: UnifiedSong): string => `${song.title} ${song.artist}`;

export function CommandPalette({ open, onOpen, onClose, activeQuery, recent, onPlaySong, onPlayFromSearch, onOpenArtist, onNavigate, onSearchAll, onClearSearch, onAskDj, variant = 'pill' }: CommandPaletteProps) {
  const reduced = useReducedMotion();
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<UnifiedSong[]>([]);
  const [searching, setSearching] = useState(false);
  const [failed, setFailed] = useState(false);
  // The row is remembered, not its place: an answer that lands late must not move the choice to another song.
  const [activeId, setActiveId] = useState<string | null>(null);
  const [searched, setSearched] = useState<readonly string[]>([]);
  const inputRef = useRef<HTMLInputElement | null>(null);
  const triggerRef = useRef<HTMLButtonElement | null>(null);
  const listRef = useRef<HTMLDivElement | null>(null);
  const sheetRef = useRef<HTMLDivElement | null>(null);
  const wasOpen = useRef(false);
  const traceGenerationRef = useRef(0);
  const traceAttemptRef = useRef<PerformanceAttempt | null>(null);
  const completedAttemptRef = useRef<PerformanceAttempt | null>(null);
  const committedAttemptRef = useRef<PerformanceAttempt | null>(null);
  const preserveTraceOnCloseRef = useRef(false);

  const trimmed = query.trim();
  const queryRef = useRef(query);
  queryRef.current = query;

  const close = useCallback((): void => {
    const attempt = traceAttemptRef.current;
    if (attempt && !preserveTraceOnCloseRef.current) webPerformanceTrace?.finish(attempt, 'aborted');
    onClose();
  }, [onClose]);

  useFocusTrap(open, sheetRef);

  // Every other overlay in the app locks document scroll while open; mirrors AuthDialog.
  useEffect(() => {
    if (!open) return undefined;
    const root = document.documentElement;
    const body = document.body;
    const previous = {
      rootOverflow: root.style.overflow,
      bodyOverflow: body.style.overflow,
      rootOverscroll: root.style.overscrollBehavior,
      bodyOverscroll: body.style.overscrollBehavior
    };
    root.style.overflow = 'hidden';
    body.style.overflow = 'hidden';
    root.style.overscrollBehavior = 'none';
    body.style.overscrollBehavior = 'none';
    return () => {
      root.style.overflow = previous.rootOverflow;
      body.style.overflow = previous.bodyOverflow;
      root.style.overscrollBehavior = previous.rootOverscroll;
      body.style.overscrollBehavior = previous.bodyOverscroll;
    };
  }, [open]);

  useEffect(() => onBeforeSignOut(async () => { left = null; forgetSearches(); }), []);

  // Coming back soon finds the last search, selected so typing replaces it. Focus goes back to the pill on closing.
  useEffect(() => {
    if (open) {
      setQuery(left && Date.now() - left.at < RESUME_MS ? left.query : '');
      setResults([]);
      setFailed(false);
      setActiveId(null);
      setSearched(recentSearches());
      const timer = window.setTimeout(() => { inputRef.current?.focus(); inputRef.current?.select(); }, 60);
      wasOpen.current = true;
      return () => window.clearTimeout(timer);
    }
    if (wasOpen.current) {
      wasOpen.current = false;
      left = { query: queryRef.current, at: Date.now() };
      const attempt = traceAttemptRef.current;
      if (attempt && !preserveTraceOnCloseRef.current) webPerformanceTrace?.finish(attempt, 'aborted');
      preserveTraceOnCloseRef.current = false;
      const timer = window.setTimeout(() => triggerRef.current?.focus(), 0);
      return () => window.clearTimeout(timer);
    }
    return undefined;
  }, [open]);

  useEffect(() => () => {
    const attempt = traceAttemptRef.current;
    if (attempt) webPerformanceTrace?.finish(attempt, 'aborted');
  }, []);

  // Every keystroke: answer from what is known now, then ask the network (previous request cancelled).
  useEffect(() => {
    if (!open || !trimmed) {
      setResults([]);
      setSearching(false);
      setFailed(false);
      return undefined;
    }
    const attempt = traceAttemptRef.current;
    const known = answers.instant(trimmed, songText);
    if (known) setResults([...known.items]);
    if (known?.exact) {
      if (attempt && webPerformanceTrace?.record(attempt, 'catalog.completed', { durationMs: 0, resultCount: known.items.length, cache: 'warm' })) {
        completedAttemptRef.current = attempt;
      }
      setSearching(false);
      setFailed(false);
      return undefined;
    }
    const controller = new AbortController();
    setSearching(true);
    const timer = window.setTimeout(() => {
      if (attempt) webPerformanceTrace?.record(attempt, 'search.dispatched');
      const requestStartedAt = attempt ? performance.now() : 0;
      suggestSongs(trimmed, controller.signal)
        .then((songs) => {
          if (controller.signal.aborted) return;
          if (attempt && webPerformanceTrace?.record(attempt, 'catalog.completed', {
            durationMs: performance.now() - requestStartedAt,
            resultCount: songs.length,
          })) completedAttemptRef.current = attempt;
          answers.set(trimmed, songs);
          setResults(songs);
          setFailed(false);
        })
        .catch(() => {
          if (!controller.signal.aborted) {
            setResults([]);
            setFailed(true);
            if (attempt) webPerformanceTrace?.finish(attempt, 'search-failure');
          }
        })
        .finally(() => {
          if (!controller.signal.aborted) setSearching(false);
        });
    }, TYPEAHEAD_DEBOUNCE_MS);
    return () => {
      controller.abort();
      window.clearTimeout(timer);
    };
  }, [open, trimmed]);

  useLayoutEffect(() => {
    const attempt = traceAttemptRef.current;
    if (!open || !attempt || completedAttemptRef.current !== attempt || committedAttemptRef.current === attempt) return;
    if (!webPerformanceTrace?.record(attempt, 'results.committed', { resultCount: results.length })) return;
    committedAttemptRef.current = attempt;
    if (results.length === 0) webPerformanceTrace.finish(attempt, 'empty', { resultCount: 0 });
  }, [open, results, searching, failed]);

  const go = useCallback((path: string) => () => onNavigate(path), [onNavigate]);

  const items = useMemo<CommandItem[]>(() => {
    const needle = trimmed.toLowerCase();
    const list: CommandItem[] = [];

    if (trimmed) {
      const all: CommandItem = { id: 'all', section: 'Search', title: `Search “${trimmed}”`, hint: 'All results', icon: <ArrowRight size={16} />, run: () => onSearchAll(trimmed) };
      const ask: CommandItem | null = onAskDj ? { id: 'ask-dj', section: 'Search', title: `Ask your DJ: “${trimmed}”`, hint: 'Plays it, queues it, or lines up more like it', icon: <Sparkles size={16} />, run: () => onAskDj(trimmed) } : null;
      // On the DJ page Enter asks the DJ instead of leaving for the search page.
      if (ask && variant === 'icon') list.push(ask, all);
      else list.push(all, ...(ask ? [ask] : []));
    }

    // Songs you played that match lead (no network wait), then the catalog's answer.
    const played = trimmed ? recent.filter((song) => matchesQuery(songText(song), trimmed)).slice(0, 2) : [];
    const playedIds = new Set(played.map((song) => song.id));
    [...played, ...results.filter((song) => !playedIds.has(song.id))].slice(0, 5).forEach((song) => {
      list.push({ id: `song-${song.id}`, section: 'Songs', title: song.title, hint: song.artist, icon: <Disc3 size={16} />, ...(song.artwork ? { art: song.artwork } : {}), run: () => onPlayFromSearch(song) });
    });

    // Credited names across the results; the one you typed comes first, so "arijit" offers Arijit Singh.
    const seen = new Set<string>();
    const names: string[] = [];
    results.forEach((song) => {
      song.artist.split(/,|&| feat\.? /i).map((part) => part.trim()).filter(Boolean).forEach((name) => {
        const key = name.toLowerCase();
        if (seen.has(key)) return;
        seen.add(key);
        names.push(name);
      });
    });
    names
      .sort((left, right) => Number(right.toLowerCase().includes(needle)) - Number(left.toLowerCase().includes(needle)))
      .slice(0, 3)
      .forEach((name) => {
        list.push({ id: `artist-${name.toLowerCase()}`, section: 'Artists', title: name, hint: 'Artist', icon: <User size={16} />, run: () => onOpenArtist(name) });
      });

    if (!trimmed) {
      searched.slice(0, 4).forEach((text) => {
        list.push({ id: `searched-${text}`, section: 'Recent searches', title: text, icon: <Search size={16} />, stays: true, run: () => setQuery(text) });
      });
      recent.slice(0, 4).forEach((song) => {
        list.push({ id: `recent-${song.id}`, section: 'Recently played', title: song.title, hint: song.artist, icon: <Clock size={16} />, ...(song.artwork ? { art: song.artwork } : {}), run: () => onPlaySong(song, [...recent]) });
      });
    }

    const destinations: CommandItem[] = [
      { id: 'go-home', section: 'Go to', title: 'Home', icon: <House size={16} />, run: go(paths.home) },
      { id: 'go-browse', section: 'Go to', title: 'Browse', icon: <Compass size={16} />, run: go(paths.discover) },
      { id: 'go-dj', section: 'Go to', title: 'Your DJ', hint: 'Ctrl+J asks it from anywhere', icon: <Sparkles size={16} />, run: go(paths.dj) },
      { id: 'go-library', section: 'Go to', title: 'Your library', icon: <Library size={16} />, run: go(paths.library) },
      { id: 'go-liked', section: 'Go to', title: 'Favorite songs', icon: <Heart size={16} />, run: go(paths.liked) },
      { id: 'go-playlists', section: 'Go to', title: 'Playlists', icon: <ListMusic size={16} />, run: go(paths.library) }
    ];
    const actions: CommandItem[] = [
      { id: 'settings', section: 'Settings', title: 'Open settings', hint: 'Playback, lyrics, karaoke, privacy', icon: <Settings size={16} />, run: go(paths.settings) }
    ];
    if (activeQuery) actions.unshift({ id: 'clear', section: 'Settings', title: 'Clear current search', icon: <Search size={16} />, run: onClearSearch });

    [...destinations, ...actions].forEach((item) => {
      if (!needle || item.title.toLowerCase().includes(needle)) list.push(item);
    });
    return list;
  }, [trimmed, results, recent, searched, activeQuery, go, onSearchAll, onPlaySong, onPlayFromSearch, onOpenArtist, onClearSearch, onAskDj, variant]);

  const sections = useMemo(() => {
    const map = new Map<string, CommandItem[]>();
    items.forEach((item) => map.set(item.section, [...(map.get(item.section) ?? []), item]));
    return [...map.entries()];
  }, [items]);

  const active = Math.max(0, items.findIndex((item) => item.id === activeId));
  const setActive = (index: number): void => setActiveId(items[index]?.id ?? null);
  useEffect(() => { setActiveId(null); }, [trimmed]);

  // Keep the highlighted row in view while arrowing through a long list.
  useEffect(() => {
    listRef.current?.querySelector<HTMLElement>('[data-active="true"]')?.scrollIntoView({ block: 'nearest' });
  }, [active]);

  const choose = useCallback((item: CommandItem | undefined) => {
    if (!item) return;
    if (item.stays) {
      item.run();
      inputRef.current?.focus();
      return;
    }
    if (trimmed && (item.id === 'all' || item.id.startsWith('song-') || item.id.startsWith('artist-'))) rememberSearch(trimmed);
    const attempt = traceAttemptRef.current;
    const selectedSearchSong = item.id.startsWith('song-') && trimmed.length > 0 && results.some((song) => `song-${song.id}` === item.id);
    if (attempt && (selectedSearchSong || item.id === 'all')) preserveTraceOnCloseRef.current = true;
    else if (attempt) webPerformanceTrace?.finish(attempt, 'aborted');
    close();
    item.run();
  }, [close, results, trimmed]);

  const onKeyDown = (event: KeyboardEvent<HTMLElement>): void => {
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      setActive(items.length === 0 ? 0 : (active + 1) % items.length);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      setActive(items.length === 0 ? 0 : (active - 1 + items.length) % items.length);
    } else if (event.key === 'Enter') {
      event.preventDefault();
      choose(items[active]);
    } else if (event.key === 'Escape') {
      event.preventDefault();
      event.stopPropagation();
      close();
    }
  };

  const onQueryChange = (value: string): void => {
    const attempt = webPerformanceTrace?.beginAttempt('web.search-to-play', ++traceGenerationRef.current, { scenario: 'online' }) ?? null;
    traceAttemptRef.current = attempt;
    completedAttemptRef.current = null;
    committedAttemptRef.current = null;
    preserveTraceOnCloseRef.current = false;
    if (attempt) webPerformanceTrace?.record(attempt, 'query.changed');
    setQuery(value);
  };

  // Keep the shared pill-to-sheet geometry in one clean pass; the corners settle with the panel
  // instead of lingering in a soft capsule shape while the layout spring finishes.
  const morph = reduced
    ? { type: 'tween' as const, duration: motionTokens.duration.instant, ease: motionTokens.ease.standard }
    : { type: 'tween' as const, duration: motionTokens.duration.slow, ease: motionTokens.ease.decelerate };

  return (
    <>
      {/* The pill keeps its slot while the sheet is open, so the top bar never reflows. */}
      <div className={`cmdk-slot${variant === 'icon' ? ' cmdk-slot--icon' : ''}`}>
        <AnimatePresence initial={false}>
          {!open ? (
            <motion.button
              key="trigger"
              ref={triggerRef}
              type="button"
              layoutId={SHEET_ID}
              className={`search-box cmdk-trigger${variant === 'icon' ? ' cmdk-trigger--icon' : ''}`}
              style={{ borderRadius: 999 }}
              transition={morph}
              onClick={onOpen}
              aria-haspopup="dialog"
              aria-label="Search music"
              title={variant === 'icon' ? 'Search music · Ctrl+K' : undefined}
            >
              <Search size={17} aria-hidden="true" />
              {variant === 'icon' ? null : <>
                <span className={`cmdk-trigger-text ${activeQuery ? 'has-value' : ''}`}>{activeQuery || 'Search music'}</span>
                {activeQuery ? (
                  <span
                    className="search-clear"
                    role="button"
                    tabIndex={0}
                    aria-label="Clear search"
                    onClick={(event) => { event.stopPropagation(); onClearSearch(); }}
                    onKeyDown={(event) => { if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); event.stopPropagation(); onClearSearch(); } }}
                  >×</span>
                ) : <kbd>⌘ K</kbd>}
              </>}
            </motion.button>
          ) : null}
        </AnimatePresence>
      </div>

      {createPortal(
        <AnimatePresence>
          {open ? (
            <div className="cmdk-layer" key="layer">
              <motion.div
                className="cmdk-scrim"
                initial={{ opacity: 0 }}
                animate={{ opacity: 1 }}
                exit={{ opacity: 0 }}
                transition={{ duration: motionTokens.duration.base, ease: motionTokens.ease.standard }}
                onClick={close}
              />
              <motion.div
                ref={sheetRef}
                layoutId={SHEET_ID}
                className="cmdk-sheet"
                style={{ borderRadius: 22 }}
                role="dialog"
                aria-modal="true"
                aria-label="Search and commands"
                transition={morph}
                onKeyDown={onKeyDown}
              >
                <div className="cmdk-input-row">
                  <Search size={18} aria-hidden="true" />
                  <input
                    ref={inputRef}
                    value={query}
                    onChange={(event) => onQueryChange(event.target.value)}
                    placeholder="Search songs, artists…"
                    role="combobox"
                    aria-expanded="true"
                    aria-controls="cmdk-list"
                    aria-activedescendant={items[active] ? `cmdk-${items[active].id}` : undefined}
                    autoComplete="off"
                    spellCheck={false}
                  />
                  {searching ? <span className="cmdk-spinner" aria-label="Searching" /> : null}
                  <kbd>Esc</kbd>
                  <button type="button" className="cmdk-cancel" onClick={close}>Cancel</button>
                </div>

                <motion.div
                  className="cmdk-body"
                  initial={{ opacity: 0 }}
                  animate={{ opacity: 1 }}
                  transition={{ duration: motionTokens.duration.base, delay: reduced ? 0 : 0.08 }}
                >
                  <div id="cmdk-list" ref={listRef} role="listbox" className="cmdk-list">
                    {sections.map(([name, rows]) => (
                      <div key={name} className="cmdk-section" role="group" aria-label={name}>
                        <h3>{name}</h3>
                        {rows.map((item) => {
                          const index = items.indexOf(item);
                          const isActive = index === active;
                          return (
                            <button
                              key={item.id}
                              id={`cmdk-${item.id}`}
                              type="button"
                              role="option"
                              aria-selected={isActive}
                              data-active={isActive ? 'true' : undefined}
                              className="cmdk-row"
                              onMouseMove={() => { if (!isActive) setActive(index); }}
                              onClick={() => choose(item)}
                            >
                              {isActive ? <motion.span layoutId="cmdk-highlight" className="cmdk-highlight" transition={reduced ? { duration: 0 } : spring.tactile} /> : null}
                              <span className="cmdk-row-icon">{item.art ? <img src={item.art} alt="" width={40} height={40} loading="lazy" /> : item.icon}</span>
                              <span className="cmdk-row-copy"><strong>{item.title}</strong>{item.hint ? <small>{item.hint}</small> : null}</span>
                              {isActive ? <kbd>↵</kbd> : null}
                            </button>
                          );
                        })}
                      </div>
                    ))}
                    {trimmed && !searching && results.length === 0 ? (
                      <p className="cmdk-empty">{failed ? 'Search is unavailable right now. Try again in a moment.' : `No songs found for “${trimmed}”.`}</p>
                    ) : null}
                  </div>
                </motion.div>

                <footer className="cmdk-foot" aria-hidden="true">
                  <span><kbd>↑</kbd><kbd>↓</kbd> navigate</span>
                  <span><kbd>↵</kbd> select</span>
                  <span><kbd>esc</kbd> close</span>
                </footer>
              </motion.div>
            </div>
          ) : null}
        </AnimatePresence>,
        document.body
      )}
    </>
  );
}
