import { ProviderUnavailableError, NotFoundError, TimeoutError } from '../lib/errors.js';
import { cacheKey, type CacheStore } from '../lib/cache.js';
import { CircuitBreaker } from '../lib/circuitBreaker.js';
import { isDerivative, queryWantsDerivative } from '../lib/derivative.js';
import { collapseRecordings, isCompilationAlbum, isOwnReleaseOf, normalizeAlbumDetail, releaseYear, normalizeAlbumSummary, normalizeSong, songIdentity } from '../lib/normalize.js';
import { scoreCandidate } from '../services/importMatch.js';
import { creditedArtists } from '../shared/identity.js';
import type { GaanaProvider } from '../providers/gaana.js';
import type { ItunesProvider, StoreRelease } from '../providers/itunes.js';
import type { CanonicalRelease, ReleaseAuthority } from '../providers/musicbrainz.js';
import type { ProviderResult, SaavnAsset, SaavnProvider, SaavnSong } from '../providers/saavn.js';
import { decodeHtml, repairMojibake } from '../lib/decodeHtml.js';
import { inLanguages, languagesKey } from '../lib/languages.js';
import type { AlbumDetail, AlbumSummary, ArtistProfile, ArtistSummary, HomePayload, UnifiedSong } from '../types.js';
import { parseSongRef } from '../shared/songRef.js';
import { withOfficialCover } from './officialCover.js';

export interface CatalogSearch {
  readonly results: UnifiedSong[];
  readonly source: 'Saavn' | 'Gaana';
}

export interface CatalogOptions {
  readonly saavn: SaavnProvider;
  readonly gaana: GaanaProvider;
  readonly cache: CacheStore;
  /** Names the record a song was released on. Unset leaves the provider's album and cover alone. */
  readonly releaseAuthority?: ReleaseAuthority;
  /** The record store whose covers replace the provider's. Unset leaves only the authority. */
  readonly store?: Pick<ItunesProvider, 'releases'>;
  /** How long a search waits for the release authority. Default `RELEASE_WAIT_MS`. */
  readonly releaseWaitMs?: number;
}

export interface SearchOptions {
  readonly source?: 'Saavn' | 'Gaana';
  /**
   * Correct the top row's album and cover against the release authority. On by
   * default; off for internal searches (shelves, recommendations) that run several
   * queries at once and must not queue up behind a rate limit.
   */
  readonly enrich?: boolean;
}

/** A corrected album name and cover are worth a month; a miss is re-asked tomorrow. */
const RELEASE_TTL_SECONDS = 2_592_000;
const RELEASE_MISS_TTL_SECONDS = 86_400;
/**
 * A search shows its results after this even if the authority has not answered: a cover fixed on
 * the next search beats a search that hangs (MusicBrainz' own timeout is 6 s).
 */
const RELEASE_WAIT_MS = 1_200;
/** What a store sells changes slowly; a new single should still show within the day. */
const STORE_TTL_SECONDS = 43_200;
const LATE = Symbol('late');

/** The answer, or `LATE` once `ms` have passed. The work itself goes on. */
async function within<T>(work: Promise<T>, ms: number): Promise<T | typeof LATE> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const late = new Promise<typeof LATE>((resolve) => { timer = setTimeout(() => resolve(LATE), ms); });
  try {
    return await Promise.race([work, late]);
  } finally {
    clearTimeout(timer);
  }
}
/** A typeahead answer later than this is worse than none: the listener has typed on. */
const SUGGEST_TIMEOUT_MS = 4_000;
/** How far down a shelf's search a row is checked for its own release: enough to fill 10 after drops. */
const SHELF_SCAN = 16;
const OWN_RELEASE_CONCURRENCY = 4;
/** Songs per `/songs?ids=` request: a few round trips for a long list, short enough for one URL. */
const SONG_BATCH = 20;

/** Where a song id (plain, or a `saavn:` / `gaana:` ref) is looked up, and its cache key. */
function songLookup(id: string): { readonly source: 'Saavn' | 'Gaana'; readonly providerId: string; readonly key: string } {
  const ref = parseSongRef(id);
  const source = ref?.source === 'gaana' ? 'Gaana' : 'Saavn';
  const providerId = ref?.id ?? id;
  return { source, providerId, key: cacheKey('song', 'v2', source, providerId) };
}
/** Not the song as released: a stitched set ("Romantic Mashup", a non-stop medley) or a vocals-only cut. */
const MEDLEY = /\b(mash-?up|medley|non-?stop|vocals?\s+only|a\s*cappella|acapella)\b/iu;

/**
 * Originals first, edits after, each side keeping the provider's own order.
 *
 * Left alone when the query asked for an edit: someone typing "another love slowed"
 * wants the slowed one at the top, not buried under the record.
 */
function originalsFirst(songs: readonly UnifiedSong[], query: string): UnifiedSong[] {
  if (queryWantsDerivative(query)) return [...songs];
  const originals: UnifiedSong[] = [];
  const edits: UnifiedSong[] = [];
  for (const song of songs) {
    (isDerivative(song) ? edits : originals).push(song);
  }
  return [...originals, ...edits];
}

export class CatalogService {
  private readonly saavn: SaavnProvider;
  private readonly gaana: GaanaProvider;
  private readonly cache: CacheStore;
  private readonly releaseAuthority: ReleaseAuthority | undefined;
  private readonly releaseWaitMs: number;
  private readonly saavnBreaker = new CircuitBreaker();
  private readonly gaanaBreaker = new CircuitBreaker();
  private readonly store: Pick<ItunesProvider, 'releases'> | undefined;
  /** The store refuses an address that asks too often; asking on would only keep it refusing. */
  private readonly storeBreaker = new CircuitBreaker(2);

  public constructor(options: CatalogOptions) {
    this.store = options.store;
    this.saavn = options.saavn;
    this.gaana = options.gaana;
    this.cache = options.cache;
    this.releaseAuthority = options.releaseAuthority;
    this.releaseWaitMs = options.releaseWaitMs ?? RELEASE_WAIT_MS;
  }

  public async search(query: string, limit: number, page: number, options: SearchOptions = {}): Promise<CatalogSearch> {
    // v4: edits rank below originals, and the top row's album and cover are corrected
    // against the release authority when the provider only has it on a playlist.
    // v6: the provider's relevance order is kept instead of re-sorting by play count.
    // v7: songs carry `albumId` (2026-10-11).
    // v8: the top result is always checked against the release authority: a provider album
    // name can look right while its cover is still a playlist or fan-uploaded thumbnail.
    // v9: a row on the release the song names (its film, its single) is elected over any play
    // count, and "… Classics" and decade sets count as compilations.
    // v11: every row takes the cover of the record it was released on (`officialCover.ts`).
    const key = cacheKey('search', 'v11', query, String(limit), String(page), options.source ?? 'any', options.enrich === false ? 'lean' : 'enriched');
    const cached = await this.cache.get<CatalogSearch>(key);
    if (cached) {
      return cached;
    }

    // Asked beside the provider, not after it: the two take about as long as each other.
    const releases = options.enrich === false ? undefined : this.storeReleases(query);

    // Over-fetch so collapse still fills `limit` when the provider repeats releases.
    const fetchLimit = Math.min(Math.max(limit * 3, limit), 50);
    let source: 'Saavn' | 'Gaana' = options.source ?? 'Saavn';
    let raw: SaavnSong[];
    if (source === 'Gaana') {
      const gaana = await this.call(this.gaanaBreaker, () => this.gaana.search(query, fetchLimit, page));
      if (!gaana.ok) throw unavailable(gaana.reason);
      raw = gaana.data;
    } else {
      const saavn = await this.call(this.saavnBreaker, () => this.saavn.search(query, fetchLimit, page));
      if (!saavn.ok) throw unavailable(saavn.reason);
      raw = saavn.data;
      if (!options.source && raw.length === 0) {
        const gaana = await this.tryGaana(query, fetchLimit, page);
        if (gaana) {
          raw = gaana;
          source = 'Gaana';
        }
      }
    }

    const ordered = originalsFirst(collapseRecordings(normalizeMany(raw, source, 'relevance')), query).slice(0, limit);
    const enriched = options.enrich === false ? { results: ordered, settled: true } : await this.withRealCovers(ordered, releases);
    const value = { results: enriched.results, source } satisfies CatalogSearch;
    // A release still on its way is cached by itself when it lands; keeping this answer would
    // serve the provider's cover for an hour, so the next search is built afresh instead.
    if (enriched.settled) await this.cache.set(key, value, 3600);
    return value;
  }

  /**
   * Search as the listener types: the same relevance order as `search`, but lean. No release
   * enrichment, a small page, a short provider deadline, and no Gaana fallback (an empty prefix is
   * normal while typing). Playable rows, so a tap plays at once.
   */
  public async suggest(query: string, limit: number): Promise<CatalogSearch> {
    const normalized = query.normalize('NFKC').toLocaleLowerCase().replace(/\s+/g, ' ').trim();
    const key = cacheKey('suggest', 'v1', normalized, String(limit));
    const cached = await this.cache.get<CatalogSearch>(key);
    if (cached) {
      return cached;
    }
    const saavn = await this.call(this.saavnBreaker, () => this.saavn.search(normalized, Math.min(limit * 2, 20), 0, SUGGEST_TIMEOUT_MS));
    if (!saavn.ok) {
      throw unavailable(saavn.reason);
    }
    const value = {
      results: originalsFirst(collapseRecordings(normalizeMany(saavn.data, 'Saavn', 'relevance')), normalized).slice(0, limit),
      source: 'Saavn'
    } satisfies CatalogSearch;
    await this.cache.set(key, value, 600);
    return value;
  }

  /** What the record store has for these words. Null when it did not answer; undefined without a store. */
  private storeReleases(query: string): Promise<readonly StoreRelease[] | null> | undefined {
    const store = this.store;
    if (!store) return undefined;
    return (async () => {
      const key = cacheKey('store', 'v1', query);
      const cached = await this.cache.get<readonly StoreRelease[]>(key);
      if (cached) return cached;
      if (this.storeBreaker.isOpen) return null;
      const found = await store.releases(query);
      if (!found) {
        this.storeBreaker.failure();
        return null;
      }
      this.storeBreaker.success();
      // Kept by itself, so an answer that came too late for this search is there for the next one.
      await this.cache.set(key, found, STORE_TTL_SECONDS);
      return found;
    })().catch(() => null);
  }

  /**
   * Every row on the record it was released on, by one request to the store for the whole page. The
   * slower release authority is asked only when the store does not know the top row.
   */
  private async withRealCovers(
    results: readonly UnifiedSong[],
    asked: Promise<readonly StoreRelease[] | null> | undefined
  ): Promise<{ readonly results: UnifiedSong[]; readonly settled: boolean }> {
    if (!asked) return this.withCanonicalRelease(results);
    const releases = await within(asked, this.releaseWaitMs);
    if (releases === LATE) return { results: [...results], settled: false };
    if (!releases) return this.withCanonicalRelease(results);
    const found = results.map((song) => withOfficialCover(song, releases));
    const covered = results.map((song, index) => found[index] ?? song);
    return found[0] ? { results: covered, settled: true } : this.withCanonicalRelease(covered);
  }

  /**
   * Put the real record's name and cover on the top row.
   *
   * Only the top row: the authority is rate limited to about one request a second,
   * so this is at most one round trip per uncached query. A plausible-looking
   * provider album is not enough evidence that its image belongs to this release.
   * Any failure returns the provider's own data untouched.
   *
   * A search waits at most `RELEASE_WAIT_MS` for it: every uncached search now asks, and the
   * authority can take seconds. A slower answer still lands in the cache for the next search,
   * and `settled: false` tells the caller not to keep this one for long.
   */
  private async withCanonicalRelease(results: readonly UnifiedSong[]): Promise<{ readonly results: UnifiedSong[]; readonly settled: boolean }> {
    const top = results[0];
    const authority = this.releaseAuthority;
    if (!authority || !top) {
      return { results: [...results], settled: true };
    }

    // v2: a plain Single counts as a release too (an original single is not a compilation).
    const key = cacheKey('release', 'v2', top.title, top.artist);
    // `false` is a remembered miss; `null` means we have never asked.
    let canonical = await this.cache.get<CanonicalRelease | false>(key);
    if (canonical === null) {
      const lookup = (async (): Promise<CanonicalRelease | false> => {
        const found = (await authority.canonical(top.title, top.artist, top.duration)) ?? false;
        await this.cache.set(key, found, found ? RELEASE_TTL_SECONDS : RELEASE_MISS_TTL_SECONDS);
        return found;
      })().catch(() => false as const);
      const answer = await within(lookup, this.releaseWaitMs);
      if (answer === LATE) {
        return { results: [...results], settled: false };
      }
      canonical = answer;
    }
    if (!canonical) {
      return { results: [...results], settled: true };
    }

    // The provider's album id belongs to the provider's album name: drop it with the name.
    const { albumId: _replacedAlbumId, ...rest } = top;
    void _replacedAlbumId;
    return {
      results: [
        {
          ...rest,
          album: canonical.album,
          // Keep the provider's cover when the archive has no front image for the record.
          ...(canonical.coverUrl ? { artwork: canonical.coverUrl } : {})
        },
        ...results.slice(1)
      ],
      settled: true
    };
  }

  public async getSong(id: string): Promise<UnifiedSong> {
    const { source, providerId, key } = songLookup(id);
    const cached = await this.cache.get<UnifiedSong>(key);
    if (cached) {
      return cached;
    }

    const provider = source === 'Gaana' ? this.gaana : this.saavn;
    const breaker = source === 'Gaana' ? this.gaanaBreaker : this.saavnBreaker;
    const result = await this.call(breaker, () => provider.getSong(providerId));
    if (!result.ok) {
      throw result.reason === 'timeout' ? new TimeoutError() : new NotFoundError();
    }
    if (!result.data) {
      throw new NotFoundError();
    }
    const song = normalizeSong(result.data, source);
    if (!song) {
      throw new NotFoundError();
    }
    await this.cache.set(key, song, 21_600);
    return song;
  }

  /**
   * Several songs at once, in the order asked (unknown ids left out). Cached songs come from the cache;
   * the rest of the Saavn ids go to the provider in batches (`/songs?ids=`), one request per batch rather
   * than one per song. Gaana songs, and any a batch did not return, are looked up one by one.
   */
  public async getSongs(ids: string[]): Promise<UnifiedSong[]> {
    const found = new Map<string, UnifiedSong>();
    const lookups = new Map(ids.map((id) => [id, songLookup(id)] as const));
    await Promise.all([...lookups].map(async ([id, { key }]) => {
      const cached = await this.cache.get<UnifiedSong>(key);
      if (cached) found.set(id, cached);
    }));

    // Asked-for ids by Saavn provider id: two spellings of one song ("x", "saavn:x") share a fetch.
    const wanted = new Map<string, string[]>();
    for (const [id, lookup] of lookups) {
      if (found.has(id) || lookup.source !== 'Saavn') continue;
      wanted.set(lookup.providerId, [...(wanted.get(lookup.providerId) ?? []), id]);
    }
    const providerIds = [...wanted.keys()];
    const batches = Array.from({ length: Math.ceil(providerIds.length / SONG_BATCH) }, (_, i) => providerIds.slice(i * SONG_BATCH, (i + 1) * SONG_BATCH));
    await Promise.all(batches.map(async (batch) => {
      try {
        const result = await this.call(this.saavnBreaker, () => this.saavn.getSongsByIds(batch));
        if (!result.ok) return;
        await Promise.all(result.data.map(async (raw) => {
          const song = normalizeSong(raw, 'Saavn');
          const askedAs = song ? wanted.get(String(raw.id)) : undefined;
          if (!song || !askedAs) return;
          for (const id of askedAs) found.set(id, song);
          await this.cache.set(songLookup(String(raw.id)).key, song, 21_600);
        }));
      } catch {
        // The ones this batch missed are looked up one by one below.
      }
    }));

    const missing = [...lookups.keys()].filter((id) => !found.has(id));
    await Promise.all(missing.map(async (id) => {
      try {
        found.set(id, await this.getSong(id));
      } catch {
        // Unknown or unavailable: left out.
      }
    }));
    return ids.map((id) => found.get(id)).filter((song): song is UnifiedSong => song !== undefined);
  }

  /**
   * Songs like this one. With a language setting, only those languages; when that leaves the list
   * short (a Tamil song's suggestions for a Hindi-only listener), it is topped up with popular songs
   * in their languages so Up next never runs dry.
   */
  public async getSuggestions(id: string, limit: number, languages: readonly string[] = []): Promise<UnifiedSong[]> {
    if (languages.length === 0) return this.getRawSuggestions(id, limit);
    let pool: UnifiedSong[] = [];
    try {
      pool = await this.getRawSuggestions(id, Math.min(30, limit * 2));
    } catch {
      pool = [];
    }
    const picked = pool.filter((song) => inLanguages(song, languages));
    if (picked.length < limit) {
      const seen = new Set([id, ...picked.map((song) => songIdentity(song))]);
      for (const language of languages) {
        if (picked.length >= limit) break;
        let results: UnifiedSong[] = [];
        try {
          results = (await this.search(`top ${language} songs`, 20, 0, { enrich: false })).results;
        } catch {
          continue;
        }
        for (const song of results) {
          if (picked.length >= limit) break;
          const identity = songIdentity(song);
          if (song.id === id || seen.has(identity) || !inLanguages(song, languages)) continue;
          seen.add(identity);
          picked.push(song);
        }
      }
    }
    return picked.slice(0, limit);
  }

  private async getRawSuggestions(id: string, limit: number): Promise<UnifiedSong[]> {
    const key = cacheKey('suggestions', 'v4', id, String(limit));
    const cached = await this.cache.get<UnifiedSong[]>(key);
    if (cached) {
      return cached;
    }

    const fetchLimit = Math.min(Math.max(limit * 3, limit), 50);
    const ref = parseSongRef(id);
    const source = ref?.source === 'gaana' ? 'Gaana' : 'Saavn';
    const providerId = ref?.id ?? id;
    const provider = source === 'Gaana' ? this.gaana : this.saavn;
    const breaker = source === 'Gaana' ? this.gaanaBreaker : this.saavnBreaker;
    const result = await this.call(breaker, () => provider.getSuggestions(providerId, fetchLimit));
    if (!result.ok) {
      throw unavailable(result.reason);
    }
    const songs = collapseRecordings(normalizeMany(result.data, source)).slice(0, limit);
    await this.cache.set(key, songs, 86_400);
    return songs;
  }

  /** A whole album by the catalog's id, in its own track order (`GET /api/albums/:id`). */
  public async getAlbum(id: string): Promise<AlbumDetail> {
    const key = cacheKey('album', 'v1', id);
    const cached = await this.cache.get<AlbumDetail>(key);
    if (cached) {
      return cached;
    }
    const result = await this.call(this.saavnBreaker, () => this.saavn.getAlbum(id));
    if (!result.ok) {
      throw unavailable(result.reason);
    }
    const album = result.data ? normalizeAlbumDetail(result.data) : null;
    if (!album) {
      throw new NotFoundError();
    }
    await this.cache.set(key, album, 21_600);
    return album;
  }

  /** Albums by name (`GET /api/search/albums`). An empty answer is a real answer, not a failure. */
  public async searchAlbums(query: string, limit: number): Promise<AlbumSummary[]> {
    const key = cacheKey('album-search', 'v1', query.trim().toLocaleLowerCase(), String(limit));
    const cached = await this.cache.get<AlbumSummary[]>(key);
    if (cached) {
      return cached;
    }
    const result = await this.call(this.saavnBreaker, () => this.saavn.searchAlbums(query, limit));
    if (!result.ok) {
      throw unavailable(result.reason);
    }
    const albums = result.data.flatMap((raw) => {
      const album = normalizeAlbumSummary(raw);
      return album ? [album] : [];
    }).slice(0, limit);
    await this.cache.set(key, albums, 3600);
    return albums;
  }

  /** Full artist page data by name: photo, followers, top songs, albums, similar artists. */
  public async getArtist(name: string): Promise<ArtistProfile> {
    const key = cacheKey('artist', normalizeName(name));
    const cached = await this.cache.get<ArtistProfile>(key);
    if (cached) {
      return cached;
    }

    const match = await this.findArtist(name);
    if (!match) {
      throw new NotFoundError();
    }
    const detail = await this.call(this.saavnBreaker, () => this.saavn.getArtist(match.id));
    if (!detail.ok) {
      throw unavailable(detail.reason);
    }
    const raw = detail.data;
    if (!raw) {
      throw new NotFoundError();
    }

    const bio = Array.isArray(raw.bio)
      ? raw.bio.map((part: unknown) => (typeof part === 'object' && part !== null && 'text' in part ? String((part as { text: unknown }).text) : '')).filter(Boolean).join('\n\n')
      : typeof raw.bio === 'string' ? raw.bio : '';
    const albums = [...(raw.topAlbums ?? []), ...(raw.singles ?? [])]
      .filter((album) => album.id !== undefined && album.name)
      .filter((album, index, all) => all.findIndex((other) => String(other.id) === String(album.id)) === index)
      .slice(0, 16)
      .map((album) => ({
        id: String(album.id),
        name: decodeHtml(String(album.name)),
        year: album.year !== undefined && String(album.year) !== '' ? String(album.year) : null,
        image: pickImage(album.image)
      }));
    const profile: ArtistProfile = {
      id: match.id,
      name: decodeHtml(raw.name ?? match.name),
      image: pickImage(raw.image) ?? match.image,
      isVerified: raw.isVerified === true,
      followerCount: toCount(raw.followerCount),
      bio: bio.trim() ? repairMojibake(decodeHtml(bio.trim())) : null,
      songs: normalizeMany([...(raw.topSongs ?? [])], 'Saavn'),
      albums,
      similar: (raw.similarArtists ?? [])
        .filter((artist) => artist.id !== undefined && artist.name)
        .slice(0, 12)
        .map((artist) => ({ id: String(artist.id), name: decodeHtml(String(artist.name)), image: pickImage(artist.image) }))
    };
    await this.cache.set(key, profile, 21_600);
    return profile;
  }

  /** Just names and faces, for avatars on lists. Unmatched names are omitted. */
  public async getArtistFaces(names: readonly string[]): Promise<ArtistSummary[]> {
    const faces = await Promise.all(names.map(async (name) => {
      const key = cacheKey('artist-face', normalizeName(name));
      const cached = await this.cache.get<ArtistSummary | false>(key);
      // `name` is always the spelling the caller sent, so the client can map faces back to its own list.
      if (cached !== null && cached !== undefined) {
        return cached ? { ...cached, name } : null;
      }
      const match = await this.findArtist(name);
      await this.cache.set(key, match ?? false, match ? 86_400 : 3_600);
      return match ? { ...match, name } : null;
    }));
    return faces.filter((face): face is ArtistSummary => face !== null && face.image !== null);
  }

  private async findArtist(name: string): Promise<ArtistSummary | null> {
    try {
      const result = await this.call(this.saavnBreaker, () => this.saavn.searchArtists(name, 6));
      if (!result.ok) {
        return null;
      }
      const wanted = normalizeName(name);
      const candidates = result.data.filter((artist) => artist.id !== undefined && artist.name);
      const chosen = candidates.find((artist) => normalizeName(String(artist.name)) === wanted)
        ?? candidates.find((artist) => normalizeName(String(artist.name)).startsWith(wanted))
        ?? candidates[0];
      return chosen ? { id: String(chosen.id), name: decodeHtml(String(chosen.name)), image: pickImage(chosen.image) } : null;
    } catch {
      return null;
    }
  }

  /**
   * The home shelves. `languages` (the listener's) shape every shelf; `chart` (a state's language,
   * from the listener's region) replaces "Top 10 today" with that language's chart when the catalog
   * has enough of it, else the shelves stay as they were.
   */
  public async getHome(languages: readonly string[] = [], chart: { readonly region: string; readonly regionName: string; readonly language: string } | null = null): Promise<HomePayload> {
    const base = languages.length > 0 ? await this.getLanguageHome(languages) : await this.getDefaultHome();
    if (!chart) return base;
    const top = await this.getRegionalChart(chart.language);
    if (top.length < 5) return base;
    const charted = new Set(top.map(songIdentity));
    return {
      trending: top,
      madeForYou: base.madeForYou.filter((song) => !charted.has(songIdentity(song))),
      recommended: base.recommended.filter((song) => !charted.has(songIdentity(song))),
      chart
    };
  }

  /**
   * A shelf's rows as their own releases. A row that only sits on a compilation ("Romantic Classics
   * Hits", "Best Of Arijit Singh") wears that compilation's cover, so a shelf of them is the same
   * cover over and over: it is swapped for the same recording on its film or single, found by its
   * title and lead artist, or dropped when there is none. Order is kept. Never throws.
   */
  private async ownReleases(songs: readonly UnifiedSong[]): Promise<UnifiedSong[]> {
    const rows = songs.slice(0, SHELF_SCAN);
    const own: (UnifiedSong | null)[] = new Array<UnifiedSong | null>(rows.length).fill(null);
    let next = 0;
    const worker = async (): Promise<void> => {
      while (next < rows.length) {
        const index = next;
        next += 1;
        const row = rows[index];
        if (row) own[index] = await this.ownRelease(row);
      }
    };
    await Promise.all(Array.from({ length: OWN_RELEASE_CONCURRENCY }, worker));
    return own.filter((song): song is UnifiedSong => song !== null);
  }

  private async ownRelease(song: UnifiedSong): Promise<UnifiedSong | null> {
    // Shelves are originals: no slowed, lofi, covers or mashups.
    if (isDerivative(song) || MEDLEY.test(song.title)) return null;
    if (isOwnReleaseOf(song.title, song)) return song;
    // No evidence in its own name: look at every release of the recording the catalog lists.
    const fallback = isCompilationAlbum(song.album) ? null : song;
    try {
      const lead = creditedArtists(song.artist)[0] ?? song.artist;
      const { results } = await this.search(`${song.title} ${lead}`, 8, 0, { enrich: false });
      const releases = results
        .flatMap((row) => [row, ...(row.variants ?? [])])
        .filter((row) => row.streamUrl && !isDerivative(row) && !isCompilationAlbum(row.album)
          && scoreCandidate({ title: song.title, artist: song.artist }, row) !== 'none');
      // The release the song names, else its earliest: playlists re-list a hit years later.
      const named = releases.find((row) => isOwnReleaseOf(song.title, row));
      const earliest = [...(fallback ? [fallback] : []), ...releases]
        .sort((left, right) => (releaseYear(left) ?? Number.MAX_SAFE_INTEGER) - (releaseYear(right) ?? Number.MAX_SAFE_INTEGER))[0];
      const found = named ?? earliest;
      if (!found) return null;
      const { variants: _variants, ...row } = found;
      void _variants;
      return row;
    } catch {
      return fallback;
    }
  }

  /** One language's top songs in the provider's own order, a song once each. Empty when the provider fails. */
  private async getRegionalChart(language: string): Promise<UnifiedSong[]> {
    // v2: compilation rows are swapped for their own release (ownReleases).
    const key = `chart:v2:${language}`;
    const cached = await this.cache.get<UnifiedSong[]>(key);
    if (cached) return cached;
    try {
      const results = await this.ownReleases((await this.search(`top ${language} songs`, 25, 0, { enrich: false })).results.filter((song) => inLanguages(song, [language])));
      const seen = new Set<string>();
      const songs: UnifiedSong[] = [];
      for (const song of results) {
        const identity = songIdentity(song);
        if (seen.has(identity)) continue;
        seen.add(identity);
        songs.push(song);
        if (songs.length === 10) break;
      }
      if (songs.length >= 5) await this.cache.set(key, songs, 3600);
      return songs;
    } catch {
      return [];
    }
  }

  private async getDefaultHome(): Promise<HomePayload> {
    // v3: originals ranked ahead of edits (same as search v4).
    // v4: compilation rows are swapped for their own release (ownReleases).
    const cached = await this.cache.get<HomePayload>('home:default:v4');
    if (cached) {
      return cached;
    }

    // Seeds matter: the provider only does text search, so a shelf query that
    // reads like a label ("made for you") comes back as ten unrelated songs
    // literally *titled* "Made For You". These phrases match real music instead.
    const own = async (query: string): Promise<{ readonly results: UnifiedSong[] }> =>
      ({ results: await this.ownReleases((await this.search(query, 20, 0, { enrich: false })).results) });
    const [trending, loved, upbeat] = await Promise.all([own('top songs'), own('romantic hits'), own('party songs')]);

    // The provider also lists the same recording several times over (one row per
    // release, sometimes with the artist list reordered), so an untouched shelf
    // shows the same song three times in a row. Collapse those, and keep a shelf
    // from repeating something an earlier shelf already showed.
    const seen = new Set<string>();
    const shelf = (results: UnifiedSong[], byPopularity = false): UnifiedSong[] => {
      const ordered = byPopularity
        ? [...results].sort((left, right) => (right.playCount ?? 0) - (left.playCount ?? 0))
        : results;
      const songs: UnifiedSong[] = [];
      for (const song of ordered) {
        const key = songIdentity(song);
        if (seen.has(key)) continue;
        seen.add(key);
        songs.push(song);
        if (songs.length === 10) break;
      }
      return songs;
    };
    const home = {
      // Trending keeps the provider's own order — that ordering is the "what's new" signal.
      trending: shelf(trending.results),
      madeForYou: shelf(loved.results, true),
      recommended: shelf(upbeat.results, true)
    } satisfies HomePayload;
    await this.cache.set('home:default:v4', home, 3600);
    return home;
  }

  /**
   * The home shelves for a language setting: the same three shelves, searched per language and
   * interleaved so two languages share each shelf instead of one crowding out the other.
   */
  private async getLanguageHome(languages: readonly string[]): Promise<HomePayload> {
    // v2: compilation rows are swapped for their own release (ownReleases).
    const key = `home:languages:v2:${languagesKey(languages)}`;
    const cached = await this.cache.get<HomePayload>(key);
    if (cached) return cached;

    const searchAll = async (template: (language: string) => string): Promise<UnifiedSong[][]> =>
      Promise.all(languages.map(async (language) => {
        try {
          return await this.ownReleases((await this.search(template(language), 20, 0, { enrich: false })).results.filter((song) => inLanguages(song, languages)));
        } catch {
          return [];
        }
      }));
    const [trending, loved, upbeat] = await Promise.all([
      searchAll((language) => `top ${language} songs`),
      searchAll((language) => `romantic ${language} hits`),
      searchAll((language) => `${language} party songs`)
    ]);

    const seen = new Set<string>();
    const shelf = (lists: UnifiedSong[][], byPopularity = false): UnifiedSong[] => {
      const ordered = lists.map((list) => (byPopularity ? [...list].sort((left, right) => (right.playCount ?? 0) - (left.playCount ?? 0)) : list));
      const songs: UnifiedSong[] = [];
      for (let round = 0; songs.length < 10 && ordered.some((list) => round < list.length); round++) {
        for (const list of ordered) {
          const song = list[round];
          if (!song) continue;
          const identity = songIdentity(song);
          if (seen.has(identity)) continue;
          seen.add(identity);
          songs.push(song);
          if (songs.length === 10) break;
        }
      }
      return songs;
    };
    const home = { trending: shelf(trending), madeForYou: shelf(loved, true), recommended: shelf(upbeat, true) } satisfies HomePayload;
    // An empty shelf means the provider was down: do not pin that for an hour.
    if (home.trending.length > 0) await this.cache.set(key, home, 3600);
    return home;
  }

  private async tryGaana(query: string, limit: number, page: number): Promise<SaavnSong[] | null> {
    try {
      const gaana = await this.call(this.gaanaBreaker, () => this.gaana.search(query, limit, page));
      if (gaana.ok && gaana.data.length > 0) {
        return gaana.data;
      }
    } catch {
      return null;
    }
    return null;
  }

  private async call<T>(
    breaker: CircuitBreaker,
    operation: () => Promise<ProviderResult<T>>
  ): Promise<ProviderResult<T>> {
    if (breaker.isOpen) {
      throw new ProviderUnavailableError();
    }
    const result = await operation();
    if (result.ok) {
      breaker.success();
    } else {
      breaker.failure();
    }
    return result;
  }
}

function unavailable(reason: 'timeout' | 'error' | undefined): Error {
  return reason === 'timeout' ? new TimeoutError() : new ProviderUnavailableError();
}

/**
 * `relevance` keeps the provider's own order (search: "kes" must lead with Kesariya, not with the
 * most-played song that happens to contain "kes"). `popularity` ranks by play count (suggestion and
 * artist lists, where the provider's order carries no query). Saavn rows stay ahead of Gaana's.
 */
function normalizeMany(raw: SaavnSong[], source: 'Saavn' | 'Gaana', order: 'relevance' | 'popularity' = 'popularity'): UnifiedSong[] {
  return raw
    .map((song) => normalizeSong(song, source))
    .filter((song): song is UnifiedSong => song !== null)
    .sort((left, right) => {
      if (left.source !== right.source) {
        return left.source === 'Saavn' ? -1 : 1;
      }
      return order === 'relevance' ? 0 : right.playCount - left.playCount;
    });
}

function normalizeName(value: string): string {
  return decodeHtml(value).toLocaleLowerCase().replace(/[^\p{L}\p{N}]+/gu, ' ').trim();
}

/** Largest available image, preferring 500x500. Empty provider placeholders resolve to null. */
function pickImage(assets: readonly SaavnAsset[] | undefined): string | null {
  const usable = (assets ?? []).filter((asset): asset is SaavnAsset & { url: string } => typeof asset.url === 'string' && asset.url.length > 0);
  const best = usable.find((asset) => asset.quality === '500x500') ?? usable[usable.length - 1];
  return best && !/artist-default|default-artist/i.test(best.url) ? best.url : null;
}

function toCount(value: number | string | undefined): number | null {
  const count = typeof value === 'number' ? value : Number.parseInt(String(value ?? ''), 10);
  return Number.isFinite(count) && count >= 0 ? count : null;
}
