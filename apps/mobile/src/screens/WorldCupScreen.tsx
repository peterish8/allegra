import { useFocusEffect } from '@react-navigation/native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import React, { useCallback, useRef, useState } from 'react';
import { Alert, AppState, ScrollView, StyleSheet, TextInput, View } from 'react-native';
import { CUP_POOLS, WORLD_CUP_SIZES, type CupAction, type CupSong, type CupSummary, type CupView, type QuickCupInput } from '@shared/worldCup';
import type { UnifiedSong as CatalogSong } from '@shared/types';
import { AppSafeArea } from '../components/AppScreen';
import { PageBack } from '../components/nav/PageBack';
import { useAccount } from '../services/account/AccountProvider';
import { type ApiResult, call } from '../services/blend/blendApi';
import { StreamService } from '../services/stream/StreamService';
import { streamIdFor } from '../services/stream/streamSong';
import { changeCup, cupTrack, exportCup, getCup, listCups, makeCup, searchCupTracks } from '../services/worldCup';
import { usePlayerStore } from '../store/playerStore';
import type { LibraryStackParamList } from '../types/navigation';
import { Artwork, Button, ListRow, Panel, Radius, Signal, Space, Surface, Text, useBottomClearance } from '../ui';

type Props = NativeStackScreenProps<LibraryStackParamList, 'WorldCup'>;

export function WorldCupScreen(props: Props) {
  const account = useAccount();
  return <CupScreen key={account.profile?.userId ?? 'guest'} {...props}
    token={account.signedIn ? account.token : null} signIn={() => void account.signInWithGoogle()} />;
}

function CupScreen({ navigation, route, token, signIn }: Props & { token: string | null; signIn: () => void }) {
  const id = route.params?.cupId;
  const bottom = useBottomClearance();
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [archiveOpen, setArchiveOpen] = useState(false);
  const [creating, setCreating] = useState(false);
  const [cup, setCup] = useState<CupView | null>(null);
  const [cups, setCups] = useState<CupSummary[]>([]);
  const [archive, setArchive] = useState<CupSummary[]>([]);
  const [bracket, setBracket] = useState(false);
  const [options, setOptions] = useState<QuickCupInput>({ size: 8, pool: 'surprise' });
  const [playlists, setPlaylists] = useState<{ id: string; name: string }[]>([]);
  const [replacement, setReplacement] = useState<CupSong | null>(null);
  const [matches, setMatches] = useState<CatalogSong[]>([]);
  const [query, setQuery] = useState('');
  const [message, setMessage] = useState('');
  const playing = usePlayerStore(state => state.isPlaying ? state.currentSongId : null);
  const pending = useRef(false);
  const currentAccount = useRef(token);
  currentAccount.current = token;
  const currentCup = cup?.id === id ? cup : null;

  useFocusEffect(useCallback(() => {
    if (!token) return;
    let controller: AbortController;
    function reload() {
      if (!token) return;
      controller?.abort();
      controller = new AbortController();
      const { signal } = controller;
      if (id) {
        void getCup(token, id, signal).then(result => {
          if (signal.aborted) return;
          if (result.ok === true) setCup(previous => previous?.id !== id || previous.revision <= result.data.revision ? result.data : previous);
          else setError(result.error);
        });
      } else {
        void listCups(token, archiveOpen, signal).then(result => {
          if (signal.aborted) return;
          if (result.ok === true) (archiveOpen ? setArchive : setCups)(result.data);
          else setError(result.error);
        });
      }
    }
    reload();
    const subscription = AppState.addEventListener('change', state => { if (state === 'active') reload(); });
    return () => { controller?.abort(); subscription.remove(); };
  }, [archiveOpen, id, token]));

  const open = (cupId?: string) => {
    setCup(null); setBracket(false); setError(''); setMessage(''); setReplacement(null); setArchiveOpen(false);
    navigation.setParams({ cupId });
  };

  async function run<T>(request: () => Promise<ApiResult<T>>, done: (data: T) => void) {
    if (!token || pending.current) return;
    pending.current = true;
    setBusy(true);
    setError('');
    setMessage('');
    try {
      const result = await request();
      if (currentAccount.current !== token) return;
      if (result.ok === true) done(result.data);
      else {
        setError(result.error);
        if (result.status === 409 && id) {
          const fresh = await getCup(token, id);
          if (fresh.ok && currentAccount.current === token) setCup(fresh.data);
        }
      }
    } finally { pending.current = false; setBusy(false); }
  }

  const change = (input: { action: 'start' | 'undo' | 'restart' | 'reshuffle' } |
    Omit<Extract<CupAction, { battleId: string }>, 'revision'> | Omit<Extract<CupAction, { replacementId: string }>, 'revision'>) => {
    if (!token || !currentCup) return;
    void run(() => changeCup(token, currentCup.id, { ...input, revision: currentCup.revision }),
      result => { setCup(result); setReplacement(null); });
  };

  function listen(song: CupSong) {
    const track = cupTrack(song);
    const state = usePlayerStore.getState();
    if (state.currentSongId === streamIdFor(track)) state.requestPlayback(!state.isPlaying);
    else if (!StreamService.play([track])) setError('This song is unavailable to stream.');
  }

  function list(entries: CupSummary[], title: string) {
    return entries.length > 0 && <Panel><Text variant="title">{title}</Text>{entries.map(entry => <ListRow
      key={entry.id} title={entry.name} subtitle={entry.status === 'playing'
        ? `${entry.votes} of ${entry.totalBattles} votes · ${entry.currentRound ?? ''}` : `${entry.participantCount} songs · ${entry.rounds} rounds`}
      onPress={() => open(entry.id)} />)}</Panel>;
  }

  const battle = currentCup?.current;
  const lastArchive = archive.at(-1);
  return <AppSafeArea edges={['top']} style={styles.screen}>
    <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={[styles.content, { paddingBottom: bottom }]}>
      <View style={styles.heading}>
        {id ? <Button label="Cups" icon="arrow-back" onPress={() => open()} disabled={busy} /> : <PageBack />}
        <Text variant="display" accessibilityRole="header" style={styles.title}>{currentCup?.name ?? 'Music World Cup'}</Text>
        {token && !id && <Button label={archiveOpen ? 'Back to Cups' : 'Archive'} icon="archive-outline"
          onPress={() => { setArchiveOpen(value => !value); setError(''); }} />}
      </View>
      {currentCup?.description ? <Text tone="secondary">{currentCup.description}</Text> : null}
      {error ? <Text accessibilityRole="alert">{error}</Text> : null}
      {message ? <Text accessibilityLiveRegion="polite">{message}</Text> : null}
      {!token ? <Panel><Text>Sign in to play. You can continue on the web or in your app.</Text><Button label="Sign in" variant="primary" onPress={signIn} /></Panel>
        : id ? !currentCup ? (!error && <Text>Opening your Cup…</Text>) : <>
          {currentCup.status === 'ready' && <Panel>
            <Text variant="title">{currentCup.participantCount} songs · {currentCup.rounds} rounds</Text>
            <View style={styles.actions}>
              <Button label="Start Round 1" variant="primary" onPress={() => change({ action: 'start' })} disabled={busy} />
              {currentCup.mode === 'quick' && <Button label="Reshuffle" onPress={() => change({ action: 'reshuffle' })} disabled={busy} />}
            </View>
            {replacement && <View style={styles.group}>
              <Text variant="lead">Replace {replacement.title}</Text>
              <TextInput accessibilityLabel="Search songs" value={query} onChangeText={setQuery} style={styles.input} placeholder="Find a song" placeholderTextColor={Signal.inkMuted} />
              <View style={styles.actions}>
                <Button label="Search" disabled={busy || !query.trim()} onPress={() => void run(() => searchCupTracks(token, query.trim()), result => setMatches(result.results))} />
                <Button label="Cancel" onPress={() => setReplacement(null)} />
              </View>
              {matches.filter(song => !currentCup.songs.some(entry => entry.id === song.id)).slice(0, 8).map(song =>
                <ListRow key={song.id} title={song.title} subtitle={song.artist} onPress={() => change({ action: 'replace', songId: replacement.id, replacementId: song.id })} />)}
            </View>}
            {currentCup.songs.map(song => <ListRow key={song.id} title={song.title} subtitle={song.artist}
              {...(currentCup.mode === 'quick' ? { onPress: () => { setReplacement(song); setMatches([]); setQuery(''); } } : {})} />)}
          </Panel>}
          {currentCup.status === 'playing' && battle && <>
            <View style={styles.group} accessibilityLiveRegion="polite">
              <Text variant="title">{battle.roundName}</Text>
              <Text tone="secondary">Battle {battle.number} of {battle.count} · {currentCup.votes.length} of {currentCup.totalBattles} votes</Text>
            </View>
            <View style={styles.arena}>{battle.songs.map(song => {
              const isPlaying = playing === streamIdFor(cupTrack(song));
              return <View key={song.id} style={styles.fighter}>
                <View style={styles.cover}><Artwork uri={song.artwork} style={StyleSheet.absoluteFill} title={song.title} artist={song.artist} /></View>
                <Text variant="lead">{song.title}</Text><Text tone="secondary">{song.artist}</Text>
                <Button label={isPlaying ? 'Pause' : 'Listen'} onPress={() => listen(song)} icon={isPlaying ? 'pause' : 'play'} />
                <Button label="Pick this song" accessibilityLabel={`Pick ${song.title}`} variant="primary" haptic="select" disabled={busy}
                  onPress={() => change({ action: 'vote', battleId: battle.id, winnerId: song.id })} />
              </View>;
            })}</View>
          </>}
          {currentCup.status === 'complete' && <Panel>
            <Text variant="title">Top three</Text>
            {currentCup.podium.map((song, index) => <ListRow key={song.id} title={song.title}
              subtitle={`${['Champion', 'Runner-up', 'Third place'][index]} · ${song.artist}`} onPress={() => listen(song)} />)}
            <Text variant="lead">Save to a playlist</Text>
            <View style={styles.actions}>{([4, 8, 'all'] as const).map(size => <Button key={size} label={size === 'all' ? 'All songs' : `Top ${size}`}
              disabled={busy} onPress={() => void run(() => exportCup(token, currentCup.id, size), result => setMessage(`Saved ${result.name} to your playlists.`))} />)}</View>
          </Panel>}
          {currentCup.status !== 'ready' && <View style={styles.actions}>
            {currentCup.status === 'playing' && <Button label={bracket ? 'Hide bracket' : 'Bracket'} onPress={() => setBracket(value => !value)} />}
            {currentCup.votes.length > 0 && <Button label="Undo vote" disabled={busy} onPress={() => change({ action: 'undo' })} />}
            <Button label="Restart Cup" disabled={busy} onPress={() => Alert.alert('Restart Cup?', 'The votes in this Cup will be cleared.', [
              { text: 'Cancel', style: 'cancel' }, { text: 'Restart', style: 'destructive', onPress: () => change({ action: 'restart' }) }
            ])} />
          </View>}
          {bracket && currentCup.status === 'playing' && <Panel><Text variant="title">Bracket</Text>{currentCup.battles.map(entry => <ListRow key={entry.id}
            title={entry.songs.map(song => song.id === entry.winnerId ? `${song.title} ✓` : song.title).join(' vs ')} subtitle={`${entry.roundName} · ${entry.number}`} />)}</Panel>}
        </> : archiveOpen ? <>
          {list(archive, 'Completed Cups')}
          {!archive.length && <Text tone="secondary">No completed Cups yet.</Text>}
          {lastArchive && archive.length % 25 === 0 && <Button label="Load older Cups" disabled={busy} onPress={() => void run(
            () => listCups(token, true, undefined, lastArchive.updatedAt), older => {
              if (older.length) setArchive([...archive, ...older]); else setMessage('You’re at the end of the archive.');
            })} />}
        </> : <>
          <Text tone="secondary">Two songs at a time. Pick the one you’d keep.</Text>
          <Button label={creating ? 'Close Quick Cup setup' : 'Create Quick Cup'} variant="primary" onPress={() => setCreating(value => !value)} />
          {creating && <Panel>
            <Text variant="lead">Song pool</Text>
            <View style={styles.actions}>{CUP_POOLS.map(([pool, label]) => <Button key={pool} label={label}
              variant={options.pool === pool ? 'primary' : 'secondary'} onPress={() => {
                setOptions({ ...options, pool });
                if (pool === 'playlist') void run(() => call<{ id: string; name: string }[]>('GET', '/api/libraries', token), setPlaylists);
              }} />)}</View>
            {options.pool === 'playlist' && <View style={styles.actions}>{playlists.map(playlist => <Button key={playlist.id} label={playlist.name}
              variant={options.playlistId === playlist.id ? 'primary' : 'secondary'} onPress={() => setOptions({ ...options, playlistId: playlist.id })} />)}</View>}
            <Text variant="lead">Number of songs</Text>
            <View style={styles.actions}>{WORLD_CUP_SIZES.map(size => <Button key={size} label={String(size)}
              variant={options.size === size ? 'primary' : 'secondary'} onPress={() => setOptions({ ...options, size })} />)}</View>
            <Text variant="lead">Optional filters</Text>
            <TextInput accessibilityLabel="Artist" placeholder="Artist" placeholderTextColor={Signal.inkMuted} style={styles.input}
              maxLength={100} value={options.artist ?? ''} onChangeText={artist => setOptions({ ...options, artist })} />
            <TextInput accessibilityLabel="Language" placeholder="Language" placeholderTextColor={Signal.inkMuted} style={styles.input}
              maxLength={40} value={options.language ?? ''} onChangeText={language => setOptions({ ...options, language })} />
            <View style={styles.actions}>{([undefined, 'Saavn', 'Gaana'] as const).map(source => <Button key={source ?? 'any'} label={source ?? 'Any source'}
              variant={options.source === source ? 'primary' : 'secondary'} onPress={() => setOptions({ ...options, source })} />)}</View>
            <Button label={busy ? 'Picking songs…' : 'Preview songs'} variant="primary" disabled={busy || (options.pool === 'playlist' && !options.playlistId)}
              onPress={() => void run(() => makeCup(token, options), next => { open(next.id); setCup(next); })} />
          </Panel>}
          {list(cups.filter(entry => entry.status === 'playing'), 'Continue here')}
          {list(cups.filter(entry => entry.mode === 'ai' && entry.status === 'ready'), 'AI Cups ready to play')}
          {list(cups.filter(entry => entry.mode === 'quick' && entry.status === 'ready'), 'Quick Cups ready to play')}
        </>}
    </ScrollView>
  </AppSafeArea>;
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: Surface.base },
  content: { paddingHorizontal: Space.md, gap: Space.md },
  title: { flexShrink: 1 },
  heading: { alignItems: 'center', flexDirection: 'row', flexWrap: 'wrap', gap: Space.sm },
  actions: { flexDirection: 'row', flexWrap: 'wrap', gap: Space.xs },
  group: { gap: Space.xs },
  arena: { flexDirection: 'row', gap: Space.sm },
  fighter: { flex: 1, minWidth: 0, backgroundColor: Surface.raised, borderRadius: Radius.panel, padding: Space.sm, gap: Space.sm },
  cover: { aspectRatio: 1, borderRadius: Radius.art, backgroundColor: Surface.base, overflow: 'hidden' },
  input: { minHeight: 48, borderRadius: Radius.control, paddingHorizontal: Space.sm, color: Signal.ink, backgroundColor: Surface.raised },
});
