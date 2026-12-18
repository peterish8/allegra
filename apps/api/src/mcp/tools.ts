import type { McpServer } from '@modelcontextprotocol/sdk/server/mcp.js';
import type { CallToolResult } from '@modelcontextprotocol/sdk/types.js';
import { z } from 'zod';

import type { AuthService } from '../auth/auth.js';
import type { SongHints } from '../services/lyrics.js';
import { buildRecommendationInput } from '../services/recommendationContext.js';
import type { AppServices } from '../services.js';
import { fromAllegraSong } from '../shared/songRef.js';
import type { UnifiedSong } from '../types.js';
import { tasteSummary } from '../user/taste.js';
import { refForId } from '../user/libraryOps.js';
import type { LibraryRecord } from '../user/store.js';
import { searchBatch } from './batch.js';
import { registerConnectTools } from './connect.js';
import { loadCaller, type McpCaller } from './context.js';
import { detectVersion, rankCandidates, SONG_VERSIONS } from './match.js';
import { summarizeListening } from './stats.js';
import { NotFoundError } from '../lib/errors.js';
import { ToolThrottle } from './throttle.js';
import { cupCatalogId } from '../shared/worldCup.js';
import { WorldCupError, worldCupSummary, worldCupView } from '../services/worldCup.js';

const SONG_ID = z.string().min(1).max(200);
/** Most songs one playlist tool call may carry. */
const MAX_BATCH_SONGS = 500;
const SONG_IDS = z.array(SONG_ID).min(1).max(MAX_BATCH_SONGS);
const VERSION = z.enum(SONG_VERSIONS);

/**
 * Ids as a playlist write can use them: valid ones once each, in first-seen order, plus what was
 * dropped. An id is valid when it can cross devices (the same rule every library write applies).
 */
function checkIds(ids: readonly string[]): { valid: string[]; duplicates: number; invalid: string[] } {
  const seen = new Set<string>();
  const valid: string[] = [];
  const invalid: string[] = [];
  let duplicates = 0;
  for (const id of ids) {
    if (!refForId(id)) {
      if (!invalid.includes(id)) invalid.push(id);
    } else if (seen.has(id)) duplicates += 1;
    else {
      seen.add(id);
      valid.push(id);
    }
  }
  return { valid, duplicates, invalid };
}

/** At most this many ids are echoed back in an error; the count says the rest. */
function listIds(ids: readonly string[]): string {
  return ids.length <= 10 ? ids.join(', ') : `${ids.slice(0, 10).join(', ')} and ${ids.length - 10} more`;
}

function ok(data: unknown): CallToolResult {
  // Compact: every byte here is read by the assistant's model and counted against its context.
  return { content: [{ type: 'text', text: JSON.stringify(data) }] };
}

function fail(message: string): CallToolResult {
  return { content: [{ type: 'text', text: message }], isError: true };
}

function leanSong(song: UnifiedSong) {
  return {
    id: song.id,
    ...(song.source === 'Gaana' ? { cupSongId: cupCatalogId(song) } : {}),
    title: song.title,
    artist: song.artist,
    ...(song.album ? { album: song.album } : {}),
    duration: song.duration,
    ...(song.language ? { language: song.language } : {}),
    artwork: song.artwork
  };
}

/** What a lyrics lookup can use beyond title and artist: the song's ref, album and language. */
function lyricsHints(song: UnifiedSong): SongHints {
  const ref = fromAllegraSong(song);
  return { ...(ref ? { ref } : {}), ...(song.album ? { album: song.album } : {}), ...(song.language ? { language: song.language } : {}) };
}

/** A playlist without its song list: `get_playlist` pages through the songs when they're wanted. */
function playlistSummary(library: LibraryRecord) {
  return {
    id: library.id,
    name: library.name,
    ...(library.description ? { description: library.description } : {}),
    isPublic: library.isPublic,
    songCount: library.songIds.length,
    createdAt: library.createdAt
  };
}

const PLAYLIST_ID = z.string().min(1).max(80);
const MAX_OFFSET = 100_000;
const PAGE = { offset: z.number().int().min(0).max(MAX_OFFSET).optional(), limit: z.number().int().min(1).max(100).optional() };

/** One page of song ids, resolved through the catalog (batched and cached), in the list's order. */
async function songPage(catalog: AppServices['catalog'], ids: readonly string[], offset = 0, limit = 50) {
  const slice = ids.slice(offset, offset + limit);
  const found = new Map((slice.length > 0 ? await catalog.getSongs([...slice]) : []).map((song) => [song.id, song] as const));
  const next = offset + slice.length;
  return {
    total: ids.length,
    offset,
    songs: slice.map((id) => {
      const song = found.get(id);
      return song ? leanSong(song) : { id, unavailable: true };
    }),
    // Never hand out a continuation the schema would refuse.
    ...(next < ids.length && next <= MAX_OFFSET ? { nextOffset: next } : {})
  };
}

/** Total length of a song list in seconds, for the songs the catalog can still resolve; nothing when it can't be read. */
async function durationOf(catalog: AppServices['catalog'], ids: readonly string[]): Promise<{ totalDurationSeconds?: number; resolvedSongs?: number }> {
  if (ids.length === 0) return {};
  try {
    const songs = await catalog.getSongs([...ids]);
    return songs.length > 0 ? { totalDurationSeconds: songs.reduce((sum, song) => sum + song.duration, 0), resolvedSongs: songs.length } : {};
  } catch {
    return {};
  }
}

/** Translation spends a shared daily provider quota; recommendations fan out to the catalog. */
const heavyTools = new ToolThrottle(20, 60_000);
/** One batch search is up to 100 provider searches, so a listener gets a handful a minute. */
const batchSearches = new ToolThrottle(10, 60_000);

/** Read-only tools don't change anything; the assistant can call them without asking. */
const READ = { readOnlyHint: true, openWorldHint: false } as const;
/** Reads that reach outside providers (catalog, lyrics, translation). */
const LOOKUP = { readOnlyHint: true, openWorldHint: true } as const;
/** Writes that a repeat leaves the same (rename, like). */
const WRITE = { readOnlyHint: false, destructiveHint: false, openWorldHint: false } as const;
/** Writes that remove something; hosts such as Claude ask the listener first. */
const DESTRUCTIVE = { readOnlyHint: false, destructiveHint: true, openWorldHint: false } as const;

/**
 * The caller's identity comes from the `Authorization` header the router already verified for
 * this HTTP request (see server.ts) — never from a tool argument, per the MCP authorization spec,
 * since a tool argument would put the credential in the model's own context. Each call still
 * re-reads the user fresh rather than trusting a snapshot taken earlier in the request, and must
 * never throw (hard rule 9 — one bad call can't take the MCP connection down).
 */
function withUser<A>(
  auth: AuthService,
  userId: string,
  handler: (args: A, caller: McpCaller) => Promise<CallToolResult>
): (args: A) => Promise<CallToolResult> {
  return async (args) => {
    try {
      const caller = await loadCaller(auth, userId);
      if (!caller) return fail('Your Allegra session could not be loaded. Start a new session and try again.');
      return await handler(args, caller);
    } catch (error) {
      if (error instanceof WorldCupError) return fail(error.message);
      if (error instanceof NotFoundError) return fail("We couldn't find that.");
      return fail('Something went wrong on the Allegra side. Try again shortly.');
    }
  };
}

/**
 * For tools that only touch the public catalog (search, lyrics): no listener read, so no database
 * round trip. The access token was already verified for this request; a deleted account's token
 * runs out within the hour and can only ever reach public data here.
 */
function safely<A>(handler: (args: A) => Promise<CallToolResult>): (args: A) => Promise<CallToolResult> {
  return async (args) => {
    try {
      return await handler(args);
    } catch {
      return fail('Something went wrong on the Allegra side. Try again shortly.');
    }
  };
}

/**
 * Registers every Allegra tool on a fresh MCP server instance, bound to the one caller the
 * `Authorization` header resolved to for this HTTP request. Called once per stateless request —
 * see server.ts.
 */
export function registerTools(server: McpServer, services: AppServices, userId: string, canControlPlayback: boolean): void {
  const { auth, catalog, lyrics, translation, recommendations, actions, topChart, worldCups } = services;
  if (canControlPlayback) registerConnectTools(server, services, userId);
  const bound = <A>(handler: (args: A, caller: McpCaller) => Promise<CallToolResult>) => withUser(auth, userId, handler);
  const owns = (caller: McpCaller, playlistId: string): LibraryRecord | undefined => caller.user.libraries.find((library) => library.id === playlistId);

  // ── Read ──────────────────────────────────────────────────────────────────

  const cupBound = <A>(handler: (args: A, caller: McpCaller) => Promise<CallToolResult>) =>
    bound<A>((args, caller) => caller.user.isGuest ? Promise.resolve(fail('Sign in to use Music World Cup.')) : handler(args, caller));

  server.registerTool('create_world_cup', {
    description: 'Create a private, ready-to-play Music World Cup for the listener. The same Cup appears on Allegra web and Android. Use 8, 16, 32 or 64 unique catalog song IDs. Use cupSongId for a search result when it has one.',
    inputSchema: { name: z.string().trim().min(1).max(100), description: z.string().trim().max(500).default(''),
      songIds: z.array(SONG_ID).min(8).max(64), matchupMode: z.enum(['random', 'ordered']), seed: z.string().max(120).optional(),
      roundNames: z.array(z.string().trim().min(1).max(60)).min(3).max(6).optional() },
    annotations: { destructiveHint: false, openWorldHint: false }
  }, cupBound(async (args, caller) => ok(worldCupView(await worldCups.createCurated(caller.userId, args)))));
  server.registerTool('list_world_cups', {
    description: 'List your private ready and in-progress Music World Cups, or browse the archive.',
    inputSchema: { archived: z.boolean().optional(), before: z.number().int().positive().optional() },
    annotations: { readOnlyHint: true, openWorldHint: false }
  }, cupBound(async (args, caller) => ok((await worldCups.list(caller.userId, args.archived, args.before)).map(worldCupSummary))));
  server.registerTool('get_world_cup', {
    description: 'Read your private bracket, participants, progress, and current battle.',
    inputSchema: { tournamentId: z.string().uuid() }, annotations: { readOnlyHint: true, openWorldHint: false }
  }, cupBound(async (args, caller) => ok(worldCupView(await worldCups.get(caller.userId, args.tournamentId)))));
  server.registerTool('submit_world_cup_vote', {
    description: 'Cast the vote the listener explicitly selected for this exact battle. Never select a winner yourself. Get the current revision and battle ID first.',
    inputSchema: { tournamentId: z.string().uuid(), battleId: z.string().max(100), winningSongId: SONG_ID,
      revision: z.number().int().nonnegative(), userConfirmed: z.literal(true) },
    annotations: { destructiveHint: true, idempotentHint: true, openWorldHint: false }
  }, cupBound(async (args, caller) => ok(worldCupView(await worldCups.change(caller.userId, args.tournamentId, {
    action: 'vote', battleId: args.battleId, winnerId: args.winningSongId, revision: args.revision
  })))));
  server.registerTool('get_world_cup_results', {
    description: 'Read your private Music World Cup podium and battle results.',
    inputSchema: { tournamentId: z.string().uuid() }, annotations: { readOnlyHint: true, openWorldHint: false }
  }, cupBound(async (args, caller) => {
    const cup = worldCupView(await worldCups.get(caller.userId, args.tournamentId));
    if (cup.status !== 'complete') return fail('Finish the Cup to see the results.');
    return ok({ id: cup.id, name: cup.name, podium: cup.podium, battles: cup.battles, votes: cup.votes });
  }));

  server.registerTool(
    'get_taste_profile',
    { description: "The listener's learned taste: top artists and languages, how many signals fed it, and whether onboarding is done.", inputSchema: {}, annotations: READ },
    bound(async (_args, caller) => ok({ ...tasteSummary(caller.user.taste), worldCup: await worldCups.preference(caller.user) }))
  );

  server.registerTool(
    'get_listening_stats',
    { description: 'Recent listening activity: plays and minutes in the last 7 days, distinct songs in the last 30, plus the current top artists/languages.', inputSchema: {}, annotations: READ },
    bound(async (_args, caller) => ok(summarizeListening(caller.user)))
  );

  server.registerTool(
    'search_catalog',
    {
      description:
        'Search the Allegra music catalog by title, artist, or lyrics fragment for ONE song or a browse. ' +
        'To look up two or more songs, use search_catalog_batch instead: it takes up to 50 queries in one call and says which are matched. ' +
        'For Music World Cup, use cupSongId when present. Optional artist, language and excludeVersions (remix, karaoke, instrumental, ...) re-rank the results; each result says which version it is.',
      inputSchema: {
        query: z.string().min(1).max(200),
        limit: z.number().int().min(1).max(25).optional(),
        artist: z.string().min(1).max(200).optional(),
        language: z.string().min(1).max(40).optional(),
        excludeVersions: z.array(VERSION).max(SONG_VERSIONS.length).optional()
      },
      annotations: LOOKUP
    },
    safely(async (args) => {
      const limit = args.limit ?? 10;
      const refine = args.artist !== undefined || args.language !== undefined || (args.excludeVersions?.length ?? 0) > 0;
      // Plain query/limit callers get the provider's own order, exactly as before.
      const { results } = await catalog.search(args.query, refine ? Math.min(25, limit * 2) : limit, 0);
      if (!refine) return ok(results.map((song) => ({ ...leanSong(song), version: detectVersion(song.title) })));
      const ranked = rankCandidates({ query: args.query, artist: args.artist, language: args.language, excludeVersions: args.excludeVersions }, results);
      return ok(ranked.slice(0, limit).map((entry) => ({ ...leanSong(entry.candidate), version: entry.version })));
    })
  );

  server.registerTool(
    'search_catalog_batch',
    {
      description:
        'Look up many songs in ONE call (up to 50). Prefer this over repeated search_catalog calls whenever you need two or more songs, ' +
        'for example to build a playlist: send every song as {title, artist} (or a free-text query) and get back, per query in the same order, ' +
        'status matched | ambiguous | unmatched | error, the best song and a few alternatives. Each song carries id, duration in seconds, version ' +
        '(original, remix, karaoke, ...) and a confidence from 0 to 1. Only use ids from status "matched" (or pick one from an "ambiguous" list yourself); ' +
        'an "unmatched" query means the catalog has no convincing song, so leave it out or ask rather than substituting another one. ' +
        'For Music World Cup, use cupSongId when present. releaseYear is accepted but the catalog does not store release years, so it is not used.',
      inputSchema: {
        queries: z
          .array(
            z.object({
              queryId: z.string().max(80).optional(),
              query: z.string().min(1).max(200).optional(),
              title: z.string().min(1).max(200).optional(),
              artist: z.string().min(1).max(200).optional(),
              album: z.string().min(1).max(200).optional()
            })
          )
          .min(1)
          .max(50),
        language: z.string().min(1).max(40).optional(),
        releaseYear: z.number().int().min(1900).max(2100).optional(),
        excludeVersions: z.array(VERSION).max(SONG_VERSIONS.length).optional(),
        limitPerQuery: z.number().int().min(1).max(5).optional()
      },
      annotations: LOOKUP
    },
    safely(async (args) => {
      const empty = args.queries.flatMap((query, index) => (query.query || query.title ? [] : [index]));
      if (empty.length > 0) return fail(`Each query needs a "query" or a "title". Missing at position ${empty.join(', ')}.`);
      if (!batchSearches.take(userId)) return fail('Too many batch searches in a minute. Try again shortly.');
      const { summary, results } = await searchBatch(catalog, args.queries, {
        language: args.language,
        excludeVersions: args.excludeVersions,
        limitPerQuery: args.limitPerQuery ?? 3
      });
      return ok({ ...summary, ...(args.releaseYear !== undefined ? { releaseYearIgnored: true } : {}), results });
    })
  );

  server.registerTool(
    'discover_music',
    {
      description:
        'What is popular right now. category "top_songs" is a country’s most-played songs chart (Apple’s public chart), each song found in the Allegra catalog, in chart order. ' +
        'Returns the source, when the chart was last updated and when it was fetched. This is the only discovery category with real data behind it: ' +
        'for new releases or a genre, use search_catalog_batch.',
      inputSchema: { category: z.enum(['top_songs']), country: z.string().regex(/^[A-Za-z]{2}$/).optional() },
      annotations: LOOKUP
    },
    safely(async (args) => {
      const country = (args.country ?? 'IN').toUpperCase();
      const chart = await topChart.get(country);
      if (!chart.available) return fail('The chart for that country is not available right now.');
      return ok({
        category: args.category,
        country,
        source: 'Apple Music most-played chart (public RSS), matched to the Allegra catalog',
        chartUpdatedAt: chart.updatedAt,
        fetchedAt: new Date().toISOString(),
        songs: chart.songs.map((song) => ({
          id: song.id,
          title: song.title,
          artist: song.artist,
          ...(song.album ? { album: song.album } : {}),
          ...(song.language ? { language: song.language } : {}),
          duration: song.duration
        }))
      });
    })
  );

  server.registerTool(
    'get_lyrics',
    {
      description: 'Fetch lyrics (synced when available) for a song already known to Allegra by its song id.',
      inputSchema: { songId: SONG_ID, syncedOnly: z.boolean().optional() },
      annotations: LOOKUP
    },
    safely(async (args) => {
      const [song] = await catalog.getSongs([args.songId]);
      if (!song) return fail("Couldn't find that song.");
      const payload = await lyrics.find(song.title, song.artist, song.duration, args.syncedOnly ?? false, lyricsHints(song));
      if (!payload) return fail('No lyrics found for this song.');
      return ok(payload);
    })
  );

  server.registerTool(
    'translate_lyrics',
    {
      description: 'Translate a song’s lyrics into another language, preserving meaning and line breaks.',
      inputSchema: { songId: SONG_ID, targetLanguage: z.string().min(1).max(40).optional() },
      annotations: LOOKUP
    },
    safely(async (args) => {
      if (!translation.isAvailable) return fail('Translation is not available right now.');
      if (!heavyTools.take(userId)) return fail('Too many translations in a minute. Try again shortly.');
      const [song] = await catalog.getSongs([args.songId]);
      if (!song) return fail("Couldn't find that song.");
      const payload = await lyrics.find(song.title, song.artist, song.duration, false, lyricsHints(song));
      if (!payload || payload.lines.length === 0) return fail('No lyrics to translate for this song.');
      const result = await translation.translate(payload.lines, song.title, song.artist, args.targetLanguage ?? 'English', song.language);
      if (!result) return fail('Could not translate this song right now.');
      return ok(result);
    })
  );

  server.registerTool(
    'get_recommendations',
    { description: "Songs to try next, reasoned from the listener's likes, recent plays, and learned taste.", inputSchema: {}, annotations: LOOKUP },
    bound(async (_args, caller) => {
      if (!recommendations.isAvailable) return fail('Recommendations are not available right now.');
      if (!heavyTools.take(userId)) return fail('Too many recommendation requests in a minute. Try again shortly.');
      const { context, excludeIds, excludeSongs } = await buildRecommendationInput(catalog, caller.user);
      const priority = await worldCups.preference(caller.user).catch(() => null);
      if (priority && priority.comparisons >= 3) {
        const mix = await recommendations.worldCupMix(context, excludeIds, excludeSongs, priority);
        if (mix) return ok({ reasoning: 'Based on listening, likes, and your World Cup picks.', songs: mix.songs.map(leanSong) });
      }
      const result = await recommendations.recommend(context, excludeIds, excludeSongs);
      if (!result) return fail('Not enough listening history yet for a recommendation.');
      return ok({ reasoning: result.reasoning, songs: result.songs.map(leanSong) });
    })
  );

  server.registerTool(
    'list_playlists',
    { description: "The listener's playlists (Allegra calls them libraries): id, name, visibility and how many songs. Use get_playlist for the songs.", inputSchema: {}, annotations: READ },
    bound(async (_args, caller) => ok(caller.user.libraries.map(playlistSummary)))
  );

  server.registerTool(
    'get_playlist',
    {
      description: 'The songs in one of the listener’s playlists, in order, a page at a time (default 50, at most 100). Follow nextOffset for more.',
      inputSchema: { playlistId: PLAYLIST_ID, ...PAGE },
      annotations: READ
    },
    bound(async (args, caller) => {
      const library = owns(caller, args.playlistId);
      if (!library) return fail("Couldn't find that playlist.");
      return ok({ ...playlistSummary(library), ...(await songPage(catalog, library.songIds, args.offset, args.limit)) });
    })
  );

  server.registerTool(
    'get_liked_songs',
    {
      description: 'The listener’s liked songs, in the order Allegra keeps them, a page at a time (default 50, at most 100). Follow nextOffset for more.',
      inputSchema: PAGE,
      annotations: READ
    },
    bound(async (args, caller) => ok(await songPage(catalog, caller.user.likedSongIds, args.offset, args.limit)))
  );

  // ── Write ─────────────────────────────────────────────────────────────────
  // Every write goes through UserActions, the same library operations the apps send, so it reaches
  // the listener's other devices (LuvLyrics included) through the normal library sync.

  server.registerTool(
    'create_playlist',
    {
      description:
        'Create a playlist in the listener’s library. Pass songIds (ids from search_catalog_batch, up to 500) to create and fill it in ONE call, in that order; ' +
        'repeated ids are added once. Without songIds the playlist is empty. If any id is invalid nothing is created and the invalid ids are listed ' +
        '(set skipInvalid to add the valid ones anyway). The playlist is private unless isPublic is true. Returns the playlist, counts, total length in seconds and its app path.',
      inputSchema: {
        name: z.string().min(1).max(100),
        description: z.string().max(500).optional(),
        isPublic: z.boolean().optional(),
        songIds: SONG_IDS.optional(),
        skipInvalid: z.boolean().optional()
      },
      annotations: { ...WRITE, idempotentHint: false }
    },
    bound(async (args, caller) => {
      if (!args.name.trim()) return fail('Give the playlist a name.');
      const requested = args.songIds ?? [];
      const { valid, duplicates, invalid } = checkIds(requested);
      if (invalid.length > 0 && !args.skipInvalid) {
        return fail(`Nothing was created: ${invalid.length} song id${invalid.length === 1 ? ' is' : 's are'} invalid (${listIds(invalid)}). Fix them, or set skipInvalid to add only the valid ones.`);
      }
      const library = await actions.createPlaylist(
        caller.user,
        {
          name: args.name,
          ...(args.description ? { description: args.description } : {}),
          ...(args.isPublic !== undefined ? { isPublic: args.isPublic } : {})
        },
        valid
      );
      return ok({
        ...playlistSummary(library),
        path: `/playlist/${encodeURIComponent(library.id)}`,
        requested: requested.length,
        added: library.songIds.length,
        duplicates,
        invalid: invalid.length,
        ...(invalid.length > 0 ? { invalidIds: invalid } : {}),
        ...(await durationOf(catalog, library.songIds))
      });
    })
  );

  server.registerTool(
    'update_playlist',
    {
      description:
        'Change a playlist’s name, description (empty clears it) and/or visibility in one call. Only the fields you pass change. ' +
        'isPublic true makes the playlist public: only set it when the listener asked.',
      inputSchema: {
        playlistId: PLAYLIST_ID,
        name: z.string().min(1).max(100).optional(),
        description: z.string().max(500).optional(),
        isPublic: z.boolean().optional()
      },
      annotations: { ...WRITE, idempotentHint: true }
    },
    bound(async (args, caller) => {
      if (!owns(caller, args.playlistId)) return fail("Couldn't find that playlist.");
      if (args.name === undefined && args.description === undefined && args.isPublic === undefined) return fail('Pass a name, description or isPublic to change.');
      if (args.name !== undefined && !args.name.trim()) return fail('Give the playlist a name.');
      const library = await actions.updatePlaylist(caller.user, args.playlistId, {
        ...(args.name !== undefined ? { name: args.name } : {}),
        ...(args.description !== undefined ? { description: args.description.trim() || null } : {}),
        ...(args.isPublic !== undefined ? { isPublic: args.isPublic } : {})
      });
      return ok(playlistSummary(library));
    })
  );

  server.registerTool(
    'rename_playlist',
    {
      description: 'Rename one of the listener’s playlists, and optionally change its description (an empty description clears it).',
      inputSchema: { playlistId: PLAYLIST_ID, name: z.string().min(1).max(100), description: z.string().max(500).optional() },
      annotations: { ...WRITE, idempotentHint: true }
    },
    bound(async (args, caller) => {
      if (!owns(caller, args.playlistId)) return fail("Couldn't find that playlist.");
      if (!args.name.trim()) return fail('Give the playlist a name.');
      const library = await actions.updatePlaylist(caller.user, args.playlistId, {
        name: args.name,
        ...(args.description !== undefined ? { description: args.description.trim() || null } : {})
      });
      return ok(playlistSummary(library));
    })
  );

  server.registerTool(
    'delete_playlist',
    {
      description: 'Delete one of the listener’s playlists, on every device. The songs themselves stay in the catalog and in Liked Songs. Confirm with the listener first.',
      inputSchema: { playlistId: PLAYLIST_ID },
      annotations: { ...DESTRUCTIVE, idempotentHint: true }
    },
    bound(async (args, caller) => {
      const library = owns(caller, args.playlistId);
      if (!library) return fail("Couldn't find that playlist.");
      await actions.deletePlaylist(caller.user, library.id);
      return ok({ deleted: true, id: library.id, name: library.name });
    })
  );

  server.registerTool(
    'add_song_to_playlist',
    {
      description: 'Add ONE song to one of the listener’s existing playlists. For two or more songs use add_songs_to_playlist (one call, keeps order).',
      inputSchema: { playlistId: PLAYLIST_ID, songId: SONG_ID },
      annotations: { ...WRITE, idempotentHint: true }
    },
    bound(async (args, caller) => {
      if (!owns(caller, args.playlistId)) return fail("Couldn't find that playlist.");
      if (!refForId(args.songId)) return fail("Couldn't find that song.");
      return ok(playlistSummary(await actions.addToPlaylist(caller.user, args.playlistId, args.songId)));
    })
  );

  server.registerTool(
    'remove_song_from_playlist',
    {
      description: 'Remove ONE song from one of the listener’s playlists. For several songs use remove_songs_from_playlist.',
      inputSchema: { playlistId: PLAYLIST_ID, songId: SONG_ID },
      annotations: { ...DESTRUCTIVE, idempotentHint: true }
    },
    bound(async (args, caller) => {
      const library = owns(caller, args.playlistId);
      if (!library) return fail("Couldn't find that playlist.");
      if (!library.songIds.includes(args.songId)) return fail("That song isn't in this playlist.");
      return ok(playlistSummary(await actions.removeFromPlaylist(caller.user, library.id, args.songId)));
    })
  );

  server.registerTool(
    'add_songs_to_playlist',
    {
      description:
        'Add many songs (up to 500) to one of the listener’s playlists in ONE call, keeping the order you give. Songs already in the playlist and repeated ids are skipped. ' +
        'position is "end" (default), "start", or a 0-based index where the first new song goes. Invalid ids are reported and skipped; the valid ones are still added.',
      inputSchema: { playlistId: PLAYLIST_ID, songIds: SONG_IDS, position: z.union([z.enum(['end', 'start']), z.number().int().min(0).max(MAX_OFFSET)]).optional() },
      annotations: { ...WRITE, idempotentHint: true }
    },
    bound(async (args, caller) => {
      if (!owns(caller, args.playlistId)) return fail("Couldn't find that playlist.");
      const { valid, duplicates, invalid } = checkIds(args.songIds);
      if (valid.length === 0) return fail(`Nothing was added: no valid song ids${invalid.length > 0 ? ` (invalid: ${listIds(invalid)})` : ''}.`);
      const result = await actions.addManyToPlaylist(caller.user, args.playlistId, valid, args.position ?? 'end');
      return ok({
        ...playlistSummary(result.library),
        requested: args.songIds.length,
        added: result.added.length,
        alreadyInPlaylist: result.alreadyPresent.length,
        duplicates,
        invalid: invalid.length,
        ...(invalid.length > 0 ? { invalidIds: invalid } : {}),
        ...(result.superseded > 0 ? { conflicts: result.superseded } : {})
      });
    })
  );

  server.registerTool(
    'remove_songs_from_playlist',
    {
      description:
        'Remove many songs from one of the listener’s playlists in ONE call. Only listed songs that are in the playlist are removed; the rest keep their order. ' +
        'Songs that were not in it come back as notFound. Confirm with the listener before removing many songs.',
      inputSchema: { playlistId: PLAYLIST_ID, songIds: SONG_IDS },
      annotations: { ...DESTRUCTIVE, idempotentHint: true }
    },
    bound(async (args, caller) => {
      if (!owns(caller, args.playlistId)) return fail("Couldn't find that playlist.");
      const result = await actions.removeManyFromPlaylist(caller.user, args.playlistId, args.songIds);
      return ok({ ...playlistSummary(result.library), removed: result.removed.length, notFound: result.notFound });
    })
  );

  server.registerTool(
    'reorder_playlist',
    {
      description:
        'Put a playlist in a new order. songIds must be every song currently in the playlist, each exactly once, in the order you want (read it with get_playlist first); ' +
        'if the playlist changed since you read it the call fails before anything moves. expectedSongCount, if given, must match the playlist’s current size.',
      inputSchema: { playlistId: PLAYLIST_ID, songIds: z.array(SONG_ID).min(1).max(5000), expectedSongCount: z.number().int().min(0).max(100_000).optional() },
      annotations: { ...WRITE, idempotentHint: true }
    },
    bound(async (args, caller) => {
      const library = owns(caller, args.playlistId);
      if (!library) return fail("Couldn't find that playlist.");
      if (args.expectedSongCount !== undefined && args.expectedSongCount !== library.songIds.length) {
        return fail(`The playlist has ${library.songIds.length} songs now, not ${args.expectedSongCount}. Read it again with get_playlist and retry.`);
      }
      const wanted = new Set(args.songIds);
      const current = new Set(library.songIds);
      const missing = library.songIds.filter((id) => !wanted.has(id));
      const unknown = args.songIds.filter((id) => !current.has(id));
      if (wanted.size !== args.songIds.length || missing.length > 0 || unknown.length > 0 || args.songIds.length !== library.songIds.length) {
        const parts = [
          wanted.size !== args.songIds.length ? 'some ids are repeated' : '',
          missing.length > 0 ? `${missing.length} playlist songs are missing from your list (${listIds(missing)})` : '',
          unknown.length > 0 ? `${unknown.length} ids are not in the playlist (${listIds(unknown)})` : ''
        ].filter(Boolean);
        return fail(`Nothing was changed: songIds must list every song in the playlist exactly once; ${parts.join('; ')}. Read it again with get_playlist and retry.`);
      }
      const result = await actions.reorderPlaylist(caller.user, library.id, args.songIds);
      if (result.superseded > 0) return fail('The playlist was changed by another device while reordering. Read it again with get_playlist and retry.');
      return ok({ ...playlistSummary(result.library), reordered: true });
    })
  );

  server.registerTool(
    'share_playlist',
    {
      description: 'Create (or fetch the existing) share link for one of the listener’s playlists. This makes the playlist public.',
      inputSchema: { playlistId: PLAYLIST_ID },
      annotations: { ...WRITE, idempotentHint: true, openWorldHint: true }
    },
    bound(async (args, caller) => {
      if (!owns(caller, args.playlistId)) return fail("Couldn't find that playlist.");
      const { code } = await actions.share(caller.user, args.playlistId);
      return ok({ code, path: `/shared/${code}` });
    })
  );

  server.registerTool(
    'record_feedback',
    {
      description: 'Record a like, unlike, or skip for a song. Feeds the same taste model as playing the song in the app.',
      inputSchema: { songId: SONG_ID, action: z.enum(['like', 'unlike', 'skip']) },
      annotations: { ...WRITE, idempotentHint: false }
    },
    bound(async (args, caller) => {
      if (args.action === 'skip') {
        await actions.skipped(caller.user, args.songId);
        return ok({ songId: args.songId, action: args.action });
      }
      if (!refForId(args.songId)) return fail("Couldn't find that song.");
      const liking = args.action === 'like';
      if (liking) await actions.like(caller.user, args.songId);
      else await actions.unlike(caller.user, args.songId);
      return ok({ songId: args.songId, action: args.action, liked: liking });
    })
  );

  server.registerTool(
    'log_listen',
    {
      description: 'Log how many seconds of a song were actually listened to. Mostly-heard counts as a vote for it; a few seconds counts against it — the same formula the player uses.',
      inputSchema: { songId: SONG_ID, playedSeconds: z.number().min(0).max(3600) },
      annotations: { ...WRITE, idempotentHint: false }
    },
    bound(async (args, caller) => ok(tasteSummary((await actions.listened(caller.user, args.songId, args.playedSeconds)).taste)))
  );
}
