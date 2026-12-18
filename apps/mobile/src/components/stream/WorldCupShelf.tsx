import { useFocusEffect } from '@react-navigation/native';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { LinearGradient } from 'expo-linear-gradient';
import React, { useCallback, useState } from 'react';
import { AppState, StyleSheet, View, useWindowDimensions } from 'react-native';
import { useAccount } from '../../services/account/AccountProvider';
import { cupMix, cupTrack } from '../../services/worldCup';
import type { MixParams } from '../../types/navigation';
import { CollectionCard, IconButton, Radius, Space, Surface, Tactile, Text } from '../../ui';
import { countOf } from '../../utils/formatters';
import Artwork from '../allegra/Artwork';
import { useArtworkPalette } from '../allegra/useArtworkPalette';
import { NEUTRAL_AURA, shadePalette } from '../allegra/palette';
import { GUTTER } from './StreamHome';

type CupMix = Extract<MixParams, { kind: 'stream' }>;
type CupFeed = { owner: string; mix: CupMix | null };

export function useWorldCupFeed() {
  const account = useAccount();
  const owner = account.profile?.userId ?? '';
  const token = account.signedIn ? account.token : null;
  const [feed, setFeed] = useState<CupFeed | null>(null);
  useFocusEffect(useCallback(() => {
    if (!token || !owner) return;
    let controller: AbortController;
    const refresh = () => {
      controller?.abort();
      controller = new AbortController();
      const { signal } = controller;
      void cupMix(token, signal).then(result => {
        if (!signal.aborted && result.ok) setFeed({
          owner,
          mix: result.data?.songs.length ? { kind: 'stream', title: result.data.title, songs: result.data.songs.map(cupTrack) } : null,
        });
      });
    };
    refresh();
    const subscription = AppState.addEventListener('change', state => { if (state === 'active') refresh(); });
    return () => { controller?.abort(); subscription.remove(); };
  }, [token, owner]));
  return token && feed?.owner === owner ? feed : null;
}

/** Four actual recommendations, not a static promo illustration. */
function CupArtwork({ mix, size }: { mix: CupMix; size: number }) {
  const songs = mix.songs.slice(0, 4);
  const cell = size / 2;
  if (songs.length <= 1) return <Artwork uri={songs[0]?.highResArt} title={mix.title} size={size} style={{ width: size, height: size }} />;
  if (songs.length < 4) return <View style={[styles.artRow, { width: size, height: size }]}>
    <Artwork uri={songs[0].highResArt} title={songs[0].title} size={size} style={{ width: cell, height: size }} />
    <View>{songs.slice(1).map((song, index) => <Artwork key={index} uri={song.highResArt} title={song.title} size={cell} style={{ width: cell, height: size / (songs.length - 1) }} />)}</View>
  </View>;
  return <View style={{ width: size, height: size }}>
    {[0, 2].map(start => <View key={start} style={styles.artRow}>
      {songs.slice(start, start + 2).map((song, index) => <Artwork key={start + index} uri={song.highResArt} title={song.title} artist={song.artist} size={cell} style={{ width: cell, height: cell }} />)}
    </View>)}
  </View>;
}

export function WorldCupMixCard({ mix, openMix }: { mix: CupMix; openMix: (mix: CupMix) => void }) {
  return <CollectionCard title={mix.title} meta={countOf(mix.songs.length, 'song')} artwork={<CupArtwork mix={mix} size={148} />} onPress={() => openMix(mix)} />;
}

// Remember today's impression per account, even if the feed cell remounts or storage is unavailable.
const seenByOwner = new Map<string, string>();

/** The promo belongs to a Stream visit, not to a recyclable feed cell. */
export function useDailyWorldCupFeature(owner: string | null) {
  const [shownOwner, setShownOwner] = useState<string | null>(null);
  const dismiss = useCallback(() => setShownOwner(null), []);
  useFocusEffect(useCallback(() => {
    if (!owner) return;
    const key = `world-cup-feature-seen:${owner}`;
    let visit = 0;
    const leave = () => { visit++; dismiss(); };
    const enter = () => {
      const current = ++visit;
      dismiss();
      if (AppState.currentState === 'background' || AppState.currentState === 'inactive') return;
      // The reset follows the listener's local calendar, not UTC.
      const today = new Date().toDateString();
      if (seenByOwner.get(owner) === today) return;
      void AsyncStorage.getItem(key).catch(() => null).then(seen => {
        if (current !== visit) return;
        if (seen === today || seenByOwner.get(owner) === today) {
          seenByOwner.set(owner, today);
          return;
        }
        seenByOwner.set(owner, today);
        void AsyncStorage.setItem(key, today).catch(() => {});
        setShownOwner(owner);
      });
    };
    enter();
    const subscription = AppState.addEventListener('change', state => {
      if (state === 'active') enter();
      else leave();
    });
    return () => { leave(); subscription.remove(); };
  }, [owner, dismiss]));
  return { visible: owner !== null && shownOwner === owner, dismiss };
}

/** Closing this feature never removes its permanent collection. */
export function WorldCupFeature({ mix, openMix, onDismiss }: { mix: CupMix; openMix: (mix: CupMix) => void; onDismiss: () => void }) {
  const { width } = useWindowDimensions();
  const palette = useArtworkPalette(mix.songs[0]?.highResArt, [NEUTRAL_AURA.primary]);
  const backgroundColor = shadePalette(palette, 0.23).primary;
  const size = Math.min(220, Math.floor((width - 2 * GUTTER) * 0.5));
  return <View style={[styles.feature, { backgroundColor }]}>
    <Tactile accessibilityRole="button" accessibilityLabel="Songs you might like, inspired by your World Cup" onPress={() => openMix(mix)} pressScale={0.98} style={styles.featureRow}>
      <View style={styles.art}>
        <CupArtwork mix={mix} size={size} />
        <LinearGradient pointerEvents="none" colors={['transparent', backgroundColor]} start={{ x: 0.65, y: 0.5 }} end={{ x: 1, y: 0.5 }} style={StyleSheet.absoluteFill} />
      </View>
      <View style={styles.copy}>
        <Text variant="lead">Songs you might like</Text>
        <Text variant="caption" tone="secondary">Inspired by your World Cup picks</Text>
        <Text variant="secondary">{countOf(mix.songs.length, 'song')}</Text>
      </View>
    </Tactile>
    <View style={styles.dismiss}>
      <IconButton icon="close" label="Dismiss World Cup recommendation feature" variant="plain" onPress={onDismiss} />
    </View>
  </View>;
}

const styles = StyleSheet.create({
  artRow: { flexDirection: 'row' },
  feature: { marginHorizontal: GUTTER, marginBottom: Space.md, borderRadius: Radius.well, backgroundColor: Surface.raised, overflow: 'hidden' },
  featureRow: { flexDirection: 'row', alignItems: 'center' },
  art: { overflow: 'hidden' },
  copy: { flex: 1, minWidth: 0, gap: Space.xs, paddingTop: Space.xxl, paddingBottom: Space.md, paddingRight: Space.sm },
  dismiss: { position: 'absolute', top: 0, right: 0 },
});
