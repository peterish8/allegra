import { SavedQuickPicks, useSavedQuickPicks } from '../library/SavedQuickPicks';
import React, { useEffect, useState } from 'react';
import { ActivityIndicator, ScrollView, StyleSheet, View } from 'react-native';
import type { AlbumSummary } from '@shared/types';
import { CollectionCard, Button, ListRow, Text, Signal, Space } from '../../ui';
import { SectionHeading } from '../allegra/home';
import { useHybridSearch } from '../../hooks/useHybridSearch';
import type { SearchTab } from '../../services/search/hybrid/engine';
import type { SearchItem } from '../../services/search/hybrid/normalize';
import { searchAlbums } from '../../services/search/catalogSearch';
import type { SearchCategory, SearchScope } from '../../store/searchSessionStore';
import { usePlaylistStore } from '../../store/playlistStore';
import { navigationRef } from '../../utils/navigationService';
import type { Song } from '../../types/song';
interface Results { albums: AlbumSummary[] }
const cache = new Map<string, Results>();
export function SearchCategoryResults({ query, category, scope = 'All', localSongs = [] }: { query: string; category: SearchCategory; scope?: SearchScope; localSongs?: Song[] }) {
  const { entry: livePicks } = useSavedQuickPicks();
  const playlists = usePlaylistStore(s => s.playlists);
  const [answer, setAnswer] = useState<{ key: string; data: Results } | null>(null);
  const [error, setError] = useState<{ key: string; message: string } | null>(null);
  const [attempt, setAttempt] = useState(0);
  const key = `${query.trim().toLowerCase()}|${category}|${scope}`;
  useEffect(() => {
    if (!query.trim() || category === 'Songs' || category === 'Artists' || category === 'Playlists' || scope === 'On this phone') return;
    let current = true;
    const controller = new AbortController();
    setError(null);
    const known = cache.get(key);
    if (known) { setAnswer({ key, data: known }); return; }
    const timer = setTimeout(() => {
      searchAlbums(query, controller.signal).then(albums => {
        if (!current) return;
        const data = { albums };
        if (cache.size >= 40) cache.delete(cache.keys().next().value!);
        cache.set(key, data); setAnswer({ key, data });
      }).catch(() => { if (current) setError({ key, message: 'Could not load these results. Check your connection and try again.' }); });
    }, 350);
    return () => { current = false; clearTimeout(timer); controller.abort(); };
  }, [key, query, category, scope, attempt]);
  if (!query.trim() || category === 'Songs') return null;
  const data = answer?.key === key ? answer.data : cache.get(key);
  const failed = error?.key === key;
  const online = (category === 'Albums' || category === 'All') && scope !== 'On this phone';
  const youTubeMusic = scope !== 'On this phone';
  const matching = playlists.filter(p => p.name.toLowerCase().includes(query.trim().toLowerCase()));
  const openArtist = (name: string, browseId?: string) => navigationRef.navigate('Main', { screen: 'Browse', params: { screen: 'Artist', params: { name, browseId } } });
  const localArtists = [...new Set(localSongs.map(s => s.artist).filter((a): a is string => !!a))];
  const localAlbums = [...new Set(localSongs.map(s => s.album).filter((a): a is string => !!a))];
  return <View style={styles.section}>
    {online && !data && !failed ? <ActivityIndicator accessibilityLabel={`Loading ${category.toLowerCase()} results`} color={Signal.ink} /> : null}
    {failed ? <><Text tone="secondary">{error.message}</Text><Button label="Retry results" onPress={() => setAttempt(n => n + 1)} /></> : null}
    {category === 'Artists' ? <>
      <SectionHeading title="Artists" />
      {scope === 'On this phone' ? localArtists.map(name => <Button key={name} label={name} onPress={() => openArtist(name)} />) : null}
      {scope === 'On this phone' && !localArtists.length ? <Text tone="secondary">No artists match this search.</Text> : null}
      <OnlineResults query={query} tab="artists" enabled={youTubeMusic} empty="No artists match this search." />
    </> : null}
    {category === 'Albums' || category === 'All' ? <>
      <SectionHeading title="Albums" />
      <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.shelf}>
        {scope === 'On this phone' ? localAlbums.map(name => <CollectionCard key={name} title={name} meta="On this phone" onPress={() => navigationRef.navigate('Main', { screen: 'Browse', params: { screen: 'Mix', params: { title: name, kind: 'local', songs: localSongs.filter(s => s.album === name) } } })} />) : (data?.albums ?? []).map(album => <CollectionCard key={album.id} title={album.name} meta={album.artist} uri={album.artwork ?? undefined} onPress={() => navigationRef.navigate('Main', { screen: 'Browse', params: { screen: 'CatalogAlbum', params: { id: album.id } } })} />)}
      </ScrollView>
      {((scope === 'On this phone' && !localAlbums.length) || (data && !data.albums.length)) ? <Text tone="secondary">No albums match this search.</Text> : null}
      {category === 'Albums' ? <OnlineResults query={query} tab="albums" title="More albums" enabled={youTubeMusic} empty="No more albums match this search." /> : null}
    </> : null}
    {category === 'Playlists' || category === 'All' ? <>
      <SectionHeading title="Your playlists" />
      <SavedQuickPicks query={query} />
      {matching.map(p => <Button key={p.id} label={p.name} icon="albums-outline" onPress={() => navigationRef.navigate('Main', { screen: 'Library', params: { screen: 'PlaylistDetail', params: { playlistId: p.id } } })} />)}
      {!matching.length && !(livePicks?.saved && 'quick picks'.includes(query.toLowerCase())) ? <Text tone="secondary">No saved playlists match this search.</Text> : null}
      {category === 'Playlists' ? <OnlineResults query={query} tab="playlists" title="Playlists" enabled={youTubeMusic} empty="No playlists match this search." /> : null}
    </> : null}
  </View>;
}
const openItem = (item: SearchItem) => {
  if (!item.browseId) return;
  if (item.kind === 'artist') navigationRef.navigate('Main', { screen: 'Browse', params: { screen: 'Artist', params: { name: item.title, browseId: item.browseId } } });
  else navigationRef.navigate('Main', { screen: 'Browse', params: { screen: 'Collection', params: { browseId: item.browseId, title: item.title, thumbnail: item.thumbnail } } });
};
/** Artists, albums or playlists from YouTube Music, a page at a time. */
export function OnlineResults({ query, tab, title, enabled, empty }: { query: string; tab: Exclude<SearchTab, 'songs'>; title?: string; enabled: boolean; empty: string }) {
  const { snapshot, loadMore, retry, active } = useHybridSearch(query, tab, enabled, `category-${tab}`);
  // Too short to search online yet (one letter): nothing to wait for, so no spinner.
  if (!enabled || !active) return null;
  const items = snapshot?.items ?? [];
  // Waiting with nothing to show: before the first answer, or while an empty kept answer is checked again.
  const waiting = !snapshot || snapshot.status === 'loading' || (snapshot.status === 'partial' && items.length === 0);
  return <>
    {title ? <SectionHeading title={title} /> : null}
    {waiting ? <ActivityIndicator accessibilityLabel={`Loading ${tab}`} color={Signal.ink} /> : null}
    {snapshot?.status === 'failed' ? <><Text tone="secondary">Could not load these results. Check your connection and try again.</Text><Button label="Retry results" onPress={retry} /></> : null}
    {items.map(item => <ListRow key={item.key} title={item.title} subtitle={item.subtitle} artwork={{ uri: item.thumbnail, title: item.title, round: item.kind === 'artist' }} chevron onPress={() => openItem(item)} />)}
    {snapshot?.status === 'done' && items.length === 0 ? <Text tone="secondary">{empty}</Text> : null}
    {snapshot?.continuation ? <Button label="Load more" busy={snapshot.loadingMore} onPress={loadMore} /> : null}
    {snapshot?.moreFailed ? <Text tone="secondary">Could not load more. Try again.</Text> : null}
  </>;
}
const styles = StyleSheet.create({ section: { paddingHorizontal: Space.md, gap: Space.sm, paddingBottom: Space.md }, shelf: { gap: Space.sm } });
