import { useFocusEffect, useNavigation } from '@react-navigation/native';
import type { BottomTabNavigationProp } from '@react-navigation/bottom-tabs';
import React, { useCallback, useState } from 'react';
import { AppState, View } from 'react-native';
import type { CupSummary } from '@shared/worldCup';
import { useAccount } from '../../services/account/AccountProvider';
import { cupMix, cupTrack, listCups } from '../../services/worldCup';
import type { MixParams, TabParamList } from '../../types/navigation';
import { ListRow, Panel, Space } from '../../ui';
import { GUTTER } from './StreamHome';

export function WorldCupShelf() {
  const navigation = useNavigation<BottomTabNavigationProp<TabParamList>>();
  const account = useAccount();
  return <CupShelf key={account.profile?.userId ?? 'guest'} token={account.signedIn ? account.token : null}
    openCup={id => navigation.navigate('Library', { screen: 'WorldCup', params: id ? { cupId: id } : {} })}
    openMix={mix => navigation.navigate('Browse', { screen: 'Mix', params: mix })} />;
}

function CupShelf({ token, openCup, openMix }: { token: string | null; openCup: (id?: string) => void; openMix: (mix: MixParams) => void }) {
  const [cups, setCups] = useState<CupSummary[]>([]);
  const [mix, setMix] = useState<MixParams | null>(null);
  useFocusEffect(useCallback(() => {
    if (!token) return;
    let controller: AbortController;
    const refresh = () => {
      controller?.abort();
      controller = new AbortController();
      const { signal } = controller;
      void listCups(token, false, signal).then(result => { if (!signal.aborted && result.ok) setCups(result.data); });
      void cupMix(token, signal).then(result => {
        if (!signal.aborted && result.ok) setMix(result.data ? { kind: 'stream', title: result.data.title, songs: result.data.songs.map(cupTrack) } : null);
      });
    };
    refresh();
    const subscription = AppState.addEventListener('change', state => { if (state === 'active') refresh(); });
    return () => { controller?.abort(); subscription.remove(); };
  }, [token]));
  const active = cups.find(cup => cup.status === 'playing');
  const invitation = cups.find(cup => cup.mode === 'ai' && cup.status === 'ready');
  return <View style={{ paddingHorizontal: GUTTER, marginBottom: Space.sm }}>
    <Panel>
      <ListRow title="Music World Cup" subtitle="Two songs. Pick your favourite." onPress={() => openCup()} />
      {active && <ListRow title="Continue here" subtitle={active.name} onPress={() => openCup(active.id)} />}
      {invitation && <ListRow title="AI Cup ready to play" subtitle={invitation.name} onPress={() => openCup(invitation.id)} />}
      {mix && <ListRow title={mix.title} subtitle={`Mix · ${mix.songs.length} songs`} onPress={() => openMix(mix)} />}
    </Panel>
  </View>;
}
