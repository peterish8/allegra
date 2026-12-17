// GENERATED from packages/shared/worldCup.ts by `npm run sync:shared`. Do not edit here.
import { identityKey } from './identity.js';

export const WORLD_CUP_SIZES = [8, 16, 32, 64] as const;
export type WorldCupSize = (typeof WORLD_CUP_SIZES)[number];
export type CupStatus = 'ready' | 'playing' | 'complete';

export interface QuickCupInput {
  size: WorldCupSize;
  pool: 'surprise' | 'library' | 'liked' | 'history' | 'artists' | 'languages' | 'playlist';
  playlistId?: string | undefined;
  artist?: string | undefined;
  language?: string | undefined;
  source?: 'Saavn' | 'Gaana' | undefined;
}

export const CUP_POOLS = [
  ['surprise', 'Surprise me'], ['library', 'My library'], ['liked', 'Liked songs'], ['history', 'Listening history'],
  ['artists', 'Top artists'], ['languages', 'Preferred languages'], ['playlist', 'A playlist']
] as const satisfies readonly (readonly [QuickCupInput['pool'], string])[];

export interface CupSong {
  id: string;
  title: string;
  artist: string;
  artwork: string;
  duration: number;
  source: 'Saavn' | 'Gaana';
  language?: string;
}

export interface CupVote { battleId: string; winnerId: string; revision: number }

export interface WorldCup {
  id: string;
  name: string;
  description: string;
  mode: 'quick' | 'ai';
  status: CupStatus;
  songs: CupSong[];
  roundNames?: string[];
  votes: CupVote[];
  revision: number;
  updatedAt: number;
}

export interface CupBattle {
  id: string;
  roundId: string;
  roundName: string;
  number: number;
  count: number;
  songs: [CupSong, CupSong];
  winnerId?: string;
}

export type CupCommand =
  | { action: 'start' | 'undo' | 'restart' | 'reshuffle'; revision: number }
  | { action: 'replace'; revision: number; songId: string; song: CupSong }
  | { action: 'vote'; revision: number; battleId: string; winnerId: string };

export type CupTransition = { cup: WorldCup } | { error: string };
export type CupAction = Exclude<CupCommand, { action: 'replace' }> | { action: 'replace'; revision: number; songId: string; replacementId: string };
export type CupView = WorldCup & ReturnType<typeof cupBracket> & { participantCount: number; path: string };
export type CupSummary = Pick<WorldCup, 'id' | 'name' | 'description' | 'mode' | 'status' | 'updatedAt'> &
  Pick<CupView, 'participantCount' | 'path' | 'rounds' | 'totalBattles'> & { votes: number; currentRound: string | null };

const ROUND_NAMES: Record<number, string> = { 8: 'Quarter-finals', 4: 'Semi-finals', 2: 'Final' };

export function cupBracket(cup: WorldCup) {
  const battles: CupBattle[] = [];
  let entrants = cup.songs;
  const semiFinalLosers: CupSong[] = [];
  let third: CupSong | undefined;
  let runnerUp: CupSong | undefined;
  function match(songs: [CupSong, CupSong], round: string, roundName: string, number: number, count: number) {
    const roundId = `${cup.id}:${round}`;
    const id = `${roundId}:${number}`;
    const winnerId = cup.votes[battles.length]?.winnerId;
    const winner = songs.find(song => song.id === winnerId);
    battles.push({ id, roundId, roundName, number, count, songs, ...(winner ? { winnerId: winner.id } : {}) });
    return winner;
  }
  while (entrants.length >= 2) {
    if (entrants.length === 2) {
      const [left, right] = semiFinalLosers;
      if (left && right) {
        third = match([left, right], 'third', 'Third-place battle', 1, 1);
        if (!third) break;
      }
    }
    const winners: CupSong[] = [];
    for (let index = 0; index < entrants.length; index += 2) {
      const songs: [CupSong, CupSong] = [entrants[index]!, entrants[index + 1]!];
      const roundIndex = Math.log2(cup.songs.length / entrants.length);
      const name = cup.roundNames?.[roundIndex] ?? ROUND_NAMES[entrants.length] ?? `Round of ${entrants.length}`;
      const winner = match(songs, String(entrants.length), name,
        index / 2 + 1, entrants.length / 2);
      if (!winner) continue;
      const loser = songs.find(song => song.id !== winner.id)!;
      if (entrants.length === 4) semiFinalLosers.push(loser);
      if (entrants.length === 2) runnerUp = loser;
      winners.push(winner);
    }
    if (winners.length !== entrants.length / 2) break;
    entrants = winners;
  }
  const current = battles.find(battle => !battle.winnerId) ?? null;
  return {
    battles, current, rounds: Math.log2(cup.songs.length), totalBattles: cup.songs.length,
    podium: runnerUp && third && entrants[0] ? [entrants[0], runnerUp, third] : [],
  };
}

export function cupSongKey(song: CupSong): string {
  return identityKey(song.title, song.artist);
}

/** The catalog API routes only Gaana IDs with a provider prefix. */
export function cupCatalogId(song: Pick<CupSong, 'id' | 'source'>): string {
  return song.source === 'Gaana' && !song.id.startsWith('gaana:') ? 'gaana:' + song.id : song.id;
}

export function shuffleCupSongs(songs: CupSong[], random: () => number): CupSong[] {
  const shuffled = songs.slice();
  for (let i = shuffled.length - 1; i > 0; i--) {
    const j = Math.floor(random() * (i + 1));
    [shuffled[i], shuffled[j]] = [shuffled[j]!, shuffled[i]!];
  }
  return shuffled;
}

export function applyCupCommand(cup: WorldCup, command: CupCommand, now: number, random: () => number): CupTransition {
  if (command.action === 'vote' && cup.votes.some(vote =>
    vote.revision === command.revision && vote.battleId === command.battleId && vote.winnerId === command.winnerId)) return { cup };
  if (cup.revision !== command.revision) return { error: 'This Cup changed. Refresh to see the current battle.' };
  const next = { ...cup, revision: cup.revision + 1, updatedAt: now };
  switch (command.action) {
    case 'start':
      if (cup.status === 'ready') return { cup: { ...next, status: 'playing' } };
      break;
    case 'restart':
      return { cup: { ...next, status: 'ready', votes: [] } };
    case 'undo':
      if (cup.votes.length) return { cup: { ...next, status: 'playing', votes: cup.votes.slice(0, -1) } };
      break;
    case 'reshuffle':
      if (cup.mode === 'quick' && cup.status === 'ready') return { cup: { ...next, songs: shuffleCupSongs(cup.songs, random) } };
      break;
    case 'replace':
      if (cup.mode === 'quick' && cup.status === 'ready' && cup.songs.some(song => song.id === command.songId)
        && !cup.songs.some(song => song.id === command.song.id || cupSongKey(song) === cupSongKey(command.song))) {
        return { cup: { ...next, songs: cup.songs.map(song => song.id === command.songId ? command.song : song) } };
      }
      break;
    case 'vote': {
      const battle = cupBracket(cup).current;
      if (cup.status === 'playing' && battle?.id === command.battleId && battle.songs.some(song => song.id === command.winnerId)) {
        const votes = [...cup.votes, { battleId: battle.id, winnerId: command.winnerId, revision: command.revision }];
        return { cup: { ...next, votes, status: votes.length === cup.songs.length ? 'complete' : 'playing' } };
      }
      break;
    }
  }
  return { error: 'That action is unavailable for this Cup.' };
}

export function cupPreference(cups: readonly WorldCup[]) {
  const artists = new Map<string, { name: string; weight: number }>();
  const languages = new Map<string, { name: string; weight: number }>();
  const songs = new Map<string, { song: CupSong; weight: number }>();
  function score(target: typeof artists, name: string | undefined) {
    return target.get(name?.trim().toLowerCase() ?? '')?.weight ?? 0;
  }
  function add(target: typeof artists, name: string | undefined, weight: number) {
    if (!name?.trim()) return;
    const key = name.trim().toLowerCase();
    target.set(key, { name: name.trim(), weight: (target.get(key)?.weight ?? 0) + weight });
  }
  let comparisons = 0;
  // Online pairwise logistic ranking. A surprising win changes the estimate more than
  // an expected one. A shared feature cannot explain the listener's decision.
  for (const cup of [...cups].sort((a, b) => a.updatedAt - b.updatedAt)) {
    for (const battle of cupBracket(cup).battles) {
      const winner = battle.songs.find(song => song.id === battle.winnerId);
      if (!winner) continue;
      comparisons++;
      const other = battle.songs.find(song => song.id !== winner.id)!;
      const left = (songs.get(winner.id)?.weight ?? 0) + score(artists, winner.artist) + score(languages, winner.language);
      const right = (songs.get(other.id)?.weight ?? 0) + score(artists, other.artist) + score(languages, other.language);
      const step = 1 / ((1 + Math.exp(left - right)) * Math.log2(cup.songs.length));
      songs.set(winner.id, { song: winner, weight: (songs.get(winner.id)?.weight ?? 0) + step });
      songs.set(other.id, { song: other, weight: (songs.get(other.id)?.weight ?? 0) - step });
      if (winner.artist.toLowerCase() !== other.artist.toLowerCase()) {
        add(artists, winner.artist, step);
        add(artists, other.artist, -step);
      }
      if (winner.language && other.language && winner.language.toLowerCase() !== other.language.toLowerCase()) {
        add(languages, winner.language, step);
        add(languages, other.language, -step);
      }
    }
  }
  const rank = <T extends { weight: number }>(values: Iterable<T>) => [...values]
    .filter(item => item.weight > 0).sort((a, b) => b.weight - a.weight).slice(0, 8);
  return { comparisons, artists: rank(artists.values()), languages: rank(languages.values()), songs: rank(songs.values()) };
}
