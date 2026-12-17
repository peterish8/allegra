/**
 * Search results by kind: artists, albums and playlists from YouTube Music a page at a time, plus your own playlists.
 * Each list has one loading state (row placeholders), one empty message and one retry. The chip above already
 * names the kind, so a list carries no heading of its own.
 */
import React from 'react';
import { StyleSheet, View } from 'react-native';
import { Button, EmptyState, GUTTER, ListRow, RowPlaceholder, SectionHeading, Space, Text } from '../../ui';
import { useSavedQuickPicks } from '../library/SavedQuickPicks';
import { useHybridSearch } from '../../hooks/useHybridSearch';
import type { SearchTab } from '../../services/search/hybrid/engine';
import type { SearchItem } from '../../services/search/hybrid/normalize';
import type { SearchCategory } from '../../store/searchSessionStore';
import { usePlaylistStore } from '../../store/playlistStore';
import { navigationRef } from '../../utils/navigationService';
import type { Playlist } from '../../types/song';

const fold = (text: string) => text.toLowerCase().normalize('NFKD').replace(/[\u0300-\u036f]/g, '').trim();

/** Placeholder rows in the shape of the results they stand for: the one loading state on Search. */
export const SearchLoading: React.FC<{ rows?: number; label?: string }> = ({ rows = 4, label = 'Searching' }) => (
  <View accessible accessibilityRole="progressbar" accessibilityLabel={label} style={styles.loading}>
    {Array.from({ length: rows }, (_, i) => <RowPlaceholder key={i} />)}
  </View>
);

export const openSearchItem = (item: SearchItem) => {
  if (!item.browseId) return;
  if (item.kind === 'artist') navigationRef.navigate('Main', { screen: 'Browse', params: { screen: 'Artist', params: { name: item.title, browseId: item.browseId } } });
  else navigationRef.navigate('Main', { screen: 'Browse', params: { screen: 'Collection', params: { browseId: item.browseId, title: item.title, thumbnail: item.thumbnail } } });
};

const openPlaylist = (playlist: Playlist) =>
  navigationRef.navigate('Main', { screen: 'Library', params: { screen: 'PlaylistDetail', params: { playlistId: playlist.id } } });
const openQuickPicks = () => navigationRef.navigate('Main', { screen: 'Browse', params: { screen: 'QuickPicks' } });

/** Your playlists whose name matches, and the saved Quick picks when the words fit it. */
export function useMatchingPlaylists(query: string) {
  const playlists = usePlaylistStore(s => s.playlists);
  const { entry } = useSavedQuickPicks();
  const needle = fold(query);
  const matching = needle ? playlists.filter(p => fold(p.name).includes(needle)) : [];
  const quickPicks = !!needle && !!entry?.saved && 'quick picks'.includes(needle);
  return { matching, quickPicks, art: entry?.songs[0]?.highResArt, count: matching.length + (quickPicks ? 1 : 0) };
}

/** Rows for your matching playlists, with no heading: the caller decides whether one is needed. */
export function LocalPlaylistRows({ query, limit }: { query: string; limit?: number }) {
  const { matching, quickPicks, art } = useMatchingPlaylists(query);
  const rows = limit === undefined ? matching : matching.slice(0, limit);
  return <View style={styles.list}>
    {quickPicks ? <ListRow title="Quick picks" subtitle="Live · Updates on this phone" artwork={{ uri: art, title: 'Quick picks' }} chevron onPress={openQuickPicks} /> : null}
    {rows.map(p => <ListRow key={p.id} title={p.name} subtitle="Your playlist" artwork={{ uri: p.coverImageUri, title: p.name }} chevron onPress={() => openPlaylist(p)} />)}
  </View>;
}

/** Artists, albums or playlists from YouTube Music, a page at a time. */
export function OnlineResults({ query, tab, enabled, empty }: { query: string; tab: Exclude<SearchTab, 'songs'>; enabled: boolean; empty: string }) {
  const { snapshot, loadMore, retry, active } = useHybridSearch(query, tab, enabled, `category-${tab}`);
  // Too short to search online yet (one letter): nothing to wait for, so no placeholder.
  if (!enabled || !active) return null;
  const items = snapshot?.items ?? [];
  // Waiting with nothing to show: before the first answer, or while an empty kept answer is checked again.
  if (!snapshot || snapshot.status === 'loading' || (snapshot.status === 'partial' && items.length === 0)) {
    return <SearchLoading label={`Loading ${tab}`} />;
  }
  if (snapshot.status === 'failed' && items.length === 0) {
    return <EmptyState icon="cloud-offline-outline" title="Could not load these results" body="Check your connection and try again." action={{ label: 'Retry results', onPress: retry }} />;
  }
  if (items.length === 0) return <EmptyState icon="search" title={empty} body="Check the spelling or try fewer words." />;
  return <View style={styles.list}>
    {items.map(item => <ListRow key={item.key} title={item.title} subtitle={item.subtitle} artwork={{ uri: item.thumbnail, title: item.title, round: item.kind === 'artist' }} chevron onPress={() => openSearchItem(item)} />)}
    {snapshot.continuation ? <View style={styles.more}><Button label="Load more" variant="secondary" busy={snapshot.loadingMore} onPress={loadMore} /></View> : null}
    {snapshot.moreFailed ? <Text tone="secondary">Could not load more. Try again.</Text> : null}
  </View>;
}

/** The Artists, Albums and Playlists chips. All, Songs and On this phone are drawn by the screen. */
export function SearchCategoryResults({ query, category }: { query: string; category: SearchCategory }) {
  const { count } = useMatchingPlaylists(query);
  if (!query.trim()) return null;
  if (category === 'Artists') return <OnlineResults query={query} tab="artists" enabled empty="No artists match this search" />;
  if (category === 'Albums') return <OnlineResults query={query} tab="albums" enabled empty="No albums match this search" />;
  if (category !== 'Playlists') return null;
  return <>
    {count > 0 ? <><SectionHeading title="Your playlists" /><LocalPlaylistRows query={query} /><SectionHeading title="More playlists" /></> : null}
    <OnlineResults query={query} tab="playlists" enabled empty="No playlists match this search" />
  </>;
}

const styles = StyleSheet.create({
  list: { paddingHorizontal: GUTTER },
  // RowPlaceholder pads itself by Space.sm; this lines its cover up with the rows' gutter.
  loading: { paddingHorizontal: GUTTER - Space.sm },
  more: { alignItems: 'center', paddingVertical: Space.sm },
});
