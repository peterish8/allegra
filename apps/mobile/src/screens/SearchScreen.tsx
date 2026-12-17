import { SearchCategories } from '../components/search/SearchCategories';
import { LocalPlaylistRows, SearchCategoryResults, SearchLoading, openSearchItem, useMatchingPlaylists } from '../components/search/SearchCategoryResults';
import { useSearchSessionStore, type SearchCategory } from '../store/searchSessionStore';
import { AppScreen } from '../components/AppScreen';
import { TypeScale } from '../constants/allegraTheme';
/**
 * Search: one field for everything on this phone (downloaded songs and your playlists) and online.
 *
 * One row of chips picks what to show: All, Songs, Artists, Albums, Playlists, or only what is On this phone.
 * All is a short overview: your downloaded matches, then online songs, artists, albums and your playlists, each
 * with See all. Each recording shows once (searchResults.ts): YouTube Music's audio track and music video can match
 * two catalog rows, and an online song that is already downloaded shows only under the phone.
 *
 * The results area has one state at a time (resultsState): one loading placeholder until something can show,
 * then sections fill in, then one empty or error message if nothing matched. Phone results answer as you type
 * (~120ms debounce). Online songs come from the hybrid search (services/search/hybrid): YouTube Music first,
 * JioSaavn if it is slow or down, after a pause in typing (SEARCH_TIMINGS.fullDebounceMs); a sequence number drops
 * any answer that arrives after a newer query. Empty field: recent searches and moods.
 */
import { Ionicons } from '@expo/vector-icons';
import { useFocusEffect } from '@react-navigation/native';
import type { PerformanceAttempt } from '@shared/performanceTrace';
import { PrefixCache } from '@shared/typeahead';
import { LinearGradient } from 'expo-linear-gradient';
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  BackHandler,
  Keyboard,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import Artwork from '../components/allegra/Artwork';
import { SectionHeading } from '../components/allegra/home';
import { InfoTitleRow, InfoTour } from '../components/allegra/InfoTour';
import { SEARCH_TOUR, searchScene } from '../components/allegra/infoTours';
import { RiseIn, Tactile, TactileRow } from '../components/allegra/motion';
import { GUTTER, SongRow, TrackItem } from '../components/stream/StreamHome';
import { useStreamSongActions } from '../components/stream/useStreamSongActions';
import { Toast } from '../components/Toast';
import { Glass, Radius, Signal, Space, Surface } from '../constants/allegraTheme';
import { useVoiceField } from '../components/search/VoiceField';
import { playVoicePick } from '../services/voicePlay';
import { useVoiceSearchStore } from '../store/voiceSearchStore';
import { Button, CollectionCard, EmptyState, IconButton, ListRow, Sheet, SheetOption, SongRow as SharedSongRow, TextButton } from '../ui';
import { navigationRef } from '../utils/navigationService';
import { useBottomClearance } from '../hooks/useBottomClearance';
import { openPlayerSheet } from '../navigation/playerSheet';
import { androidPerformance } from '../services/performanceTrace';
import { SEARCH_TIMINGS, searchDelayMs } from '../services/search/hybrid/config';
import type { SearchSnapshot } from '../services/search/hybrid/engine';
import { restoreRecentSearches, searchEngine, searchPrewarmer } from '../services/search/hybrid/searchService';
import { letterCount, useHybridSearch } from '../hooks/useHybridSearch';
import { StreamService } from '../services/stream/StreamService';
import { streamIdFor } from '../services/stream/streamSong';
import { useDownloadQueueStore } from '../store/downloadQueueStore';
import { usePlayerStore } from '../store/playerStore';
import { useSearchHistoryStore } from '../store/searchHistoryStore';
import { useSettingsStore } from '../store/settingsStore';
import { useSongsStore } from '../store/songsStore';
import { TabScreenProps } from '../types/navigation';
import { Song, UnifiedSong } from '../types/song';
import * as Haptics from '../utils/haptics';
import { ProfileButton } from '../components/nav/ProfileButton';
import { resultsState, uniqueBy, uniqueSongs } from './searchResults';

type Props = TabScreenProps<'Search'>;

const LOCAL_DEBOUNCE_MS = 120;
/** Catalog answers for the session, so typing on (or backspacing) shows something at once. */
const onlineAnswers = new PrefixCache<UnifiedSong>();
const songText = (song: UnifiedSong): string => `${song.title} ${song.artist}`;
/** How many of each kind the All overview shows before See all. */
const PREVIEW = { phone: 3, songs: 5, shelf: 10, playlists: 3 } as const;

/** Categories that list online songs, and so run the song search. */
const listsSongs = (category: SearchCategory): boolean => category === 'All' || category === 'Songs';

const MOODS = [
  { label: 'Chill', query: 'chill lofi', icon: 'cafe-outline' },
  { label: 'Energy', query: 'workout hits', icon: 'flash-outline' },
  { label: 'Romance', query: 'romantic hits', icon: 'heart-outline' },
  { label: 'Focus', query: 'instrumental focus', icon: 'leaf-outline' },
  { label: 'Party', query: 'party hits', icon: 'musical-notes-outline' },
  { label: 'Heartbreak', query: 'sad songs', icon: 'rainy-outline' },
] as const;

/** Still waiting with nothing to show: before the first answer, or while an empty kept answer is checked again. */
const waitingFor = (snapshot: SearchSnapshot | null, active: boolean): boolean =>
  active && (!snapshot || snapshot.status === 'loading' || (snapshot.status === 'partial' && snapshot.items.length === 0));

const SearchScreen: React.FC<Props> = ({ navigation }) => {
  const insets = useSafeAreaInsets();
  const bottomClearance = useBottomClearance();

  const inputRef = useRef<TextInput>(null);

  const searchSongs = useSongsStore(s => s.searchSongs);
  const librarySongs = useSongsStore(s => s.songs);
  const currentSongId = usePlayerStore(s => s.currentSongId);

  const playInMiniPlayerOnly = useSettingsStore(s => s.playInMiniPlayerOnly);
  const recent = useSearchHistoryStore(s => s.recent);
  const remember = useSearchHistoryStore(s => s.remember);
  const forget = useSearchHistoryStore(s => s.forget);
  const clearRecent = useSearchHistoryStore(s => s.clear);
  const addToDownloads = useDownloadQueueStore(s => s.addToQueue);

  const query = useSearchSessionStore(s => s.sessions.search.query);
  const category = useSearchSessionStore(s => s.sessions.search.category);
  const patchSearch = useSearchSessionStore(s => s.patch);
  const setQuery = useCallback((text: string) => patchSearch('search', { query: text }), [patchSearch]);
  const setCategory = useCallback((next: SearchCategory) => patchSearch('search', { category: next }), [patchSearch]);
  const scrollRef = useRef<ScrollView>(null);
  const initialOffset = useRef(useSearchSessionStore.getState().sessions.search.offset);
  const restoredScroll = useRef(false);
  const leaveSearch = useCallback(() => {
    Keyboard.dismiss();
    if (navigation.canGoBack()) navigation.goBack();
    else navigation.navigate('Stream');
  }, [navigation]);
  useFocusEffect(useCallback(() => {
    const sub = BackHandler.addEventListener('hardwareBackPress', () => { leaveSearch(); return true; });
    return () => sub.remove();
  }, [leaveSearch]));
  const [local, setLocal] = useState<Song[]>([]);
  const [online, setOnline] = useState<UnifiedSong[] | null>(null);
  const [onlineBusy, setOnlineBusy] = useState(false);
  const [onlineFailed, setOnlineFailed] = useState(false);
  const [retry, setRetry] = useState(0);
  const [toast, setToast] = useState<string | null>(null);
  const localSeq = useRef(0);
  const onlineSeq = useRef(0);
  const localGeneration = useRef(0);
  const onlineGeneration = useRef(0);
  const measuredQuery = useRef('');
  const measuredCategory = useRef<SearchCategory>('All');
  const localAttempt = useRef<PerformanceAttempt | null>(null);
  const onlineAttempt = useRef<PerformanceAttempt | null>(null);
  const localResultsAttempt = useRef<PerformanceAttempt | null>(null);
  const onlineResultsAttempt = useRef<PerformanceAttempt | null>(null);
  const localCommittedAttempt = useRef<PerformanceAttempt | null>(null);
  const onlineCommittedAttempt = useRef<PerformanceAttempt | null>(null);
  const onlineSearchFailed = useRef(false);

  const q = query.trim();
  const songsOnline = listsSongs(category);
  const canSearchOnline = letterCount(q) >= SEARCH_TIMINGS.minChars;

  const startSearch = useCallback((nextQuery: string, nextCategory: SearchCategory = category) => {
    setQuery(nextQuery);
    setCategory(nextCategory);
    if (!androidPerformance.trace.enabled) return;

    const nextText = nextQuery.trim();
    const queryChanged = nextText !== measuredQuery.current;
    const songsChanged = listsSongs(nextCategory) !== listsSongs(measuredCategory.current);
    measuredQuery.current = nextText;
    measuredCategory.current = nextCategory;
    if (!queryChanged && !songsChanged) return;

    if (queryChanged) localResultsAttempt.current = null;
    onlineResultsAttempt.current = null;
    if (queryChanged && nextText) {
      const attempt = androidPerformance.beginSearchAttempt('local', ++localGeneration.current);
      localAttempt.current = attempt;
      androidPerformance.record(attempt, 'query.changed');
    } else if (queryChanged) {
      androidPerformance.finish(localAttempt.current, 'aborted');
      localAttempt.current = null;
    }

    if (nextText && listsSongs(nextCategory)) {
      const attempt = androidPerformance.beginSearchAttempt('online', ++onlineGeneration.current);
      onlineAttempt.current = attempt;
      onlineSearchFailed.current = false;
      if (queryChanged) androidPerformance.record(attempt, 'query.changed');
    } else {
      androidPerformance.finish(onlineAttempt.current, 'aborted');
      onlineAttempt.current = null;
    }
  }, [category, setQuery, setCategory]);

  const changeCategory = useCallback((next: SearchCategory) => {
    Haptics.selectionAsync().catch(() => {});
    startSearch(query, next);
    scrollRef.current?.scrollTo({ y: 0, animated: false });
  }, [query, startSearch]);

  // Opening Search from the ••• menu means "I want to type": focus the field.
  useFocusEffect(useCallback(() => {
    const t = setTimeout(() => inputRef.current?.focus(), 250);
    return () => clearTimeout(t);
  }, []));

  // ── Phone: native index, answers while typing ──────────────────────────
  useEffect(() => {
    const seq = ++localSeq.current;
    if (!q) { setLocal([]); return; }
    const attempt = localAttempt.current;
    const t = setTimeout(async () => {
      androidPerformance.record(attempt, 'search.dispatched');
      const startedAt = androidPerformance.trace.enabled ? performance.now() : 0;
      let failed = false;
      const found = await searchSongs(q).catch(() => {
        failed = true;
        return [] as Song[];
      });
      if (attempt) {
        androidPerformance.record(attempt, 'catalog.completed', {
          resultCount: found.length,
          ...(androidPerformance.trace.enabled ? { durationMs: Math.max(0, performance.now() - startedAt) } : {}),
        });
      }
      if (seq === localSeq.current) {
        if (failed) {
          androidPerformance.finish(attempt, 'search-failure');
          localResultsAttempt.current = null;
        } else {
          localResultsAttempt.current = attempt;
        }
        setLocal(found);
      }
    }, LOCAL_DEBOUNCE_MS);
    return () => clearTimeout(t);
  }, [q, searchSongs]);

  useEffect(() => {
    const attempt = localResultsAttempt.current;
    if (!androidPerformance.trace.enabled || !q || !attempt || localCommittedAttempt.current === attempt) return;
    if (!androidPerformance.record(attempt, 'results.committed', { resultCount: local.length })) return;
    localCommittedAttempt.current = attempt;
    const frame = requestAnimationFrame(() => {
      if (!androidPerformance.record(attempt, 'results.presented', { resultCount: local.length })) return;
      if (local.length === 0) androidPerformance.finish(attempt, 'empty', { resultCount: 0 });
    });
    return () => cancelAnimationFrame(frame);
  }, [local, q]);

  // Answers saved by the last launch, so a repeated search shows at once (each search also waits for this).
  useEffect(() => { restoreRecentSearches().catch(() => undefined); }, []);

  // ── Online songs: the hybrid search, after a pause in typing ───────────
  // The longest prefix already answered shows at once, narrowed; the live answer replaces it.
  useEffect(() => {
    const seq = ++onlineSeq.current;
    setOnlineBusy(false);
    setOnlineFailed(false);
    // The last query's songs are no longer what is shown, so nothing of theirs is prepared.
    searchPrewarmer.cancel();
    if (!q) { setOnline(null); return; }
    // Artists, albums, playlists and the phone don't list online songs: keep the last answer, don't fetch.
    if (!songsOnline) return;
    const attempt = onlineAttempt.current;
    const known = onlineAnswers.instant(q, songText);
    if (known) setOnline([...known.items]);
    if (known?.exact) {
      if (attempt && androidPerformance.record(attempt, 'catalog.completed', { durationMs: 0, resultCount: known.items.length, cache: 'warm' })) {
        onlineResultsAttempt.current = attempt;
      }
      return;
    }
    // One letter is too little to search online; the phone's answer and any narrowed prefix stay, and songs
    // from a longer query that this letter no longer narrows to are taken away.
    if (letterCount(q) < SEARCH_TIMINGS.minChars) {
      if (!known) setOnline(null);
      return;
    }
    setOnlineBusy(true);
    let stop: (() => void) | null = null;
    let live = true;
    const delay = searchDelayMs(q, 'full', SEARCH_TIMINGS, searchEngine.cacheState(q, 'songs') === 'fresh') ?? SEARCH_TIMINGS.fullDebounceMs;
    const t = setTimeout(() => restoreRecentSearches().then(() => {
      if (!live) return;
      androidPerformance.record(attempt, 'search.dispatched');
      const startedAt = androidPerformance.trace.enabled ? performance.now() : 0;
      stop = searchEngine.search(q, 'songs', snapshot => {
        if (seq !== onlineSeq.current) return; // a newer query won
        const found = snapshot.items.flatMap(item => (item.song ? [item.song] : []));
        if (snapshot.status === 'loading') return;
        if (snapshot.status === 'partial') {
          // Matched songs so far. Shown only over an empty list, so a narrowed prefix answer never shrinks.
          if (!known && found.length > 0) setOnline(found);
          return;
        }
        const failed = snapshot.status === 'failed';
        androidPerformance.record(attempt, 'catalog.completed', {
          resultCount: found.length,
          ...(androidPerformance.trace.enabled ? { durationMs: Math.max(0, performance.now() - startedAt) } : {}),
        });
        if (found.length > 0) onlineAnswers.set(q, found);
        onlineSearchFailed.current = failed;
        setOnlineFailed(failed);
        onlineResultsAttempt.current = attempt;
        setOnline(found);
        setOnlineBusy(false);
        searchPrewarmer.schedule(snapshot.items);
      }, 'search-screen');
    }), delay);
    return () => {
      live = false;
      clearTimeout(t);
      stop?.();
    };
  }, [q, songsOnline, retry]);

  // ── All: artists and albums, shared with their own chips (one request per query, cached) ──
  const overview = category === 'All';
  const artistSearch = useHybridSearch(q, 'artists', overview, 'search-all-artists');
  const albumSearch = useHybridSearch(q, 'albums', overview, 'search-all-albums');
  const artists = useMemo(() => uniqueBy(artistSearch.snapshot?.items ?? [], a => a.browseId ?? a.key).slice(0, PREVIEW.shelf), [artistSearch.snapshot]);
  const albums = useMemo(() => uniqueBy(albumSearch.snapshot?.items ?? [], a => a.browseId ?? a.key).slice(0, PREVIEW.shelf), [albumSearch.snapshot]);
  useEffect(() => {
    const status = artistSearch.snapshot?.status;
    if (status === 'done' || status === 'failed') androidPerformance.record(onlineAttempt.current, 'artists.completed', { resultCount: artists.length });
  }, [artistSearch.snapshot?.status, artists.length]);

  const playlistMatches = useMatchingPlaylists(q);

  // Each recording once; an online song that is already downloaded shows only under the phone.
  const phoneSongs = useMemo(() => uniqueBy(local, s => s.id), [local]);
  const onlineSongs = useMemo(() => (online ? uniqueSongs(online, phoneSongs) : []), [online, phoneSongs]);

  useEffect(() => {
    const attempt = onlineResultsAttempt.current;
    if (!androidPerformance.trace.enabled || !q || !online || !attempt || onlineCommittedAttempt.current === attempt) return;
    if (!androidPerformance.record(attempt, 'results.committed', { resultCount: onlineSongs.length })) return;
    onlineCommittedAttempt.current = attempt;
    const frame = requestAnimationFrame(() => {
      if (!androidPerformance.record(attempt, 'results.presented', { resultCount: onlineSongs.length })) return;
      if (onlineSongs.length === 0) {
        androidPerformance.finish(attempt, onlineSearchFailed.current ? 'search-failure' : 'empty', { resultCount: 0 });
      }
    });
    return () => cancelAnimationFrame(frame);
  }, [online, onlineSongs, q]);

  // ── Actions ────────────────────────────────────────────────────────────
  const commit = useCallback(() => { if (q) remember(q); }, [q, remember]);

  const playLocal = useCallback((list: Song[], index: number) => {
    Haptics.selectionAsync().catch(() => {});
    commit();
    Keyboard.dismiss();
    const song = list[index];
    const player = usePlayerStore.getState();
    const alreadyOn = player.currentSongId === song.id;
    if (!alreadyOn) {
      const attempt = localResultsAttempt.current;
      const observingPlayback = androidPerformance.selectPlayback('local', attempt, song.id);
      if (observingPlayback) androidPerformance.playbackCommanded(attempt);
      // The whole library is the queue, so next/auto-next keep going.
      const libIndex = librarySongs.findIndex(s => s.id === song.id);
      if (libIndex !== -1) player.setPlaylistQueue('library', librarySongs, libIndex);
      else player.setPlaylistQueue('search', list, index);
      if (observingPlayback) {
        const currentId = usePlayerStore.getState().currentSongId;
        if (currentId === player.currentSongId) androidPerformance.finish(attempt, 'remote-routed');
        else if (currentId !== song.id) androidPerformance.finish(attempt, 'aborted');
      }
      // Online, what follows becomes this song's radio; offline the library carries on.
      if (useSettingsStore.getState().autoQueueRefill ?? true) StreamService.startRadio(song).catch(() => {});
    }
    if (!playInMiniPlayerOnly || alreadyOn) openPlayerSheet(song.id);
  }, [commit, librarySongs, playInMiniPlayerOnly]);

  const playOnline = useCallback((list: UnifiedSong[], index: number) => {
    Haptics.selectionAsync().catch(() => {});
    commit();
    Keyboard.dismiss();
    const song = list[index];
    const playerBefore = usePlayerStore.getState();
    const selectedId = streamIdFor(song);
    const attempt = playerBefore.currentSongId === selectedId ? null : onlineResultsAttempt.current;
    const observingPlayback = androidPerformance.selectPlayback('online', attempt, selectedId);
    if (observingPlayback) androidPerformance.playbackCommanded(attempt);
    StreamService.playFromSearch(song);
    if (observingPlayback) {
      const currentId = usePlayerStore.getState().currentSongId;
      if (currentId === playerBefore.currentSongId) androidPerformance.finish(attempt, 'remote-routed');
      else if (currentId !== selectedId) androidPerformance.finish(attempt, 'aborted');
    }
  }, [commit]);

  // Round 7 item 9: Download sits beside the ⋮ on every catalog result again.
  const save = useCallback((song: UnifiedSong) => {
    Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => {});
    addToDownloads([song]);
    setToast(`Saving \u201c${song.title}\u201d to your library`);
  }, [addToDownloads]);

  // The trace actions are a short list of choices, so they open as a sheet, not a system dialog.
  const [traceCount, setTraceCount] = useState<number | null>(null);
  const showTraceActions = useCallback(() => {
    setTraceCount(androidPerformance.trace.exportRecords().length);
  }, []);
  const clearTrace = useCallback(() => {
    setTraceCount(null);
    androidPerformance.clearSnapshot();
    setToast('Local performance trace cleared');
  }, []);
  const dumpTrace = useCallback(() => {
    setTraceCount(null);
    const written = androidPerformance.dumpSnapshotToLog();
    setToast(`Emitted ${written} trace records to local Android logcat`);
  }, []);

  // A long press opens the song's actions (Play next first), as everywhere in the app.
  const songActions = useStreamSongActions({ onDone: setToast });
  const queueNext = songActions.open;

  const searchFor = useCallback((text: string, next: SearchCategory = 'All') => {
    Haptics.selectionAsync().catch(() => {});
    startSearch(text, next);
    remember(text);
    Keyboard.dismiss();
  }, [remember, startSearch]);

  const clearField = useCallback(() => {
    startSearch('', category);
    inputRef.current?.focus();
  }, [category, startSearch]);

  const retryOnline = useCallback(() => {
    setRetry(n => n + 1);
    artistSearch.retry();
    albumSearch.retry();
  }, [artistSearch, albumSearch]);

  // Round 7 item 6: voice search lives in the field. What was heard becomes the query (editable, remembered).
  const heard = useCallback((text: string) => { startSearch(text, 'All'); remember(text); Keyboard.dismiss(); }, [startSearch, remember]);
  const typeInstead = useCallback((text: string) => { startSearch(text, category); inputRef.current?.focus(); }, [category, startSearch]);
  const voice = useVoiceField({ onHeard: heard, onType: typeInstead });
  const voicePicks = useVoiceSearchStore(s => (s.origin === 'field' && s.phase === 'results' ? s.picks : null));
  const voiceSelected = useVoiceSearchStore(s => s.selected);
  const topMatch = voicePicks?.[voiceSelected];
  const playTopMatch = useCallback(() => {
    if (!voicePicks) return;
    Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Medium).catch(() => {});
    playVoicePick(voicePicks, voiceSelected);
    useVoiceSearchStore.getState().dismiss();
  }, [voicePicks, voiceSelected]);

  const localTrack = (s: Song): TrackItem => ({
    key: s.id, title: s.title, artist: s.artist, artwork: s.coverImageUri, isCurrent: currentSongId === s.id,
  });
  const onlineTrack = (s: UnifiedSong): TrackItem => ({
    key: streamIdFor(s), title: s.title, artist: s.artist, artwork: s.highResArt, isCurrent: currentSongId === streamIdFor(s), download: s,
  });

  const phoneRows = (list: Song[]) => (
    <View style={styles.list}>
      {list.map((s, i) => <SongRow key={s.id} item={localTrack(s)} onPress={() => playLocal(list, i)} />)}
    </View>
  );
  const onlineRows = (list: UnifiedSong[]) => (
    <View style={styles.list}>
      {list.map((s, i) => (
        <SongRow key={streamIdFor(s)} item={onlineTrack(s)} onPress={() => playOnline(list, i)} onLongPress={() => queueNext(s)} onSave={() => save(s)} />
      ))}
    </View>
  );
  // Online songs still loading or failed while something else already shows: said once, where the songs will be.
  const onlineSongsPending = onlineBusy ? <SearchLoading rows={3} label="Loading songs" /> : onlineFailed ? (
    <View style={styles.inlineError}>
      <Text style={styles.note}>Could not reach the catalog.</Text>
      <TextButton label="Try again" onPress={retryOnline} />
    </View>
  ) : null;

  const openArtistNamed = useCallback((name: string) => {
    commit();
    Keyboard.dismiss();
    navigation.navigate('Browse', { screen: 'Artist', params: { name } });
  }, [commit, navigation]);
  const localArtists = useMemo(() => uniqueBy(phoneSongs.flatMap(s => (s.artist ? [s.artist] : [])), name => name.toLowerCase()).slice(0, 6), [phoneSongs]);

  // ── Body: one state for the whole results area ────────────────────────
  let body: React.ReactNode = null;
  if (!q) {
    body = (
      <RiseIn>
        {recent.length > 0 ? (
          <>
            <SectionHeading title="Recent searches" action="Clear" onAction={clearRecent} />
            <View style={styles.list}>
              {recent.map(r => (
                <View key={r} style={styles.recentRow}>
                  <TactileRow
                    onPress={() => searchFor(r)}
                    wrapperStyle={styles.recentMainCell}
                    style={styles.recentMain}
                    accessibilityRole="button"
                    accessibilityLabel={`Search ${r}`}
                  >
                    <Ionicons name="time-outline" size={18} color={Signal.inkMuted} />
                    <Text style={styles.recentText} numberOfLines={1}>{r}</Text>
                  </TactileRow>
                  <Tactile onPress={() => forget(r)} pressScale={0.9} accessibilityRole="button" accessibilityLabel={`Remove ${r}`} style={styles.removeTarget}>
                    <Ionicons name="close" size={18} color={Signal.inkFaint} />
                  </Tactile>
                </View>
              ))}
            </View>
          </>
        ) : null}

        <SectionHeading title="Browse by mood" />
        <View style={styles.moodGrid}>
          {MOODS.map((m, i) => (
            <Tactile
              key={m.label}
              onPress={() => searchFor(m.query, 'Songs')}
              pressScale={0.96}
              accessibilityRole="button"
              accessibilityLabel={`${m.label} music`}
              wrapperStyle={styles.moodCell}
              style={styles.mood}
            >
              <LinearGradient
                colors={MOOD_TONES[i % MOOD_TONES.length]}
                start={{ x: 0, y: 0 }}
                end={{ x: 1, y: 1 }}
                style={StyleSheet.absoluteFill}
              />
              <Ionicons name={m.icon} size={22} color={Signal.ink} />
              <Text style={styles.moodLabel}>{m.label}</Text>
            </Tactile>
          ))}
        </View>
      </RiseIn>
    );
  } else if (category === 'All' || category === 'Songs' || category === 'On this phone') {
    const phoneOnly = category === 'On this phone';
    const shown = phoneOnly
      ? phoneSongs.length + playlistMatches.count
      : phoneSongs.length + onlineSongs.length + (overview ? artists.length + albums.length + playlistMatches.count : 0);
    const pending = !phoneOnly && (onlineBusy || (overview && (waitingFor(artistSearch.snapshot, artistSearch.active) || waitingFor(albumSearch.snapshot, albumSearch.active))));
    const state = resultsState({ shown, pending, failed: !phoneOnly && onlineFailed, online: phoneOnly || canSearchOnline, query: true });

    if (state === 'loading') body = <SearchLoading />;
    else if (state === 'hint') body = <EmptyState icon="search" title="Keep typing" body="Type one more letter to search online." />;
    else if (state === 'failed') body = <EmptyState icon="cloud-offline-outline" title="Could not reach the catalog" body="Check your connection and try again." action={{ label: 'Try again', onPress: retryOnline }} />;
    else if (state === 'empty') {
      body = phoneOnly
        ? <EmptyState icon="phone-portrait-outline" title="Nothing on this phone matches" body="Songs you download show here and play offline." action={{ label: 'Search online', onPress: () => changeCategory('All') }} />
        : <EmptyState icon="search" title={`No results for \u201c${q}\u201d`} body="Check the spelling or try the artist's name." />;
    } else if (phoneOnly) {
      // Headings only when there is more than one kind to tell apart.
      const kinds = [phoneSongs.length, playlistMatches.count, localArtists.length].filter(n => n > 0).length;
      body = (
        <View>
          {phoneSongs.length > 0 ? <>{kinds > 1 ? <SectionHeading title="Songs" subtitle="Plays offline" /> : null}{phoneRows(phoneSongs)}</> : null}
          {localArtists.length > 0 && kinds > 1 ? (
            <>
              <SectionHeading title="Artists" />
              <View style={styles.list}>
                {localArtists.map(name => <ListRow key={name} title={name} artwork={{ title: name, round: true }} chevron onPress={() => openArtistNamed(name)} />)}
              </View>
            </>
          ) : null}
          {playlistMatches.count > 0 ? <>{kinds > 1 ? <SectionHeading title="Your playlists" /> : null}<LocalPlaylistRows query={q} /></> : null}
        </View>
      );
    } else if (category === 'Songs') {
      const both = phoneSongs.length > 0;
      body = (
        <View>
          {both ? <><SectionHeading title="On this phone" subtitle="Plays offline" />{phoneRows(phoneSongs)}<SectionHeading title="Online" /></> : null}
          {onlineSongs.length > 0 ? onlineRows(onlineSongs) : onlineSongsPending}
        </View>
      );
    } else {
      body = (
        <View>
          {phoneSongs.length > 0 ? (
            <>
              <SectionHeading
                title="On this phone"
                subtitle="Plays offline"
                action={phoneSongs.length > PREVIEW.phone ? 'See all' : undefined}
                onAction={() => changeCategory('On this phone')}
              />
              {phoneRows(phoneSongs.slice(0, PREVIEW.phone))}
            </>
          ) : null}

          {onlineSongs.length > 0 || onlineSongsPending ? (
            <>
              <SectionHeading
                title="Songs"
                action={onlineSongs.length > PREVIEW.songs ? 'See all' : undefined}
                onAction={() => changeCategory('Songs')}
              />
              {onlineSongs.length > 0 ? onlineRows(onlineSongs.slice(0, PREVIEW.songs)) : onlineSongsPending}
            </>
          ) : null}

          {artists.length > 0 ? (
            <>
              <SectionHeading title="Artists" action="See all" onAction={() => changeCategory('Artists')} />
              <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.shelf} keyboardShouldPersistTaps="handled">
                {artists.map(a => (
                  <Tactile
                    key={a.key}
                    onPress={() => { commit(); Keyboard.dismiss(); openSearchItem(a); }}
                    pressScale={0.96}
                    accessibilityRole="button"
                    accessibilityLabel={`Artist ${a.title}`}
                    style={styles.personCard}
                  >
                    <View style={styles.personArt}>
                      <Artwork uri={a.thumbnail} title={a.title} size={96} style={StyleSheet.absoluteFill} />
                    </View>
                    <Text style={[styles.cardTitle, styles.center]} numberOfLines={1}>{a.title}</Text>
                  </Tactile>
                ))}
              </ScrollView>
            </>
          ) : null}

          {albums.length > 0 ? (
            <>
              <SectionHeading title="Albums" action="See all" onAction={() => changeCategory('Albums')} />
              <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.shelf} keyboardShouldPersistTaps="handled">
                {albums.map(a => (
                  <CollectionCard key={a.key} title={a.title} meta={a.subtitle} uri={a.thumbnail} size={ALBUM_CARD} onPress={() => { commit(); Keyboard.dismiss(); openSearchItem(a); }} />
                ))}
              </ScrollView>
            </>
          ) : null}

          {playlistMatches.count > 0 ? (
            <>
              <SectionHeading
                title="Your playlists"
                action={playlistMatches.count > PREVIEW.playlists ? 'See all' : undefined}
                onAction={() => changeCategory('Playlists')}
              />
              <LocalPlaylistRows query={q} limit={PREVIEW.playlists} />
            </>
          ) : null}
        </View>
      );
    }
  } else {
    body = <SearchCategoryResults query={q} category={category} />;
  }

  return (
    <AppScreen style={styles.screen}>
      <ScrollView
        ref={scrollRef}
        onScroll={e => patchSearch('search', { offset: e.nativeEvent.contentOffset.y })}
        scrollEventThrottle={100}
        onContentSizeChange={() => { if (!restoredScroll.current && initialOffset.current > 0) { scrollRef.current?.scrollTo({ y: initialOffset.current, animated: false }); restoredScroll.current = true; } }}
        keyboardShouldPersistTaps="handled"
        keyboardDismissMode="on-drag"
        contentContainerStyle={{ paddingTop: insets.top + Space.xs, paddingBottom: bottomClearance }}
      >
        <View style={[styles.header, styles.headerLead]}>
          {/* 1.42.0 (Spotify's place): your picture opens the profile menu. */}
          <IconButton icon="arrow-back" label="Back from Search" variant="plain" onPress={leaveSearch} />
          <ProfileButton />
          <InfoTitleRow>
            <Text style={styles.title} accessibilityRole="header">Search</Text>
            <InfoTour label="About Search" steps={SEARCH_TOUR} scene={searchScene} />
            {androidPerformance.trace.enabled ? (
              <Tactile onPress={showTraceActions} pressScale={0.97} accessibilityRole="button" accessibilityLabel="Local performance trace" style={styles.traceButton}>
                <Text style={styles.traceButtonLabel}>Trace</Text>
              </Tactile>
            ) : null}
          </InfoTitleRow>
          {/* 1.44.0 (Spotify's place): scan a LuvLyrics code someone shows you. */}
          <View style={styles.headerSpacer} />
          <IconButton icon="camera-outline" label="Scan a LuvLyrics code" variant="plain" onPress={() => navigationRef.navigate('ScanCode')} />
        </View>

        <View style={styles.searchBox} accessibilityRole="search">
        <View style={styles.search}>
          <Ionicons name="search" size={18} color={Signal.inkMuted} />
          <TextInput
            ref={inputRef}
            value={query}
            onChangeText={text => startSearch(text)}
            onSubmitEditing={commit}
            placeholder="Songs, artists, albums, playlists"
            placeholderTextColor={Signal.inkFaint}
            returnKeyType="search"
            autoCorrect={false}
            style={styles.searchInput}
            accessibilityLabel="Search your phone and the catalog"
          />
          {query.length > 0 && !voice.busy ? (
            <Tactile onPress={clearField} pressScale={0.9} accessibilityRole="button" accessibilityLabel="Clear search" style={styles.clearTarget}>
              <Ionicons name="close-circle" size={18} color={Signal.inkMuted} />
            </Tactile>
          ) : null}
          {voice.trailing}
        </View>
        {voice.panel}
        </View>

        {topMatch ? (
          <View style={styles.topMatch} accessibilityRole="summary" accessibilityLabel="Top match">
            <SharedSongRow title={topMatch.song.title} artist={topMatch.song.artist}
              artwork={topMatch.kind === 'local' ? topMatch.song.coverImageUri : topMatch.song.highResArt}
              meta={topMatch.kind === 'local' ? 'In your library' : 'Top match'} onPress={playTopMatch}
              trailing={<Button label="Play" icon="play" variant="primary" size="compact" onPress={playTopMatch} />} />
          </View>
        ) : null}

        {q ? <View style={styles.chips}><SearchCategories selected={category} onSelect={changeCategory} /></View> : null}

        <View style={voice.busy ? styles.dim : undefined} pointerEvents={voice.busy ? 'none' : 'auto'}>{body}</View>
      </ScrollView>
      <LinearGradient
        pointerEvents="none"
        colors={['rgba(10, 11, 14, 0.92)', 'rgba(10, 11, 14, 0)']}
        style={[styles.statusScrim, { height: insets.top + 16 }]}
      />
      {songActions.element}
      <Sheet visible={traceCount !== null} onClose={() => setTraceCount(null)} title="Local performance trace">
        <SheetOption icon="trash-outline" label="Clear" hint={`${traceCount ?? 0} bounded records in memory`} onPress={clearTrace} />
        <SheetOption icon="document-text-outline" label="Dump to device log" onPress={dumpTrace} />
      </Sheet>
      {toast ? <Toast visible message={toast} type="info" duration={2200} onDismiss={() => setToast(null)} /> : null}
    </AppScreen>
  );
};

/** Album covers on the All overview: a little smaller than a library card, so two and a bit fit on a phone. */
const ALBUM_CARD = 132;

/** Quiet duotones for the mood tiles — Allegra's warm/cool support colours. */
const MOOD_TONES: readonly [string, string][] = [
  ['#2c4a5e', '#16202a'],
  ['#6a5c1c', '#24220f'],
  ['#6b2f38', '#241217'],
  ['#2f5a45', '#122019'],
  ['#4b2f6b', '#1a1224'],
  ['#3a4660', '#141820'],
];

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: Signal.bg },
  header: { minHeight: 52, justifyContent: 'center', paddingHorizontal: GUTTER },
  // The picture's 48dp target starts at the gutter's edge, as on Stream and Library.
  headerLead: { flexDirection: 'row', alignItems: 'center', justifyContent: 'flex-start', gap: Space.xs, paddingLeft: GUTTER - Space.sm, paddingRight: GUTTER - Space.sm },
  headerSpacer: { flex: 1 },
  title: { fontSize: TypeScale.page, fontWeight: '700', color: Signal.ink },
  traceButton: { paddingHorizontal: Space.xs, paddingVertical: Space.xs },
  traceButtonLabel: { color: Signal.inkMuted, fontSize: TypeScale.caption, fontWeight: '600' },
  // The field and its voice panel are one surface: listening opens inside it (Round 7 item 6).
  searchBox: {
    marginHorizontal: GUTTER,
    marginTop: Space.xs,
    borderRadius: Space.lg,
    overflow: 'hidden',
    backgroundColor: Glass.capsule,
  },
  search: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: Space.xs,
    minHeight: 48,
    paddingLeft: Space.sm + 2,
    paddingRight: Space.xxs,
  },
  // The icon stays 18 and the target is the row's full 48dp, so a thumb that lands beside it still clears the field.
  clearTarget: { width: 48, height: 48, alignItems: 'center', justifyContent: 'center' },
  topMatch: { marginTop: Space.sm },
  dim: { opacity: 0.32 },
  searchInput: { flex: 1, color: Signal.ink, fontSize: TypeScale.body, paddingVertical: 0 },
  chips: { marginTop: Space.xs },
  list: { paddingHorizontal: GUTTER },
  note: { color: Signal.inkMuted, fontSize: TypeScale.body },
  inlineError: { paddingHorizontal: GUTTER, alignItems: 'flex-start', gap: Space.xxs },
  recentRow: {
    flexDirection: 'row',
    alignItems: 'center',
    minHeight: 48,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: Surface.divider,
  },
  recentMainCell: { flex: 1 },
  recentMain: { flexDirection: 'row', alignItems: 'center', gap: Space.sm, paddingVertical: Space.sm },
  recentText: { flex: 1, color: Signal.ink, fontSize: TypeScale.body },
  removeTarget: { width: 48, height: 48, alignItems: 'center', justifyContent: 'center' },
  moodGrid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'space-between',
    paddingHorizontal: GUTTER,
    rowGap: Space.sm,
  },
  moodCell: { width: '48.5%' },
  mood: {
    height: 84,
    borderRadius: Radius.well,
    overflow: 'hidden',
    padding: Space.sm,
    justifyContent: 'space-between',
    borderWidth: StyleSheet.hairlineWidth,
    borderColor: Glass.hairline,
  },
  moodLabel: { color: Signal.ink, fontSize: TypeScale.body, fontWeight: '700' },
  shelf: { paddingHorizontal: GUTTER, gap: Space.sm },
  personCard: { width: 96 },
  personArt: { width: 96, height: 96, borderRadius: 48, overflow: 'hidden', backgroundColor: Signal.bgSubtle },
  center: { textAlign: 'center' },
  cardTitle: { color: Signal.ink, fontSize: TypeScale.body, fontWeight: '600', marginTop: Space.xs },
  statusScrim: { position: 'absolute', top: 0, left: 0, right: 0 },
});

export default SearchScreen;
