import { useFocusEffect } from '@react-navigation/native';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { LinearGradient } from 'expo-linear-gradient';
import React, { useCallback, useEffect, useState } from 'react';
import { AppState, StyleSheet, View, useWindowDimensions } from 'react-native';
import type { CupSummary } from '@shared/worldCup';
import { useAccount } from '../../services/account/AccountProvider';
import { cupMix, cupTrack, listCups } from '../../services/worldCup';
import type { MixParams } from '../../types/navigation';
import { CollectionCard, IconButton, ListRow, Panel, Radius, Space, Surface, Tactile, Text } from '../../ui';
import { countOf } from '../../utils/formatters';
import Artwork from '../allegra/Artwork';
import { useArtworkPalette } from '../allegra/useArtworkPalette';
import { NEUTRAL_AURA, shadePalette } from '../allegra/palette';
import { GUTTER } from './StreamHome';

type CupMix = Extract<MixParams, { kind: 'stream' }>;
type CupFeed = { owner: string; cups: CupSummary[]; mix: CupMix | null };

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
      void listCups(token, false, signal).then(result => {
        if (!signal.aborted && result.ok) setFeed(old => ({ owner, cups: result.data, mix: old?.owner === owner ? old.mix : null }));
      });
      void cupMix(token, signal).then(result => {
        if (!signal.aborted && result.ok) setFeed(old => ({
          owner, cups: old?.owner === owner ? old.cups : [],
          mix: result.data?.songs.length ? { kind: 'stream', title: result.data.title, songs: result.data.songs.map(cupTrack) } : null,
        }));
      });
    };
    refresh();
    const subscription = AppState.addEventListener('change', state => { if (state === 'active') refresh(); });
    return () => { controller?.abort(); subscription.remove(); };
  }, [token, owner]));
  return token && feed?.owner === owner ? feed : null;
}

export function WorldCupInvitations({ cups, openCup }: { cups: CupSummary[]; openCup: (id: string) => void }) {
  const active = cups.find(cup => cup.status === 'playing');
  const invitation = cups.find(cup => cup.mode === 'ai' && cup.status === 'ready');
  if (!active && !invitation) return null;
  return <View style={{ paddingHorizontal: GUTTER, marginBottom: Space.sm }}>
    <Panel>
      {active && <ListRow title="Continue your Cup" subtitle={active.name} onPress={() => openCup(active.id)} />}
      {invitation && <ListRow title="AI Cup ready to play" subtitle={invitation.name} onPress={() => openCup(invitation.id)} />}
    </Panel>
  </View>;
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

/** Dismissing the feature never removes its permanent collection. Remember the listener’s choice across recommendation refreshes. */
export function WorldCupFeature({ mix, owner, openMix }: { mix: CupMix; owner: string; openMix: (mix: CupMix) => void }) {
  const { width } = useWindowDimensions();
  const palette = useArtworkPalette(mix.songs[0]?.highResArt, [NEUTRAL_AURA.primary]);
  const backgroundColor = shadePalette(palette, 0.23).primary;
  const size = Math.min(220, Math.floor((width - 2 * GUTTER) * 0.5));
  const key = `world-cup-feature:${owner}`;
  const [visibility, setVisibility] = useState<{ key: string; show: boolean } | null>(null);
  useEffect(() => {
    let alive = true;
    void AsyncStorage.getItem(key).then(value => {
      if (alive) setVisibility({ key, show: value !== 'dismissed' });
    }).catch(() => { if (alive) setVisibility({ key, show: true }); });
    return () => { alive = false; };
  }, [key]);
  if (visibility?.key !== key || !visibility.show) return null;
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
      <IconButton icon="close" label="Dismiss World Cup recommendation feature" variant="plain" onPress={() => {
        setVisibility({ key, show: false });
        void AsyncStorage.setItem(key, 'dismissed').catch(() => {});
      }} />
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
