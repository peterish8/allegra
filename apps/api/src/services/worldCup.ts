import { createHash, randomUUID } from 'node:crypto';
import type { CatalogService } from '../catalog/catalog.js';
import type { ConvexGateway } from '../db/convexGateway.js';
import { NotFoundError } from '../lib/errors.js';
import { songIdentity } from '../lib/normalize.js';
import { songRef } from '../shared/songRef.js';
import { applyCupCommand, cupBracket, cupPreference, cupSongKey, shuffleCupSongs, WORLD_CUP_SIZES,
  type CupCommand, type CupSong, type CupTransition, type QuickCupInput, type WorldCup } from '../shared/worldCup.js';
import type { UnifiedSong } from '../types.js';
import type { LibraryStore } from '../user/library.js';
import { isPersonalised, type UserData } from '../user/store.js';
import { userLanguages } from './recommendationContext.js';

export class WorldCupError extends Error {
  public constructor(message: string, public readonly status = 400) { super(message); }
}

function snapshot(song: UnifiedSong): CupSong {
  const id = song.source === 'Gaana' && !song.id.startsWith('gaana:') ? `gaana:${song.id}` : song.id;
  return { id, title: song.title.slice(0, 300), artist: song.artist.slice(0, 300), artwork: song.artwork.slice(0, 2048),
    duration: song.duration, source: song.source, ...(song.language ? { language: song.language.slice(0, 40) } : {}) };
}

export function worldCupView(cup: WorldCup) {
  return { ...cup, ...cupBracket(cup), participantCount: cup.songs.length, path: `/world-cup/${cup.id}` };
}

export function worldCupSummary(cup: WorldCup) {
  const { id, name, description, mode, status, updatedAt, participantCount, path, current, rounds, totalBattles } = worldCupView(cup);
  return { id, name, description, mode, status, updatedAt, participantCount, path, rounds, totalBattles,
    votes: cup.votes.length, currentRound: current?.roundName ?? null };
}

function seededRandom(seed: string) {
  let state = createHash('sha256').update(seed).digest().readUInt32LE() || 1;
  return () => {
    state ^= state << 13;
    state ^= state >>> 17;
    state ^= state << 5;
    return (state >>> 0) / 2 ** 32;
  };
}

export class WorldCupService {
  private readonly memory = new Map<string, Map<string, WorldCup>>();

  public constructor(private readonly catalog: Pick<CatalogService, 'search' | 'getSongs'>,
    private readonly library: () => LibraryStore, private readonly convex?: ConvexGateway) {}

  public async list(userId: string, archived = false, before?: number): Promise<WorldCup[]> {
    if (this.convex) return await this.convex.query('worldCup:list', { userId, archived, ...(before ? { before } : {}) }) as WorldCup[];
    return [...(this.memory.get(userId)?.values() ?? [])].filter(cup => (cup.status === 'complete') === archived && cup.updatedAt < (before ?? Infinity))
      .sort((left, right) => right.updatedAt - left.updatedAt).slice(0, 25);
  }

  public async get(userId: string, id: string): Promise<WorldCup> {
    const cup = this.convex ? await this.convex.query('worldCup:get', { userId, id }) as WorldCup | null : this.memory.get(userId)?.get(id);
    if (!cup) throw new NotFoundError();
    return cup;
  }

  public async createCurated(userId: string, input: { name: string; description: string; songIds: string[]; matchupMode: 'random' | 'ordered'; seed?: string | undefined; roundNames?: string[] | undefined }) {
    if (!WORLD_CUP_SIZES.some(size => size === input.songIds.length) || new Set(input.songIds).size !== input.songIds.length)
      throw new WorldCupError('Choose 8, 16, 32 or 64 unique songs.');
    if (input.roundNames && input.roundNames.length !== Math.log2(input.songIds.length)) {
      throw new WorldCupError('Give each knockout round one name, starting with the opening round.');
    }
    const resolved = await this.catalog.getSongs(input.songIds);
    if (resolved.length !== input.songIds.length || new Set(resolved.map(songIdentity)).size !== resolved.length) {
      throw new WorldCupError('Some songs are unavailable or appear more than once.');
    }
    const songs = resolved.map(snapshot);
    return this.create(userId, { name: input.name, description: input.description, mode: 'ai',
      ...(input.roundNames ? { roundNames: input.roundNames } : {}),
      songs: input.matchupMode === 'ordered' ? songs : shuffleCupSongs(songs, input.seed === undefined ? Math.random : seededRandom(input.seed)) });
  }

  public async createQuick(user: UserData, input: QuickCupInput): Promise<WorldCup> {
    const weights = new Map<string, number>();
    const add = (ids: readonly string[], weight: number) => ids.forEach((id, index) =>
      weights.set(id.replace(/^saavn:/, ''), (weights.get(id.replace(/^saavn:/, '')) ?? 0) + weight / (1 + index / 30)));
    const history = user.recentlyPlayed.map(song => song.songRef ?? song.songId);
    const personal = input.pool === 'surprise' || input.pool === 'library';
    if (personal || input.pool === 'liked') add(user.likedSongIds, 3);
    if (personal || input.pool === 'history') add(history, 2);
    if (personal) add(user.libraries.flatMap(playlist => playlist.songIds), 1);
    if (input.pool === 'playlist') {
      const playlist = user.libraries.find(candidate => candidate.id === input.playlistId);
      if (!playlist) throw new WorldCupError('Choose a playlist from your library.');
      add(playlist.songIds, 2);
    }
    const language = input.language?.trim().toLowerCase();
    const artist = input.artist?.trim().toLowerCase();
    const preferred = [...new Set([...(userLanguages(user)), ...(user.taste?.languages.map(row => row.name) ?? [])])].slice(0, 3);
    const artistNames = user.taste?.artists.slice(0, 4).map(row => row.name) ?? [];
    let queries: string[] = [];
    if (input.pool === 'artists') queries = artistNames;
    if (input.pool === 'languages') queries = preferred.map(name => `${name} hits`);
    if (input.pool === 'surprise') queries = [...artistNames.slice(0, 2), ...preferred.slice(0, 2).map(name => `${name} hits`)];
    if (input.pool === 'surprise' && !queries.length) queries = ['popular music', 'Tamil hits', 'Hindi hits', 'English hits'];
    if (queries.length && (artist || language)) queries = artist ? [artist] : [`${language} hits`];
    const ids = [...weights].sort((a, b) => (b[1] - a[1])).slice(0, 128).map(([id]) => id);
    const [saved, ...found] = await Promise.all([this.catalog.getSongs(ids),
      ...queries.map(query => this.catalog.search(query, 30, 0).then(result => result.results).catch((): UnifiedSong[] => []))]);
    const candidates = [...saved, ...found.flat()].filter(song => (!input.source || song.source === input.source)
      && (!artist || song.artist.toLowerCase().includes(artist)) && (!language || song.language?.toLowerCase() === language));
    const ranked = candidates.map(song => {
      const item = snapshot(song);
      return { item, key: songIdentity(song), score: (weights.get(item.id) ?? 0) + Math.random() * 4 };
    }).sort((a, b) => b.score - a.score);
    const songs: CupSong[] = [];
    const artists = new Map<string, number>();
    const seen = new Set<string>();
    const labels = new Set<string>();
    const artistCap = artist || input.pool === 'playlist' ? input.size : Math.ceil(input.size / 3);
    for (const { item, key } of ranked) {
      const titleKey = cupSongKey(item);
      const artistKey = item.artist.split(',')[0]?.trim().toLowerCase() ?? '';
      if (seen.has(key) || labels.has(titleKey) || (artists.get(artistKey) ?? 0) >= artistCap) continue;
      songs.push(item);
      seen.add(key);
      labels.add(titleKey);
      artists.set(artistKey, (artists.get(artistKey) ?? 0) + 1);
      if (songs.length === input.size) break;
    }
    if (songs.length < input.size) throw new WorldCupError(`Only ${songs.length} distinct songs matched. Try a smaller Cup or change your filters.`);
    return this.create(user.userId, { name: artist ? `${input.artist} Cup` : language ? `${input.language} Cup` : 'Quick Cup',
      description: '', mode: 'quick', songs: shuffleCupSongs(songs, Math.random) });
  }

  private async create(userId: string, draft: Pick<WorldCup, 'name' | 'description' | 'mode' | 'songs' | 'roundNames'>): Promise<WorldCup> {
    const cup: WorldCup = { ...draft, id: randomUUID(), status: 'ready', votes: [], revision: 0, updatedAt: Date.now() };
    if (this.convex) {
      const stored = await this.convex.mutation('worldCup:create', { userId, cup }) as WorldCup | null;
      if (!stored) throw new NotFoundError();
      return stored;
    }
    const owned = this.memory.get(userId) ?? new Map<string, WorldCup>();
    owned.set(cup.id, cup);
    this.memory.set(userId, owned);
    return cup;
  }

  public async change(userId: string, id: string, command: CupCommand): Promise<WorldCup> {
    let result: CupTransition | null;
    if (this.convex) result = await this.convex.mutation('worldCup:change', { userId, id, command }) as CupTransition | null;
    else {
      const owned = this.memory.get(userId);
      const existing = owned?.get(id);
      result = existing ? applyCupCommand(existing, command, Date.now(), Math.random) : null;
      if (result && 'cup' in result) owned?.set(id, result.cup);
    }
    if (!result) throw new NotFoundError();
    if ('error' in result) throw new WorldCupError(result.error, 409);
    return result.cup;
  }

  public async replace(userId: string, id: string, revision: number, songId: string, replacementId: string) {
    await this.get(userId, id);
    const [song] = await this.catalog.getSongs([replacementId]);
    if (!song) throw new WorldCupError('That replacement song is unavailable.');
    return this.change(userId, id, { action: 'replace', revision, songId, song: snapshot(song) });
  }

  public async preference(user: UserData) {
    if (!isPersonalised(user)) return cupPreference([]);
    const [active, archive] = await Promise.all([this.list(user.userId), this.list(user.userId, true)]);
    return cupPreference([...active, ...archive]);
  }

  public async export(userId: string, id: string, size: 4 | 8 | 'all') {
    const cup = await this.get(userId, id);
    if (cup.status !== 'complete') throw new WorldCupError('Finish the Cup before making a playlist.');
    const { podium, battles } = cupBracket(cup);
    const losers = battles.slice().reverse().flatMap(battle => battle.songs.filter(song => song.id !== battle.winnerId));
    const ranked = [...new Map([...podium, ...losers].map(song => [song.id, song])).values()];
    const songs = size === 'all' ? ranked : ranked.slice(0, size);
    const playlistId = createHash('sha256').update(`${id}:${size}`).digest('hex').slice(0, 32);
    const name = `${cup.name} · ${size === 'all' ? 'All songs' : `Top ${size}`}`.slice(0, 100);
    const at = Date.now();
    await this.library().apply(userId, [{ op: 'playlist_upsert', playlistId, name, isPublic: false, at },
      ...songs.flatMap(song => {
        const ref = songRef(song.source, song.id.replace(/^gaana:/, ''));
        return ref ? [{ op: 'playlist_add' as const, playlistId, ref, song: {
          ref, title: song.title, artist: song.artist, artwork: song.artwork, duration: song.duration }, at }] : [];
      })]);
    return { playlistId, name };
  }
}
