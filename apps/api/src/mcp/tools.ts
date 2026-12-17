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
import { loadCaller, type McpCaller } from './context.js';
import { summarizeListening } from './stats.js';
import { ToolThrottle } from './throttle.js';

const SONG_ID = z.string().min(1).max(200);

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

/** Translation spends a shared daily provider quota; recommendations fan out to the catalog. */
const heavyTools = new ToolThrottle(20, 60_000);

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
    } catch {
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
export function registerTools(server: McpServer, services: AppServices, userId: string): void {
  const { auth, catalog, lyrics, translation, recommendations, actions } = services;
  const bound = <A>(handler: (args: A, caller: McpCaller) => Promise<CallToolResult>) => withUser(auth, userId, handler);
  const owns = (caller: McpCaller, playlistId: string): LibraryRecord | undefined => caller.user.libraries.find((library) => library.id === playlistId);

  // ── Read ──────────────────────────────────────────────────────────────────

  server.registerTool(
    'get_taste_profile',
    { description: "The listener's learned taste: top artists and languages, how many signals fed it, and whether onboarding is done.", inputSchema: {}, annotations: READ },
    bound(async (_args, caller) => ok(tasteSummary(caller.user.taste)))
  );

  server.registerTool(
    'get_listening_stats',
    { description: 'Recent listening activity: plays and minutes in the last 7 days, distinct songs in the last 30, plus the current top artists/languages.', inputSchema: {}, annotations: READ },
    bound(async (_args, caller) => ok(summarizeListening(caller.user)))
  );

  server.registerTool(
    'search_catalog',
    {
      description: 'Search the Allegra music catalog by title, artist, or lyrics fragment.',
      inputSchema: { query: z.string().min(1).max(200), limit: z.number().int().min(1).max(25).optional() },
      annotations: LOOKUP
    },
    safely(async (args) => {
      const { results } = await catalog.search(args.query, args.limit ?? 10, 0);
      return ok(results.map(leanSong));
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
      description: 'Create a new, empty playlist in the listener’s library. Add songs with add_song_to_playlist.',
      inputSchema: { name: z.string().min(1).max(100), description: z.string().max(500).optional(), isPublic: z.boolean().optional() },
      annotations: { ...WRITE, idempotentHint: false }
    },
    bound(async (args, caller) => {
      if (!args.name.trim()) return fail('Give the playlist a name.');
      const library = await actions.createPlaylist(caller.user, {
        name: args.name,
        ...(args.description ? { description: args.description } : {}),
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
      description: 'Add a song to one of the listener’s existing playlists.',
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
      description: 'Remove a song from one of the listener’s playlists.',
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
