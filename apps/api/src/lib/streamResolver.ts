import { createHash } from 'node:crypto';
import { Readable } from 'node:stream';
import type { ReadableStream as NodeReadableStream } from 'node:stream/web';
import type { Response as ExpressResponse } from 'express';

import type { CacheStore } from './cache.js';
import { correlationId, errorShape, redactUrl, SILENT_LOG, type DiagLog } from './diagnostics.js';
import { ProviderUnavailableError, TimeoutError } from './errors.js';
import { fetchUntilHeaders, isAbortError } from './fetchWithTimeout.js';
import { parsePublicHttpsUrl } from './publicUrl.js';
import { BROWSER_HEADERS } from '../providers/saavn.js';
import type { SaavnAsset, SaavnProvider } from '../providers/saavn.js';
import type { GaanaProvider } from '../providers/gaana.js';
import { parseSongRef } from '../shared/songRef.js';

const STREAM_HEADER_TIMEOUT_MS = 25_000;
const STREAM_URL_TTL_SECONDS = 3_600;
const DEAD_SONG_TTL_SECONDS = 60;
const REFUSED_URL_TTL_SECONDS = 600;
const LOCATION_TTL_SECONDS = 600;
const PASSTHROUGH_STATUSES = new Set([200, 206, 416]);
const REFUSED_STATUSES = new Set([403, 404, 410]);
const STREAM_CACHE_CONTROL = 'private, max-age=86400';

// Keys keep the song id's case. cacheKey() lowercases, so `saavn:AbC` and `saavn:abc` shared one
// cached URL (BE-001). The version bump leaves any v1 entry unread.
// Each version of a song is its own file with its own link, so it has its own entries.
const versionKey = (songId: string, kbps?: StreamKbps): string => (kbps ? `${songId}@${kbps}` : songId);
const streamKey = (songId: string, kbps?: StreamKbps): string => `stream:v2:${versionKey(songId, kbps)}`;
const deadKey = (songId: string, kbps?: StreamKbps): string => `stream-dead:v1:${versionKey(songId, kbps)}`;
const locationKey = (songId: string, kbps?: StreamKbps): string => `stream-at:v1:${versionKey(songId, kbps)}`;
const refusedKey = (url: string): string => `stream-refused:v1:${createHash('sha256').update(url).digest('hex').slice(0, 16)}`;

/** Sizes a client may ask for with `?quality=`. */
export const STREAM_KBPS = [64, 128, 160, 320] as const;
export type StreamKbps = (typeof STREAM_KBPS)[number];

/** Anything that is not one of the sizes is treated as not asked for: a bad hint must not stop music. */
export function parseStreamKbps(value: unknown): StreamKbps | undefined {
  return STREAM_KBPS.find((kbps) => String(kbps) === value);
}

/** The best version no larger than `kbps`, or the smallest there is. Without `kbps`, the best. */
export function pickVersion(assets: readonly SaavnAsset[], kbps?: StreamKbps): string | undefined {
  if (!kbps) return assets.find((asset) => asset.quality === '320kbps')?.url ?? assets.at(-1)?.url;
  const sized = assets
    .map((asset) => ({ url: asset.url, size: Number.parseInt(asset.quality ?? '', 10) }))
    .filter((asset) => asset.url && Number.isFinite(asset.size))
    .sort((a, b) => a.size - b.size);
  return (sized.filter((asset) => asset.size <= kbps).at(-1) ?? sized[0])?.url ?? pickVersion(assets);
}

export interface StreamLocation {
  readonly url: string;
  /** The file's host lets any web page read it, which Web Audio and karaoke need. */
  readonly readable: boolean;
}

interface DeadMarker {
  readonly status: number;
}

/** A forced refresh handed back a link this instance already saw refused. The CDN is not asked again. */
class RefusedLinkError extends ProviderUnavailableError {
  public constructor(public readonly url: string) {
    super();
  }
}

export interface StreamResolverOptions {
  readonly saavn: SaavnProvider;
  readonly gaana?: GaanaProvider;
  readonly cache: CacheStore;
  readonly fetchImpl?: typeof fetch;
  readonly timeoutMs?: number;
  readonly log?: DiagLog;
}

export class StreamResolver {
  private readonly saavn: SaavnProvider;
  private readonly gaana: Pick<SaavnProvider, 'getSong'>;
  private readonly cache: CacheStore;
  private readonly fetchImpl: typeof fetch;
  private readonly timeoutMs: number;
  private readonly log: DiagLog;

  public constructor(options: StreamResolverOptions) {
    this.saavn = options.saavn;
    this.gaana = options.gaana ?? options.saavn;
    this.cache = options.cache;
    this.fetchImpl = options.fetchImpl ?? fetch;
    this.timeoutMs = options.timeoutMs ?? STREAM_HEADER_TIMEOUT_MS;
    this.log = options.log ?? SILENT_LOG;
  }

  /**
   * Where a listener's own player fetches this song, so its bytes never pass through a function. One byte is asked for
   * first: a refused link is refreshed here, because the server does not see what the player is told.
   */
  public async locate(songId: string, corr = correlationId('str'), kbps?: StreamKbps): Promise<StreamLocation> {
    const key = locationKey(songId, kbps);
    const known = await this.cache.get<StreamLocation>(key);
    if (known) return { ...known, url: assertStreamUrl(known.url) };
    const upstream = await this.fetchLive(songId, 'bytes=0-0', corr, kbps);
    upstream.abort();
    const location: StreamLocation = { url: upstream.url, readable: upstream.response.headers.get('access-control-allow-origin') === '*' };
    await this.cache.set(key, location, LOCATION_TTL_SECONDS);
    return location;
  }

  /** Sends the song's bytes through this server: only for a web page whose browser may not read the file from its host. */
  public async pipe(songId: string, range: string | undefined, response: ExpressResponse, corr = correlationId('str'), kbps?: StreamKbps): Promise<void> {
    const upstream = await this.fetchLive(songId, range, corr, kbps);
    response.status(upstream.response.status);
    for (const header of ['content-type', 'content-length', 'content-range', 'accept-ranges', 'etag', 'last-modified']) {
      const value = upstream.response.headers.get(header);
      if (value) {
        response.setHeader(header, value);
      }
    }
    // A song id always names the same file. Without this every replay, and the karaoke download
    // of a song the player already streamed, pulled the whole file through the function again.
    // Private: the bytes stay in the listener's browser, never in a shared cache.
    if (upstream.response.status !== 416) response.setHeader('Cache-Control', STREAM_CACHE_CONTROL);
    response.setHeader('Cross-Origin-Resource-Policy', 'cross-origin');

    if (!upstream.response.body) {
      response.end();
      return;
    }

    const onClose = (): void => {
      if (!response.writableFinished) {
        upstream.abort();
      }
    };
    response.on('close', onClose);
    const body = Readable.fromWeb(upstream.response.body as NodeReadableStream<Uint8Array>);
    // Passive count only: the plain pipe below still owns backpressure.
    let sentBytes = 0;
    body.on('data', (chunk: Uint8Array) => {
      sentBytes += chunk.byteLength;
    });
    body
      .on('error', (error: unknown) => {
        // An event handler cannot throw to the route's try/catch: throwing here would be an
        // uncaught exception. Before the first byte the client can still get the JSON failure.
        upstream.abort();
        if (!response.headersSent) {
          this.log.warn({ op: 'stream', corr, song: songId, error: errorShape(error), headersSent: false }, 'stream body failed');
          response.removeHeader('content-length');
          response.removeHeader('content-range');
          response.status(502).type('application/json').json({ success: false, data: null, error: 'Music service is having a moment. Try again shortly.' });
          return;
        }
        this.log.warn({ op: 'stream', corr, song: songId, error: errorShape(error), headersSent: true, sentBytes }, 'stream body failed');
        response.destroy();
      })
      .pipe(response);
  }

  /** The song's file, answering. A refused link is refreshed once; one refused twice is remembered as dead for a minute. */
  private async fetchLive(songId: string, range: string | undefined, corr: string, kbps?: StreamKbps): Promise<{ response: Response; abort: () => void; url: string }> {
    // The song's refreshed link was also refused within the last minute: answer at once, with no lookup or CDN call.
    if ((await this.cache.get<DeadMarker>(deadKey(songId, kbps))) !== null) {
      throw new ProviderUnavailableError();
    }
    let upstream = await this.fetchResolved(songId, range, false, kbps);
    if (REFUSED_STATUSES.has(upstream.response.status)) {
      const firstStatus = upstream.response.status;
      this.log.warn({ op: 'stream', corr, song: songId, status: firstStatus, url: redactUrl(upstream.url), step: 'refresh' }, 'stream link refused');
      await this.cache.set(refusedKey(upstream.url), true, REFUSED_URL_TTL_SECONDS);
      upstream.abort();
      try {
        upstream = await this.fetchResolved(songId, range, true, kbps);
      } catch (error) {
        if (error instanceof RefusedLinkError) {
          await this.markDead(songId, corr, firstStatus, error.url, kbps);
        }
        throw error;
      }
      if (REFUSED_STATUSES.has(upstream.response.status)) {
        await this.cache.set(refusedKey(upstream.url), true, REFUSED_URL_TTL_SECONDS);
        upstream.abort();
        await this.markDead(songId, corr, upstream.response.status, upstream.url, kbps);
        throw new ProviderUnavailableError();
      }
    }

    if (!PASSTHROUGH_STATUSES.has(upstream.response.status)) {
      this.log.warn({ op: 'stream', corr, song: songId, status: upstream.response.status }, 'stream upstream status');
      upstream.abort();
      throw new ProviderUnavailableError();
    }
    return upstream;
  }

  private async fetchResolved(
    songId: string,
    range: string | undefined,
    force: boolean,
    kbps?: StreamKbps
  ): Promise<{ response: Response; abort: () => void; url: string }> {
    const url = await this.resolve(songId, force, kbps);
    const headers: Record<string, string> = { ...BROWSER_HEADERS };
    if (range) {
      headers.Range = range;
    }
    try {
      const { response, abort } = await fetchUntilHeaders(url, { headers }, this.timeoutMs, this.fetchImpl);
      return { response, abort, url };
    } catch (error) {
      if (isAbortError(error)) {
        throw new TimeoutError();
      }
      throw new ProviderUnavailableError();
    }
  }

  private async markDead(songId: string, corr: string, status: number, url: string, kbps?: StreamKbps): Promise<void> {
    const marker: DeadMarker = { status };
    await this.cache.set(deadKey(songId, kbps), marker, DEAD_SONG_TTL_SECONDS);
    await this.cache.delete(streamKey(songId, kbps));
    this.log.warn({ op: 'stream', corr, song: songId, status, url: redactUrl(url) }, 'stream song dead');
  }

  private async resolve(songId: string, force: boolean, kbps?: StreamKbps): Promise<string> {
    const key = streamKey(songId, kbps);
    if (!force) {
      const cached = await this.cache.get<string>(key);
      if (cached) {
        return assertStreamUrl(cached);
      }
    }

    const ref = parseSongRef(songId);
    const provider = ref?.source === 'gaana' ? this.gaana : this.saavn;
    const providerId = ref?.id ?? songId;
    const result = await provider.getSong(providerId);
    const url = pickVersion(result.data?.downloadUrl ?? [], kbps);
    if (!result.ok || !url) {
      throw result.reason === 'timeout' ? new TimeoutError() : new ProviderUnavailableError();
    }
    const safeUrl = assertStreamUrl(url);
    if (force && (await this.cache.get<boolean>(refusedKey(safeUrl))) !== null) {
      throw new RefusedLinkError(safeUrl);
    }
    await this.cache.set(key, safeUrl, STREAM_URL_TTL_SECONDS);
    return safeUrl;
  }
}

function assertStreamUrl(value: string): string {
  try {
    return parsePublicHttpsUrl(value).toString();
  } catch {
    throw new ProviderUnavailableError();
  }
}
