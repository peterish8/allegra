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
import { WorldCupError, worldCupSummary, worldCupView } from '../services/worldCup.js';
import { NotFoundError } from '../lib/errors.js';

const SONG_ID = z.string().min(1).max(200);

function ok(data: unknown): CallToolResult {
  return { content: [{ type: 'text', text: JSON.stringify(data, null, 2) }] };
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

function librarySummary(library: LibraryRecord) {
  return {
    id: library.id,
    name: library.name,
    ...(library.description ? { description: library.description } : {}),
    isPublic: library.isPublic,
    songIds: library.songIds,
    createdAt: library.createdAt
  };
}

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
      if (error instanceof NotFoundError) return fail("We couldn't find that Cup.");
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
  const { auth, catalog, lyrics, translation, recommendations, actions, worldCups } = services;
  const bound = <A>(handler: (args: A, caller: McpCaller) => Promise<CallToolResult>) => withUser(auth, userId, handler);
  const cupBound = <A>(handler: (args: A, caller: McpCaller) => Promise<CallToolResult>) =>
    bound<A>((args, caller) => caller.user.isGuest ? Promise.resolve(fail('Sign in to use Music World Cup.')) : handler(args, caller));

  server.registerTool('create_world_cup', {
    description: 'Create a private, ready-to-play Music World Cup for the listener. The same Cup appears on Allegra web and Android. Use 8, 16, 32 or 64 unique catalog song IDs.',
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
    { description: "The listener's learned taste: top artists and languages, how many signals fed it, and whether onboarding is done.", inputSchema: {} },
    bound(async (_args, caller) => {
      const { comparisons, artists, languages, songs } = await worldCups.preference(caller.user);
      return ok({ ...tasteSummary(caller.user.taste), worldCup: { comparisons, artists, languages,
        songs: songs.map(({ song, weight }) => ({ id: song.id, title: song.title, artist: song.artist, weight })) } });
    })
  );

  server.registerTool(
    'get_listening_stats',
    { description: 'Recent listening activity: plays and minutes in the last 7 days, distinct songs in the last 30, plus the current top artists/languages.', inputSchema: {} },
    bound(async (_args, caller) => ok(summarizeListening(caller.user)))
  );

  server.registerTool('list_liked_songs', {
    description: 'Read a bounded page of the listener’s liked songs and resolve their catalog details. Useful for curating a Cup or playlist.',
    inputSchema: { limit: z.number().int().min(1).max(25).default(20), offset: z.number().int().min(0).max(10000).default(0) },
    annotations: { readOnlyHint: true }
  }, bound(async (args, caller) => {
    const ids = caller.user.likedSongIds.slice(args.offset, args.offset + args.limit);
    const songs = await catalog.getSongs(ids);
    return ok({ songs: songs.map(leanSong), nextOffset: args.offset + ids.length < caller.user.likedSongIds.length
      ? args.offset + ids.length : null });
  }));

  server.registerTool(
    'search_catalog',
    {
      description: 'Search the Allegra music catalog by title, artist, or lyrics fragment.',
      inputSchema: { query: z.string().min(1).max(200), limit: z.number().int().min(1).max(25).optional() }
    },
    bound(async (args) => {
      const { results } = await catalog.search(args.query, args.limit ?? 10, 0);
      return ok(results.map(leanSong));
    })
  );

  server.registerTool(
    'get_lyrics',
    {
      description: 'Fetch lyrics (synced when available) for a song already known to Allegra by its song id.',
      inputSchema: { songId: SONG_ID, syncedOnly: z.boolean().optional() }
    },
    bound(async (args) => {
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
      inputSchema: { songId: SONG_ID, targetLanguage: z.string().min(1).max(40).optional() }
    },
    bound(async (args) => {
      if (!translation.isAvailable) return fail('Translation is not available right now.');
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
    { description: "Songs to try next, reasoned from the listener's likes, recent plays, and learned taste.", inputSchema: {} },
    bound(async (_args, caller) => {
      if (!recommendations.isAvailable) return fail('Recommendations are not available right now.');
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
    { description: "The listener's playlists (Allegra calls them libraries): name, visibility, and song ids.", inputSchema: {} },
    bound(async (_args, caller) => ok(caller.user.libraries.map(librarySummary)))
  );

  server.registerTool(
    'create_playlist',
    {
      description: 'Create a new, empty playlist in the listener’s library.',
      inputSchema: { name: z.string().min(1).max(100), description: z.string().max(500).optional(), isPublic: z.boolean().optional() }
    },
    bound(async (args, caller) => {
      if (!args.name.trim()) return fail('Give the playlist a name.');
      const library = await actions.createPlaylist(caller.user, {
        name: args.name,
        ...(args.description ? { description: args.description } : {}),
        ...(args.isPublic !== undefined ? { isPublic: args.isPublic } : {})
      });
      return ok(librarySummary(library));
    })
  );

  server.registerTool(
    'add_song_to_playlist',
    {
      description: 'Add a song to one of the listener’s existing playlists.',
      inputSchema: { playlistId: z.string().min(1).max(80), songId: SONG_ID }
    },
    bound(async (args, caller) => {
      if (!caller.user.libraries.some((library) => library.id === args.playlistId)) return fail("Couldn't find that playlist.");
      if (!refForId(args.songId)) return fail("Couldn't find that song.");
      return ok(librarySummary(await actions.addToPlaylist(caller.user, args.playlistId, args.songId)));
    })
  );

  server.registerTool(
    'share_playlist',
    { description: 'Create (or fetch the existing) share link for one of the listener’s playlists. This makes the playlist public.', inputSchema: { playlistId: z.string().min(1).max(80) } },
    bound(async (args, caller) => {
      if (!caller.user.libraries.some((library) => library.id === args.playlistId)) return fail("Couldn't find that playlist.");
      const { code } = await actions.share(caller.user, args.playlistId);
      return ok({ code, path: `#shared/${code}` });
    })
  );

  server.registerTool(
    'record_feedback',
    {
      description: 'Record a like, unlike, or skip for a song. Feeds the same taste model as playing the song in the app.',
      inputSchema: { songId: SONG_ID, action: z.enum(['like', 'unlike', 'skip']) }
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
      inputSchema: { songId: SONG_ID, playedSeconds: z.number().min(0).max(3600) }
    },
    bound(async (args, caller) => ok(tasteSummary((await actions.listened(caller.user, args.songId, args.playedSeconds)).taste)))
  );
}
