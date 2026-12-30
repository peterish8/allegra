import { fetchWithTimeout } from '../lib/fetchWithTimeout.js';

/** One song on one record, as Apple's store sells it. */
export interface StoreRelease {
  readonly title: string;
  readonly artist: string;
  readonly album: string;
  /** Who the record is by when that differs from the song; '' when the store does not say. */
  readonly albumArtist: string;
  /** Cover, 600 px square. */
  readonly artwork: string;
  /** Seconds. */
  readonly duration: number;
}

/** The Indian store carries the film records the others lack, and the international ones too. */
const STORE_COUNTRY = 'IN';
const RELEASES_TIMEOUT_MS = 5_000;
/** One request answers for a whole page of results. */
const RELEASES_LIMIT = 50;

interface ItunesResult {
  readonly artworkUrl100?: string;
  readonly trackName?: string;
  readonly artistName?: string;
  readonly collectionName?: string;
  readonly collectionArtistName?: string;
  readonly trackTimeMillis?: number;
}

interface ItunesResponse {
  readonly results?: ItunesResult[];
}

export interface ItunesProviderOptions {
  readonly baseUrl?: string;
  readonly fetchImpl?: typeof fetch;
}

export class ItunesProvider {
  private readonly baseUrl: string;
  private readonly fetchImpl: typeof fetch;

  public constructor(options: ItunesProviderOptions = {}) {
    this.baseUrl = options.baseUrl ?? 'https://itunes.apple.com/search';
    this.fetchImpl = options.fetchImpl ?? fetch;
  }

  public async search(term: string, limit = 5): Promise<string[]> {
    const results = await this.request(term, limit, 20_000);
    return (results ?? [])
      .map((item) => item.artworkUrl100?.replace('100x100bb', '1000x1000bb'))
      .filter((url): url is string => Boolean(url));
  }

  /** Every record the store has for these words, best known first. Null when the store did not answer. */
  public async releases(term: string): Promise<StoreRelease[] | null> {
    const results = await this.request(term, RELEASES_LIMIT, RELEASES_TIMEOUT_MS, STORE_COUNTRY);
    if (!results) return null;
    return results.flatMap((item) => item.artworkUrl100 && item.trackName && item.artistName && item.collectionName
      ? [{
          title: item.trackName,
          artist: item.artistName,
          album: item.collectionName,
          albumArtist: item.collectionArtistName ?? '',
          artwork: item.artworkUrl100.replace('100x100bb', '600x600bb'),
          duration: Math.round((item.trackTimeMillis ?? 0) / 1000)
        }]
      : []);
  }

  private async request(term: string, limit: number, timeoutMs: number, country?: string): Promise<readonly ItunesResult[] | null> {
    try {
      const url = new URL(this.baseUrl);
      url.searchParams.set('term', term);
      url.searchParams.set('media', 'music');
      url.searchParams.set('entity', 'song');
      url.searchParams.set('limit', String(limit));
      if (country) url.searchParams.set('country', country);
      const response = await fetchWithTimeout(
        url,
        { headers: { Accept: 'application/json' } },
        timeoutMs,
        this.fetchImpl
      );
      if (!response.ok) return null;
      const body: unknown = await response.json();
      return isItunesResponse(body) ? body.results : null;
    } catch {
      return null;
    }
  }
}

function isItunesResponse(value: unknown): value is ItunesResponse & { results: ItunesResult[] } {
  if (typeof value !== 'object' || value === null || !('results' in value)) {
    return false;
  }
  const results = value.results;
  return Array.isArray(results) && results.every((item) => typeof item === 'object' && item !== null);
}
