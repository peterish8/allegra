'use client';

import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { Archive, ArrowLeft, GitBranch, Play, Trophy, Undo2 } from 'lucide-react';
import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { CUP_POOLS, WORLD_CUP_SIZES, cupCatalogId, cupSongKey, type CupAction, type CupSong, type CupSummary, type CupView, type QuickCupInput } from '@shared/worldCup';
import type { UnifiedSong } from '@shared/types';
import { changeWorldCup, exportWorldCup, fetchWorldCupMix, getWorldCup, listWorldCups, makeQuickCup, searchSongs } from '../lib/api';
import { paths } from '../lib/routes';
import { BlendSheet } from './blend/BlendSheet';
import '../styles/worldCup.css';

const copy = (error: unknown) => error instanceof Error ? error.message : 'Try again in a moment.';
const toSong = (song: CupSong): UnifiedSong => ({
  ...song, id: song.source === 'Gaana' ? song.id.replace(/^gaana:/, '') : song.id, streamUrl: `/api/stream/${encodeURIComponent(cupCatalogId(song))}`, playCount: 0, hasLyrics: false
});

function Cover({ song }: { song: CupSong }) {
  return <div className="cup-cover">{song.artwork ? <img src={song.artwork} alt="" loading="lazy" /> : <Trophy aria-hidden="true" />}</div>;
}

function useCupRefresh(load: (signal: AbortSignal) => void) {
  useEffect(() => {
    let controller: AbortController;
    const refresh = () => {
      if (document.visibilityState !== 'visible') return;
      controller?.abort();
      controller = new AbortController();
      load(controller.signal);
    };
    refresh();
    window.addEventListener('focus', refresh);
    document.addEventListener('visibilitychange', refresh);
    return () => {
      controller?.abort();
      window.removeEventListener('focus', refresh);
      document.removeEventListener('visibilitychange', refresh);
    };
  }, [load]);
}

export function WorldCupHome({ signedIn, onPlay }: { signedIn: boolean; onPlay: (song: UnifiedSong, queue: UnifiedSong[]) => void }) {
  const [data, setData] = useState<{ cups: CupSummary[]; mix: Awaited<ReturnType<typeof fetchWorldCupMix>> }>({ cups: [], mix: null });
  useCupRefresh(useCallback(signal => {
    if (!signedIn) return;
    void listWorldCups(false, undefined, signal).then(cups => { if (!signal.aborted) setData(previous => ({ ...previous, cups })); }).catch(() => {});
    void fetchWorldCupMix(signal).then(mix => { if (!signal.aborted) setData(previous => ({ ...previous, mix })); }).catch(() => {});
  }, [signedIn]));
  const active = data.cups.find(cup => cup.status === 'playing');
  const ready = data.cups.find(cup => cup.mode === 'ai' && cup.status === 'ready');
  return <section className="cup-home" aria-label="Music World Cup">
    <div className="cup-home-links">
      <Link href={paths.worldCup}><Trophy size={18} /> Music World Cup</Link>
      {active && <Link href={active.path}>Continue here · {active.name}</Link>}
      {ready && <Link href={ready.path}>AI Cup ready · {ready.name}</Link>}
    </div>
    {data.mix && <section className="cup-mix">
      <div><h2>{data.mix.title}</h2><p>{data.mix.songs.length} songs picked from what you play and vote for</p></div>
      <button type="button" className="cup-primary" onClick={() => {
        const mix = data.mix;
        if (mix?.songs[0]) onPlay(mix.songs[0], mix.songs);
      }}><Play size={15} /> Play mix</button>
      <details className="cup-mix-tracks"><summary>View tracks</summary>
        {data.mix.songs.map(song => <button key={song.id} className="cup-row" onClick={() => {
          if (data.mix) onPlay(song, data.mix.songs);
        }}><strong>{song.title}</strong><span>{song.artist}</span></button>)}
      </details>
    </section>}
  </section>;
}

interface PageProps {
  id?: string | undefined;
  signedIn: boolean;
  playlists: readonly { id: string; name: string }[];
  onSignIn: () => void;
  onPlay: (song: UnifiedSong) => void;
  onPlaylist: (id: string) => void;
  playingId: string | null;
}

export function WorldCupPage({ id, signedIn, playlists, onSignIn, onPlay, onPlaylist, playingId }: PageProps) {
  const router = useRouter();
  const [cup, setCup] = useState<CupView | null>(null);
  const [active, setActive] = useState<CupSummary[]>([]);
  const [archive, setArchive] = useState<CupSummary[]>([]);
  const [archiveOpen, setArchiveOpen] = useState(false);
  const [creating, setCreating] = useState(false);
  const [bracket, setBracket] = useState(false);
  const [options, setOptions] = useState<QuickCupInput>({ size: 8, pool: 'surprise' });
  const [replacing, setReplacing] = useState<CupSong | null>(null);
  const [query, setQuery] = useState('');
  const [matches, setMatches] = useState<UnifiedSong[] | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [initial, setInitial] = useState(true);

  useCupRefresh(useCallback(signal => {
    if (!signedIn) return;
    const request = id
      ? getWorldCup(id, signal).then(next => {
        if (!signal.aborted) setCup(previous => !previous || previous.revision <= next.revision ? next : previous);
      })
      : listWorldCups(false, undefined, signal).then(cups => { if (!signal.aborted) setActive(cups); });
    void request.catch(reason => { if (!signal.aborted) setError(copy(reason)); })
      .finally(() => { if (!signal.aborted) setInitial(false); });
  }, [id, signedIn]));

  useEffect(() => {
    if (!archiveOpen || !signedIn) return;
    const controller = new AbortController();
    void listWorldCups(true, undefined, controller.signal).then(next => { if (!controller.signal.aborted) setArchive(next); }).catch(reason => {
      if (!controller.signal.aborted) setError(copy(reason));
    });
    return () => controller.abort();
  }, [archiveOpen, signedIn]);

  async function run(work: () => Promise<unknown>) {
    if (busy) return;
    setBusy(true);
    setError('');
    try { await work(); }
    catch (reason) {
      setError(copy(reason));
      if (id) void getWorldCup(id).then(setCup).catch(() => {});
    } finally { setBusy(false); }
  }

  const move = (action: Omit<Extract<CupAction, { battleId: string }>, 'revision'> |
    Omit<Extract<CupAction, { replacementId: string }>, 'revision'> | { action: 'start' | 'undo' | 'restart' | 'reshuffle' }) => {
    if (!cup) return;
    void run(async () => { setCup(await changeWorldCup(cup.id, { ...action, revision: cup.revision })); setReplacing(null); });
  };

  function create(event: FormEvent) {
    event.preventDefault();
    void run(async () => router.push((await makeQuickCup(options)).path));
  }

  const battle = cup?.current;
  const archiveLast = archive.at(-1);
  const pendingAi = active.filter(entry => entry.mode === 'ai' && entry.status === 'ready');
  const ongoing = active.filter(entry => entry.status === 'playing');
  const ready = active.filter(entry => entry.mode === 'quick' && entry.status === 'ready');
  const list = (entries: CupSummary[], label: string) => entries.length > 0 && <section className="cup-list">
    <h2>{label}</h2>{entries.map(entry => <Link key={entry.id} className="cup-row" href={entry.path}>
      <strong>{entry.name}</strong><span>{entry.participantCount} songs · {entry.status === 'playing' ? `${entry.votes} / ${entry.totalBattles} votes` : `${entry.rounds} rounds`}</span>
    </Link>)}</section>;

  return <section className="cup-page">
    <header className="cup-header">
      <Trophy className="cup-hero-trophy" aria-hidden="true" />
      <div>
        {id && <Link className="cup-back" href={paths.worldCup}><ArrowLeft size={15} /> Music World Cup</Link>}
        <h1>{cup?.name ?? 'Music World Cup'}</h1>
        {cup?.description && <p>{cup.description}</p>}
        {!id && <p>Two songs at a time. Pick the one you’d keep.</p>}
      </div>
      {signedIn && !id && <button aria-pressed={archiveOpen} className="cup-secondary" onClick={() => setArchiveOpen(value => !value)}><Archive size={16} /> Archive</button>}
    </header>
    {error && (!replacing || cup?.status !== 'ready') && <p className="cup-message" role="alert">{error}</p>}
    {!signedIn ? <button className="cup-primary" onClick={onSignIn}>Sign in to play</button> :
      id ? !cup ? (initial && <p role="status">Opening your Cup…</p>) : <>
        {cup.status === 'ready' && <section className="cup-list">
          <div className="cup-toolbar"><h2>{cup.participantCount} songs · {cup.rounds} rounds</h2>
            <button className="cup-primary" disabled={busy} onClick={() => move({ action: 'start' })}>Start Round 1</button>
            {cup.mode === 'quick' && <button className="cup-secondary" disabled={busy} onClick={() => move({ action: 'reshuffle' })}>Reshuffle</button>}
          </div>
          <div className="cup-entrants">{cup.songs.map(song => <div className="cup-row" key={song.id}>
            <Cover song={song} /><div><strong>{song.title}</strong><span>{song.artist}</span></div>
            {cup.mode === 'quick' && <button className="cup-secondary" aria-label={`Replace ${song.title}`} disabled={busy}
              onClick={() => { setReplacing(song); setMatches(null); setQuery(''); setError(''); }}>Replace</button>}
          </div>)}</div>
          {replacing && <BlendSheet title={`Replace ${replacing.title}`} onClose={() => {
            if (!busy) { setReplacing(null); setError(''); }
          }}>
            {() => <div className="cup-replace">
              <form className="cup-toolbar" onSubmit={event => {
                event.preventDefault();
                if (!query.trim()) return;
                const entries = new Set(cup.songs.map(cupSongKey));
                const ids = new Set(cup.songs.map(cupCatalogId));
                setMatches(null);
                void run(async () => setMatches((await searchSongs(query.trim())).results.filter(song =>
                  !ids.has(cupCatalogId(song)) && !entries.has(cupSongKey(song)))));
              }}>
                <label>Find a different song<input type="search" value={query} onChange={event => {
                  setQuery(event.target.value);
                  setMatches(null);
                }} disabled={busy} required /></label>
                <button className="cup-primary" disabled={busy || !query.trim()}>Search</button>
                <button type="button" className="cup-secondary" disabled={busy} onClick={() => {
                  setReplacing(null); setError('');
                }}>Cancel</button>
              </form>
              {error && <p className="cup-message" role="alert">{error}</p>}
              {busy && !matches && <p role="status">Searching the catalog…</p>}
              {matches?.length === 0 && <p role="status">No new songs found. Try another title or artist.</p>}
              {matches?.slice(0, 8).map(song => <button key={cupCatalogId(song)} className="cup-row" disabled={busy} onClick={() =>
                move({ action: 'replace', songId: replacing.id, replacementId: cupCatalogId(song) })}>
                <Cover song={song} /><div><strong>{song.title}</strong><span>{song.artist}</span></div>
              </button>)}
            </div>}
          </BlendSheet>}
        </section>}
        {cup.status === 'playing' && battle && <section aria-label="Current battle">
          <div className="cup-progress"><div><strong>{battle.roundName}</strong><span>Battle {battle.number} of {battle.count}</span></div>
            <progress aria-label="Cup progress" value={cup.votes.length} max={cup.totalBattles} /></div>
          <div className="cup-arena">{battle.songs.map(song => <article className="cup-fighter" key={song.id}>
            <Cover song={song} /><h2>{song.title}</h2><p>{song.artist}</p>
            <div className="cup-actions">
              <button className="cup-secondary" onClick={() => onPlay(toSong(song))} aria-label={`${playingId === song.id ? 'Pause' : 'Play'} ${song.title}`}><Play size={16} />{playingId === song.id ? 'Pause' : 'Listen'}</button>
              <button className="cup-primary" disabled={busy} onClick={() => move({ action: 'vote', battleId: battle.id, winnerId: song.id })}
                aria-label={`Pick ${song.title}`}>Pick this song</button>
            </div>
          </article>)}</div>
        </section>}
        {cup.status === 'complete' && <section className="cup-results">
          <h2>Top three</h2><ol className="cup-podium">{cup.podium.map((song, index) => <li key={song.id}>
            <Cover song={song} /><div><span>{['Champion', 'Runner-up', 'Third place'][index]}</span><strong>{song.title}</strong><p>{song.artist}</p></div>
          </li>)}</ol>
          <h3>Save to a playlist</h3><div className="cup-toolbar">{([4, 8, 'all'] as const).map(size =>
            <button key={size} className="cup-secondary" disabled={busy} onClick={() => void run(async () => onPlaylist((await exportWorldCup(cup.id, size)).playlistId))}>
              {size === 'all' ? 'All songs' : `Top ${size}`}
            </button>)}</div>
        </section>}
        {cup.status !== 'ready' && <div className="cup-toolbar cup-footer">
          {cup.status === 'playing' && <button className="cup-secondary" aria-pressed={bracket} onClick={() => setBracket(value => !value)}><GitBranch size={16} /> Bracket</button>}
          {cup.votes.length > 0 && <button className="cup-secondary" disabled={busy} onClick={() => move({ action: 'undo' })}><Undo2 size={16} /> Undo vote</button>}
          <button className="cup-secondary" disabled={busy} onClick={() => { if (window.confirm('Restart this Cup and clear its votes?')) move({ action: 'restart' }); }}>Restart Cup</button>
        </div>}
        {bracket && cup.status === 'playing' && <section className="cup-list"><h2>Bracket</h2>
          {cup.battles.map(item => <div className="cup-row" key={item.id}><span>{item.roundName} · {item.number}</span>
            <strong>{item.songs.map(song => song.id === item.winnerId ? `${song.title} ✓` : song.title).join(' vs ')}</strong></div>)}
        </section>}
      </> : archiveOpen ? <>
        {list(archive, 'Completed Cups')}
        {archive.length === 0 && <p>No completed Cups yet.</p>}
        {archiveLast && archive.length % 25 === 0 && <button className="cup-secondary" disabled={busy} onClick={() => void run(async () => {
          const next = await listWorldCups(true, archiveLast.updatedAt);
          if (next.length) setArchive([...archive, ...next]); else setError('You’re at the end of the archive.');
        })}>Load older Cups</button>}
      </> : <>
        <button className="cup-primary" aria-expanded={creating} onClick={() => setCreating(value => !value)}>Create Quick Cup</button>
        {creating && <form className="cup-form" onSubmit={create}>
          <label>Song pool<select value={options.pool} onChange={event => setOptions({ ...options, pool: event.target.value as QuickCupInput['pool'] })}>
            {CUP_POOLS.map(([value, title]) => <option key={value} value={value}>{title}</option>)}
          </select></label>
          <label>Songs<select value={options.size} onChange={event => setOptions({ ...options, size: Number(event.target.value) as QuickCupInput['size'] })}>
            {WORLD_CUP_SIZES.map(size => <option key={size}>{size}</option>)}
          </select></label>
          {options.pool === 'playlist' && <label>Playlist<select required value={options.playlistId ?? ''} onChange={event => setOptions({ ...options, playlistId: event.target.value })}>
            <option value="">Choose a playlist</option>{playlists.map(playlist => <option key={playlist.id} value={playlist.id}>{playlist.name}</option>)}
          </select></label>}
          <label>Artist<input value={options.artist ?? ''} maxLength={100} onChange={event => setOptions({ ...options, artist: event.target.value })} /></label>
          <label>Language<input value={options.language ?? ''} maxLength={40} onChange={event => setOptions({ ...options, language: event.target.value })} /></label>
          <label>Music source<select value={options.source ?? ''} onChange={event => setOptions({ ...options, source: (event.target.value || undefined) as QuickCupInput['source'] })}>
            <option value="">Any source</option><option>Saavn</option><option>Gaana</option>
          </select></label>
          <button className="cup-primary" disabled={busy}>{busy ? 'Picking songs…' : 'Preview songs'}</button>
        </form>}
        {list(ongoing, 'Continue here')}{list(pendingAi, 'AI Cups ready to play')}{list(ready, 'Quick Cups ready to play')}
      </>}
  </section>;
}
