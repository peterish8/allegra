import cors from 'cors';
import express, { type ErrorRequestHandler, type Express, type NextFunction, type Request, type Response } from 'express';
import { createHash } from 'node:crypto';
import rateLimit, { ipKeyGenerator } from 'express-rate-limit';
import helmet from 'helmet';
import { pinoHttp } from 'pino-http';

import { createServices, type AppServices, type ServiceOptions } from './services.js';
import { createLogger, REDACTED_PATHS, serializeRequest } from './lib/logger.js';
import { artworkRouter } from './routes/artwork.js';
import { chartsRouter } from './routes/charts.js';
import { authRouter } from './routes/auth.js';
import { catalogRouter } from './routes/catalog.js';
import { discoveryRouter } from './routes/discovery.js';
import { djRouter } from './routes/dj.js';
import { djVoiceRouter } from './routes/djVoice.js';
import { sendFailure } from './routes/common.js';
import { lyricsRouter } from './routes/lyrics.js';
import { lyricSyncRouter } from './routes/lyricSync.js';
import { LyricSyncService } from './services/lyricSync.js';
import { radioRouter } from './routes/radio.js';
import { mcpRouter } from './mcp/server.js';
import { OAuthClients } from './oauth/clients.js';
import { oauthRouter } from './oauth/router.js';
import { OAuthSigner } from './oauth/tokens.js';
import { MemoryCacheStore } from './lib/cache.js';
import { songChangeLimiter, type SongChangeLimitConfig } from './lib/songChangeLimiter.js';
import { accountRouter } from './routes/account.js';
import { importsRouter } from './routes/imports.js';
import { blendsRouter } from './routes/blends.js';
import { recommendationPreviewRouter } from './routes/recommendationPreview.js';
import type { RecommendationPreviewSource } from './services/recommendationPreview.js';
import { spotifyRouter } from './routes/spotify.js';
import { sharedRouter } from './routes/shared.js';
import { streamRouter } from './routes/stream.js';
import { uploadsRouter } from './routes/uploads.js';
import { userRouter } from './routes/user.js';
import { worldCupRouter } from './routes/worldCup.js';

export interface RateLimitConfig {
  readonly windowMs: number;
  readonly limit: number;
}

/**
 * Everything createServices takes passes straight through (provider settings, test fakes), so a
 * new provider setting is added in config.ts and services.ts only. `services` skips building them.
 */
export interface AppOptions extends Omit<ServiceOptions, 'jwtSecret'> {
  readonly version: string;
  readonly allowedOrigin?: string;
  readonly additionalOrigins?: readonly string[];
  readonly jwtSecret?: string;
  readonly services?: AppServices;
  /** Local LightFM preview inputs. Never mounted when NODE_ENV is production. */
  readonly recommendationPreview?: RecommendationPreviewSource;
  /** Import matching (`IMPORT_ENABLED`); off answers 404. */
  readonly importEnabled?: boolean;
  /** Blends (`BLEND_ENABLED`); off answers 404. */
  readonly blendEnabled?: boolean;
  readonly rateLimit?: false | {
    readonly api?: RateLimitConfig;
    readonly stream?: RateLimitConfig;
    readonly auth?: RateLimitConfig;
    readonly discovery?: RateLimitConfig;
    readonly lyricsSources?: RateLimitConfig;
    readonly lyricsSync?: RateLimitConfig;
    readonly lyricsReport?: RateLimitConfig;
    readonly djTurn?: RateLimitConfig;
    readonly djTranscribe?: RateLimitConfig;
    readonly djSpeak?: RateLimitConfig;
    /** Per connected assistant (per bearer token), since assistants share a few egress IPs. */
    readonly mcp?: RateLimitConfig;
    /** Looser per-IP ceiling on the MCP endpoint, whatever tokens arrive from that IP. */
    readonly mcpPerIp?: RateLimitConfig;
    readonly oauth?: RateLimitConfig;
    readonly lookup?: RateLimitConfig;
    readonly typeahead?: RateLimitConfig;
    readonly writes?: RateLimitConfig;
    readonly plays?: RateLimitConfig;
    readonly guests?: RateLimitConfig;
    readonly uploads?: RateLimitConfig;
    readonly imports?: RateLimitConfig;
    readonly songChanges?: SongChangeLimitConfig;
  };
  readonly enableRequestLogging?: boolean;
}

export function createApp(options: AppOptions): Express {
  const app = express();
  app.set('trust proxy', 1);
  app.disable('x-powered-by');
  app.use(helmet());
  // MCP clients (some run in a browser) call discovery, registration, token and the MCP endpoint
  // from their own origin. Those carry no cookies and are bearer- or PKCE-protected, so any origin
  // may call them; everything else stays locked to the app's origin.
  const openCors = cors({ origin: '*', credentials: false, exposedHeaders: ['WWW-Authenticate', 'Mcp-Session-Id'] });
  const appCors = cors({
    /*
     * A string origin makes cors echo the header unconditionally; an array makes
     * it echo only on a match. Keep the string form whenever there is exactly one
     * origin so production behaviour is byte-identical, and only widen to an
     * array when development actually added a sibling host.
     */
    origin: resolveCorsOrigin(options),
    credentials: false
  });
  app.use((request, response, next) => {
    const path = request.path;
    const open = path.startsWith('/.well-known/') || path === '/api/mcp' || path === '/api/oauth/token' || path === '/api/oauth/register';
    (open ? openCors : appCors)(request, response, next);
  });

  if (options.enableRequestLogging) {
    app.use(
      pinoHttp({
        logger: createLogger(true),
        redact: [...REDACTED_PATHS],
        serializers: { req: serializeRequest }
      })
    );
  }

  const jwtSecret = options.jwtSecret ?? process.env.JWT_SECRET ?? 'local-development-only';
  const services = options.services ?? createServices({ ...options, jwtSecret });

  // A spoken request (a few seconds of WAV) is bigger than any other body; only this route takes it.
  app.use('/api/ai/dj/transcribe', express.json({ limit: '1mb', inflate: false }));
  app.use('/api/lyrics/sync', express.json({ limit: '512kb', inflate: false }));
  // 24,000 characters of pasted words, some of them several bytes long.
  app.use('/api/lyrics/paste', express.json({ limit: '128kb', inflate: false }));
  // Up to 400 lines of 500 characters to translate, in scripts several bytes a character.
  app.use('/api/lyrics/translate', express.json({ limit: '256kb', inflate: false }));
  app.use('/api/ai/translate-lyrics', express.json({ limit: '256kb', inflate: false }));
  app.use(express.json({ limit: '32kb', inflate: false }));

  app.get('/api/health', (_request, response) => {
    response.json({ ok: true, version: options.version });
  });

  if (options.rateLimit !== false) {
    app.use(createRateLimiter(options.rateLimit));
  }

  // Private by default: account data must never land in a shared cache. Routes that may be cached (stream) overwrite it.
  app.use('/api', (_request, response, next) => { response.setHeader('Cache-Control', 'no-store'); next(); });
  app.use('/api', catalogRouter(services.catalog));
  app.use('/api', chartsRouter(services.topChart));
  app.use('/api', artworkRouter(services.artwork));
  app.use('/api', lyricsRouter(services.lyrics));
  app.use('/api', lyricSyncRouter(services.auth, new LyricSyncService(services.catalog, services.lyrics, services.verifiedLyrics, new MemoryCacheStore())));
  app.use('/api', streamRouter(services.stream));
  app.use('/api', authRouter(services.auth, services.blends));
  app.use('/api', userRouter(services.auth, services.catalog, services.actions, services.covers, services.tally, services.blends));
  app.use('/api/world-cup', worldCupRouter(services));
  app.use('/api', accountRouter(services.auth, services.users, services.tally, services.blends));
  app.use('/api', importsRouter(services.auth, services.importMatcher, options.importEnabled === true));
  app.use('/api', blendsRouter({
    auth: services.auth,
    blends: services.blends,
    builder: services.blendBuilder,
    enabled: options.blendEnabled === true,
    ...(options.allowedOrigin ? { origin: options.allowedOrigin } : {})
  }));
  // Spotify transfer reuses import matching, so it follows the same flag.
  if (options.importEnabled === true) app.use('/api', spotifyRouter(services.spotify, services.auth, options.convexServerSecret));
  app.use('/api', sharedRouter(services.auth, services.catalog, services.actions, services.users));
  app.use('/api', uploadsRouter(services.auth, services.covers));
  if (options.recommendationPreview && process.env.NODE_ENV !== 'production') {
    app.use('/api', recommendationPreviewRouter(services.recommendations, options.recommendationPreview));
  }
  app.use('/api', discoveryRouter(services.translation, services.recommendations, services.auth, services.catalog));
  app.use('/api', djRouter(services.catalog, options.fetchImpl));
  app.use('/api', djVoiceRouter(options.fetchImpl));
  app.use('/api', radioRouter(services.radio, services.auth));
  const signer = new OAuthSigner(jwtSecret);
  app.use(oauthRouter({
    auth: services.auth,
    signer,
    clients: new OAuthClients(signer, options.cacheStore ?? new MemoryCacheStore(), options.fetchImpl ?? fetch),
    ledger: services.grants,
    requireAccount: services.accountsEnabled
  }));
  app.use('/api', mcpRouter(services, signer));

  app.use((_request, response) => {
    response.status(404).json({ success: false, data: null, error: "We couldn't find that." });
  });
  app.use(errorHandler);

  return app;
}

/**
 * Every bucket is per client IP per minute: generous for a person, tight for a script. They sit
 * in memory on each function instance (no database call per request, which is the point), so they
 * are a first line, not a global quota — a platform firewall rule is the global backstop.
 */
function createRateLimiter(config: AppOptions['rateLimit']): (request: Request, response: Response, next: NextFunction) => void {
  const limits = config === false || config === undefined ? {} : config;
  const api = limiter(limits.api ?? { windowMs: 60_000, limit: 240 });
  // Range requests: one song is many of these (every seek), so this stays loose and the
  // song-change cap below does the real work.
  const stream = limiter(limits.stream ?? { windowMs: 60_000, limit: 300 });
  // 30 different songs a minute is skipping through a playlist at two seconds a track.
  const songChanges = songChangeLimiter(limits.songChanges ?? { windowMs: 60_000, limit: 30 }, sendTooMany);
  const auth = limiter(limits.auth ?? { windowMs: 60_000, limit: 30 });
  // A new guest is a new profile row in the database. A person needs one.
  const guests = limiter(limits.guests ?? { windowMs: 60_000, limit: 10 });
  // Translation spends a shared daily provider quota and recommendations fan out to the catalog.
  const discovery = limiter(limits.discovery ?? { windowMs: 60_000, limit: 20 });
  // A spoken cloud request is transcribe + turn + speak, so each DJ route gets its own bucket
  // rather than three calls drawing on the shared discovery one.
  const djTurn = limiter(limits.djTurn ?? { windowMs: 60_000, limit: 20 });
  const djTranscribe = limiter(limits.djTranscribe ?? { windowMs: 60_000, limit: 30 });
  const djSpeak = limiter(limits.djSpeak ?? { windowMs: 60_000, limit: 30 });
  // Search, lyrics and artist lookups each fan out to several providers.
  const lookup = limiter(limits.lookup ?? { windowMs: 60_000, limit: 90 });
  const lyricsSources = limiter(limits.lyricsSources ?? { windowMs: 60_000, limit: 10 });
  const lyricsSync = limiter(limits.lyricsSync ?? { windowMs: 60_000, limit: 6 });
  const lyricsReport = limiter(limits.lyricsReport ?? { windowMs: 60_000, limit: 20 });
  // As-you-type search: a request per pause in typing, most answered by the edge cache before here.
  const typeahead = limiter(limits.typeahead ?? { windowMs: 60_000, limit: 240 });
  // Each recorded play is a profile read and write. Matches the song-change cap.
  const plays = limiter(limits.plays ?? { windowMs: 60_000, limit: 30 });
  // Likes, playlists, settings, taste signals: each is a database write.
  const writes = limiter(limits.writes ?? { windowMs: 60_000, limit: 60 });
  // Cover uploads land in file storage.
  const uploads = limiter(limits.uploads ?? { windowMs: 60_000, limit: 10 });
  // Import matching: 50 tracks a request, so 1,500 tracks a minute, each a catalog search on a miss.
  const imports = limiter(limits.imports ?? { windowMs: 60_000, limit: 30 });
  // A connected assistant can call tools in quick bursts, but not unboundedly.
  // Keyed per access token: Claude's calls for every user leave from a few shared IPs, so a
  // per-IP bucket would let one busy user throttle everyone else. A per-IP ceiling still caps a flood.
  const mcp = limiter(limits.mcp ?? { windowMs: 60_000, limit: 120 }, mcpClientKey);
  const mcpPerIp = limiter(limits.mcpPerIp ?? { windowMs: 60_000, limit: 1_200 });
  // Sign-in, code exchange and client registration: a handful per connect.
  const oauth = limiter(limits.oauth ?? { windowMs: 60_000, limit: 30 });

  return (request, response, next) => {
    const path = request.path;
    const isRead = request.method === 'GET' || request.method === 'HEAD' || request.method === 'OPTIONS';
    // The internal Spotify hook is secret-gated and every call comes from Convex's few IPs.
    if (path === '/api/health' || path.startsWith('/.well-known/') || path.startsWith('/api/internal/')) {
      next();
      return;
    }
    if (path.startsWith('/api/stream')) {
      stream(request, response, () => songChanges(request, response, next));
      return;
    }
    if (path === '/api/auth/guest' || path === '/api/auth/anon') {
      auth(request, response, () => guests(request, response, next));
      return;
    }
    if (path.startsWith('/api/auth')) {
      auth(request, response, next);
      return;
    }
    if (path.startsWith('/api/oauth')) {
      oauth(request, response, next);
      return;
    }
    // Express routes '/api/mcp/' and '/api/MCP' to the same handler, so the bucket must match them too.
    if (path.replace(/\/+$/, '').toLowerCase() === '/api/mcp') {
      mcpPerIp(request, response, () => mcp(request, response, next));
      return;
    }
    const normalizedPath = path.toLowerCase().replace(/\/+$/, '');
    if (normalizedPath === '/api/world-cup/mix') {
      discovery(request, response, next);
      return;
    }
    if (request.method === 'POST' && normalizedPath.startsWith('/api/world-cup/')) {
      writes(request, response, next);
      return;
    }
    if (path === '/api/search/suggest') {
      typeahead(request, response, next);
      return;
    }
    if (path === '/api/ai/dj/turn') {
      djTurn(request, response, next);
      return;
    }
    if (path === '/api/ai/dj/transcribe') {
      djTranscribe(request, response, next);
      return;
    }
    if (path === '/api/ai/dj/speak') {
      djSpeak(request, response, next);
      return;
    }
    // A radio fans out to the catalog like recommendations do: one per search tap, then a refill now and then.
    if (path.startsWith('/api/ai') || path === '/api/lyrics/translate' || path === '/api/recommendations' || path.startsWith('/api/radio/')) {
      discovery(request, response, next);
      return;
    }
    if (path === '/api/me/recently-played' && !isRead) {
      plays(request, response, next);
      return;
    }
    if (path.startsWith('/api/uploads')) {
      uploads(request, response, next);
      return;
    }
    // A Spotify sync step is up to 50 catalog matches, same cost as an import request.
    if (path.startsWith('/api/import') || (!isRead && path.startsWith('/api/spotify'))) {
      imports(request, response, next);
      return;
    }
    if (path.startsWith('/api/blend-invites/') && isRead) {
      lookup(request, response, next);
      return;
    }
    if (!isRead && (path.startsWith('/api/me') || path.startsWith('/api/libraries') || path.startsWith('/api/shared') || path.startsWith('/api/blends') || path.startsWith('/api/blend-invites'))) {
      writes(request, response, next);
      return;
    }
    if (path === '/api/search' || path.startsWith('/api/lyrics') || path.startsWith('/api/artists') || path.startsWith('/api/albums')) {
      if (path === '/api/lyrics/sources') { lyricsSources(request, response, next); return; }
      // A paste is the first half of a sync and reaches Convex, so it shares the sync bucket.
      if (path === '/api/lyrics/sync' || path === '/api/lyrics/paste') { lyricsSync(request, response, next); return; }
      if (path === '/api/lyrics/report') { lyricsReport(request, response, next); return; }
      lookup(request, response, next);
      return;
    }
    api(request, response, next);
  };
}

function sendTooMany(response: Response): void {
  response.status(429).json({
    success: false,
    data: null,
    error: 'Too many requests — give it a moment.'
  });
}

/**
 * The MCP bucket key: a hash of the bearer token, so each connected assistant gets its own
 * allowance and the token itself never sits in memory as a map key. No token falls back to the IP.
 */
export function mcpClientKey(request: Request): string {
  const header = request.header('authorization') ?? '';
  const match = /^Bearer\s+(\S{1,4096})$/i.exec(header);
  if (match?.[1]) {
    return `t:${createHash('sha256').update(match[1]).digest('base64url')}`;
  }
  return `ip:${ipKeyGenerator(request.ip ?? '')}`;
}

function limiter(config: RateLimitConfig, keyGenerator?: (request: Request) => string) {
  return rateLimit({
    windowMs: config.windowMs,
    limit: config.limit,
    ...(keyGenerator ? { keyGenerator } : {}),
    standardHeaders: 'draft-8',
    legacyHeaders: false,
    handler: (_request, response) => sendTooMany(response)
  });
}

const errorHandler: ErrorRequestHandler = (error, _request, response, next) => {
  if (response.headersSent) {
    next(error);
    return;
  }
  const type = typeof error === 'object' && error !== null && 'type' in error ? error.type : undefined;
  if (type === 'entity.too.large' || type === 'entity.parse.failed') {
    response.status(400).json({ success: false, data: null, error: "Something's missing from that request." });
    return;
  }
  if (type === 'encoding.unsupported') {
    response.status(415).json({ success: false, data: null, error: 'Compressed request bodies are not supported.' });
    return;
  }
  sendFailure(response, error);
};

function resolveCorsOrigin(options: AppOptions): string | string[] | false {
  if (!options.allowedOrigin) return false;
  const extra = options.additionalOrigins ?? [];
  return extra.length > 0 ? [options.allowedOrigin, ...extra] : options.allowedOrigin;
}
