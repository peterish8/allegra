import { useFocusEffect, useNavigation } from '@react-navigation/native';
import type { BottomTabNavigationProp } from '@react-navigation/bottom-tabs';
import React, { useCallback, useEffect, useState } from 'react';
import { AppState, ScrollView, StyleSheet, View, useWindowDimensions } from 'react-native';
import type { CupSummary } from '@shared/worldCup';
import { useAccount } from '../../services/account/AccountProvider';
import { cupMix, cupTrack, listCups } from '../../services/worldCup';
import type { MixParams, TabParamList } from '../../types/navigation';
import { Artwork, CollectionCard, Control, IconButton, ListRow, Panel, Radius, Space, Surface, Tactile, Text } from '../../ui';
import { countOf } from '../../utils/formatters';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { diag } from '../../utils/diag';
import { LinearGradient } from 'expo-linear-gradient';
import { useArtworkPalette } from '../allegra/useArtworkPalette';
import { shadePalette } from '../allegra/palette';
import { SectionHeading } from '../allegra/home';
import { GUTTER } from './StreamHome';

type ShelfProps = { mixes: MixParams[]; onOpenMix: (mix: MixParams) => void; onMixActions: (mix: MixParams) => void };

export function WorldCupShelf(props: ShelfProps) {
  const navigation = useNavigation<BottomTabNavigationProp<TabParamList>>();
  const account = useAccount();
  const accountId = account.signedIn ? account.profile?.userId ?? 'guest' : 'guest';
  return <CupShelf {...props} key={accountId} accountId={accountId} token={account.signedIn ? account.token : null}
    openMix={mix => navigation.navigate('Browse', { screen: 'Mix', params: mix })} />;
}

/** Invitations and unfinished Cups stay near the top; only recommendations move to Made for you. */
export function WorldCupInvitations() {
  const navigation = useNavigation<BottomTabNavigationProp<TabParamList>>();
  const account = useAccount();
  if (!account.signedIn || !account.token) return null;
  return <CupInvitations key={account.profile?.userId ?? 'guest'} token={account.token}
    openCup={id => navigation.navigate('Library', { screen: 'WorldCup', params: { cupId: id } })} />;
}

function CupInvitations({ token, openCup }: { token: string; openCup: (id: string) => void }) {
  const [cups, setCups] = useState<CupSummary[]>([]);
  useFocusEffect(useCallback(() => {
    let controller: AbortController;
    const refresh = () => {
      controller?.abort();
      controller = new AbortController();
      const { signal } = controller;
      void listCups(token, false, signal).then(result => { if (!signal.aborted && result.ok) setCups(result.data); });
    };
    refresh();
    const subscription = AppState.addEventListener('change', state => { if (state === 'active') refresh(); });
    return () => { controller?.abort(); subscription.remove(); };
  }, [token]));
  const active = cups.find(cup => cup.status === 'playing');
  const invitation = cups.find(cup => cup.mode === 'ai' && cup.status === 'ready');
  if (!active && !invitation) return null;
  return <View style={styles.panel}><Panel>
    {active && <ListRow title="Continue your Cup" subtitle={active.name} onPress={() => openCup(active.id)} />}
    {invitation && <ListRow title="AI Cup ready to play" subtitle={invitation.name} onPress={() => openCup(invitation.id)} />}
  </Panel></View>;
}

function CupShelf({ token, accountId, openMix, mixes, onOpenMix, onMixActions }: ShelfProps & { token: string | null; accountId: string; openMix: (mix: MixParams) => void }) {
  const [mix, setMix] = useState<Extract<MixParams, { kind: 'stream' }> | null>(null);
  useFocusEffect(useCallback(() => {
    if (!token) return;
    let controller: AbortController;
    const refresh = () => {
      controller?.abort();
      controller = new AbortController();
      const { signal } = controller;
      void cupMix(token, signal).then(result => {
        if (!signal.aborted && result.ok) setMix(result.data ? { kind: 'stream', title: result.data.title, songs: result.data.songs.map(cupTrack) } : null);
      });
    };
    refresh();
    const subscription = AppState.addEventListener('change', state => { if (state === 'active') refresh(); });
    return () => { controller?.abort(); subscription.remove(); };
  }, [token]));
  const [dismissed, setDismissed] = useState<boolean | null>(null);
  const storageKey = `world-cup-feature-dismissed:${accountId}`;
  useEffect(() => {
    let alive = true;
    void AsyncStorage.getItem(storageKey).then(value => { if (alive) setDismissed(value === '1'); })
      .catch(() => { if (alive) setDismissed(false); });
    return () => { alive = false; };
  }, [storageKey]);
  const dismiss = () => {
    setDismissed(true);
    void AsyncStorage.setItem(storageKey, '1').catch(error => {
      const message = error instanceof Error ? error.message : String(error);
      diag('world-cup-shelf', `Could not save featured mix dismissal: ${message}`);
    });
  };
  if (!mix && !mixes.length) return null;
  return <>
    {mix && dismissed === false && <FeaturedCupMix mix={mix} onOpen={() => openMix(mix)} onDismiss={dismiss} />}
    {(mix || mixes.length > 0) && <>
      <SectionHeading title="Made for you" />
      <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.collections}>
        {mix && <CollectionCard title={mix.title} meta={`Mix · ${countOf(mix.songs.length, 'song')}`} uri={mix.songs[0]?.highResArt} onPress={() => openMix(mix)} />}
        {mixes.map(item => <CollectionCard key={item.title} title={item.title} meta={`Mix · ${countOf(item.songs.length, 'song')}`} uri={item.kind === 'stream' ? item.songs[0]?.highResArt : item.songs[0]?.coverImageUri} onPress={() => onOpenMix(item)} onActions={() => onMixActions(item)} />)}
      </ScrollView>
    </>}
  </>;
}

function FeaturedCupMix({ mix, onOpen, onDismiss }: { mix: Extract<MixParams, { kind: 'stream' }>; onOpen: () => void; onDismiss: () => void }) {
  const { width } = useWindowDimensions();
  const covers = mix.songs.slice(0, 4);
  const tile = Math.max(36, Math.floor((width - GUTTER * 2) * 0.23));
  const palette = shadePalette(useArtworkPalette(covers[0]?.highResArt), 0.27);
  return <View style={styles.feature}>
    <LinearGradient colors={[palette.primary, Surface.raised]} start={{ x: 0, y: 0 }} end={{ x: 1, y: 0 }} style={StyleSheet.absoluteFill} />
    <Tactile onPress={onOpen} accessibilityRole="button" accessibilityLabel="Songs you might like, inspired by your World Cup" style={styles.featureBody}>
      <View style={{ width: tile * 2, height: tile * 2, flexDirection: 'row', flexWrap: 'wrap', overflow: 'hidden' }}>
        {covers.map((song, i) => <Artwork key={`${song.id}:${i}`} size={tile} style={{ width: tile, height: tile }} title={song.title} uri={song.highResArt || song.thumbnail} />)}
        <LinearGradient pointerEvents="none" colors={['transparent', palette.primary]} start={{ x: 0, y: 0 }} end={{ x: 1, y: 0 }} style={styles.coverFade} />
      </View>
      <View style={styles.copy}>
        <Text variant="lead">Songs you might like</Text>
        <Text variant="caption" tone="secondary">Inspired by your World Cup</Text>
        <Text variant="secondary" tone="secondary">{countOf(mix.songs.length, 'song')} · Open mix</Text>
      </View>
    </Tactile>
    <View style={styles.close}><IconButton icon="close" label="Dismiss featured World Cup mix" variant="plain" onPress={onDismiss} /></View>
  </View>;
}

const styles = StyleSheet.create({
  panel: { paddingHorizontal: GUTTER, marginBottom: Space.sm },
  collections: { paddingHorizontal: GUTTER, gap: Space.sm },
  feature: { marginHorizontal: GUTTER, marginBottom: Space.md, borderRadius: Radius.panel, overflow: 'hidden', backgroundColor: Surface.raised },
  featureBody: { flexDirection: 'row', alignItems: 'center' },
  copy: { flex: 1, paddingHorizontal: Space.sm, paddingTop: Control.target, paddingBottom: Space.sm, gap: Space.xs },
  close: { position: 'absolute', right: 0, top: 0 },
  coverFade: { position: 'absolute', right: 0, top: 0, bottom: 0, width: Space.xl },
});
