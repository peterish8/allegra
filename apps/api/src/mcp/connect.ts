import { randomUUID } from 'node:crypto';
import { setTimeout as delay } from 'node:timers/promises';
import type { McpServer } from '@modelcontextprotocol/sdk/server/mcp.js';
import type { CallToolResult } from '@modelcontextprotocol/sdk/types.js';
import { z } from 'zod';

import type { ConvexGateway } from '../db/convexGateway.js';
import type { AppServices } from '../services.js';
import { fromAllegraSong, parseSongRef } from '../shared/songRef.js';
import type { UnifiedSong } from '../types.js';
import { radioTaste } from '../services/radio.js';
import { userLanguages } from '../services/recommendationContext.js';
import { mapBounded, searchBatch } from './batch.js';
import { loadCaller } from './context.js';

const repeat = z.enum(['off', 'all', 'one']);
const song = z.object({
  ref: z.string(), title: z.string(), artist: z.string(), album: z.string().optional(),
  artwork: z.string(), duration: z.number()
});
const stateSchema = z.object({
  activeDeviceId: z.string().optional(),
  song: song.optional(),
  queue: z.array(song),
  isPlaying: z.boolean(),
  positionSec: z.number(),
  positionAt: z.number(),
  volume: z.number(),
  shuffle: z.boolean(),
  repeat,
  ownershipEpoch: z.number(),
  rev: z.number()
}).nullable();
type PlayerState = z.infer<typeof stateSchema>;
const devicesSchema = z.array(z.object({
  deviceId: z.string(), name: z.string(), kind: z.enum(['web', 'android', 'ios']),
  isOnline: z.boolean(), isActive: z.boolean(), canPlay: z.boolean(), protocolVersion: z.number()
}));
const receiptSchema = z.object({ commandId: z.string() });
const outcomeSchema = z.discriminatedUnion('status', [
  z.object({ status: z.literal('pending') }),
  z.object({ status: z.literal('failed'), errorCode: z.string().optional() }),
  z.object({ status: z.literal('done'), state: stateSchema })
]).nullable();
const read = { readOnlyHint: true, openWorldHint: false } as const;
const write = { readOnlyHint: false, destructiveHint: false, idempotentHint: false, openWorldHint: false } as const;
const ACK_BUDGET_MS = 4_500;
const QUEUE_LIMIT = 50;
const songId = z.string().trim().min(1).max(200);
const queueIndex = z.number().int().min(0).max(QUEUE_LIMIT - 1);

const messages: Readonly<Record<string, string>> = {
  offline: 'That device is offline. Open Allegra on it and try again.',
  update_required: 'Update Allegra on the target device to use this control.',
  target_cannot_play: 'That device cannot play right now.',
  cannot_play: 'That device cannot play right now.',
  player_state_missing: 'Start playing a song in Allegra first.',
  device_not_registered: 'That device is no longer registered. Refresh the device list.',
  device_owned_by_another_account: 'That device is unavailable on your account.',
  target_not_active: 'Playback moved to another device. Refresh what is playing before trying again.',
  stale_ownership: 'Playback moved to another device. Refresh what is playing before trying again.',
  superseded: 'Playback moved to another device before the command finished.',
  needs_gesture: 'Tap play on the target device to allow playback.',
  not_found: 'The target device could not load that song.',
  owner_unreachable: 'The device that was playing did not respond to the transfer.',
  expired: 'The device did not run the command in time.',
  command_expired: 'The device did not run the command in time.',
  rate_limited: 'Too many playback commands. Try again shortly.'
};
const errorSchema = z.object({ data: z.object({ code: z.string() }) });
const unknownOutcome = 'The device did not confirm the command in time. Check what is playing before trying again.';

function result(value: unknown): CallToolResult {
  return { content: [{ type: 'text', text: JSON.stringify(value) }] };
}

function failure(message: string): CallToolResult {
  return { isError: true, content: [{ type: 'text', text: message }] };
}

function messageFor(code: string | undefined, fallback: string): string {
  return code && Object.hasOwn(messages, code) ? messages[code] ?? fallback : fallback;
}

function nowPlaying(state: PlayerState) {
  if (!state) return null;
  const elapsed = state.isPlaying ? Math.max(0, Date.now() - state.positionAt) / 1000 : 0;
  return {
    song: state.song ?? null,
    positionSeconds: Math.min(state.song?.duration || Infinity, state.positionSec + elapsed),
    isPlaying: state.isPlaying,
    deviceId: state.activeDeviceId ?? null,
    volume: state.volume,
    shuffle: state.shuffle,
    repeat: state.repeat
  };
}

function queueView(state: PlayerState) {
  return {
    deviceId: state?.activeDeviceId ?? null,
    current: state?.song ?? null,
    songs: state?.queue.map((track, index) => ({ ...track, index })) ?? []
  };
}

function snapshotsOf(songs: readonly UnifiedSong[]): z.infer<typeof song>[] {
  const snapshots = new Map<string, z.infer<typeof song>>();
  for (const track of songs) {
    const ref = fromAllegraSong(track);
    if (!ref || snapshots.has(ref)) continue;
    const cover = URL.canParse(track.artwork) ? new URL(track.artwork) : null;
    const artwork = cover?.protocol === 'https:' && !cover.username && !cover.password && cover.href.length <= 2048
      ? cover.href : '';
    snapshots.set(ref, {
      ref, title: track.title, artist: track.artist, ...(track.album ? { album: track.album } : {}),
      duration: Math.max(0, track.duration), artwork
    });
  }
  return [...snapshots.values()];
}

/** Fisher–Yates, with an optional explicitly selected track kept first. */
function shuffled<T>(items: readonly T[], firstIndex?: number): T[] {
  const rest = [...items];
  const first = firstIndex === undefined ? [] : rest.splice(firstIndex, 1);
  for (let i = rest.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [rest[i], rest[j]] = [rest[j]!, rest[i]!];
  }
  return [...first, ...rest];
}

/** All calls share the budget even if one gateway response stalls. */
async function withinDeadline<T>(deadline: number, run: () => Promise<T>): Promise<T> {
  const remaining = deadline - performance.now();
  if (remaining <= 0) throw new Error('Connect wait timed out');
  let timer: ReturnType<typeof setTimeout> | undefined;
  try {
    return await Promise.race([
      run(),
      new Promise<never>((_resolve, reject) => {
        timer = setTimeout(() => reject(new Error('Connect wait timed out')), remaining);
      })
    ]);
  } finally {
    clearTimeout(timer);
  }
}

export type McpConnectGateway = Pick<ConvexGateway, 'query' | 'mutation'>;

export function registerConnectTools(server: McpServer, services: AppServices, userId: string): void {
  const identity = { userId };
  const gateway = services.connectGateway;
  const readState = (connect: McpConnectGateway) =>
    connect.query('connect:mcpState', identity).then((value) => stateSchema.parse(value));
  const list = (connect: McpConnectGateway) =>
    connect.query('connect:mcpDevices', identity).then((value) => devicesSchema.parse(value));

  const guarded = <A>(handler: (args: A, connect: McpConnectGateway) => Promise<CallToolResult>) =>
    async (args: A): Promise<CallToolResult> => {
      if (!gateway) return failure('Realtime playback control is unavailable for this Allegra server.');
      try {
        return await handler(args, gateway);
      } catch (error) {
        const parsed = errorSchema.safeParse(error);
        return failure(messageFor(parsed.data?.data.code, 'Allegra could not reach Connect. Try again shortly.'));
      }
    };

  async function send(connect: McpConnectGateway, kind: string, args?: Record<string, unknown>, destination?: string) {
    const deadline = performance.now() + ACK_BUDGET_MS;
    const target = { ...identity, requestId: randomUUID() };
    const mutation = destination ? 'connect:mcpTransfer' : 'connect:mcpSend';
    let backoff = 75;
    try {
      const { commandId } = await withinDeadline(deadline, async () =>
        receiptSchema.parse(await connect.mutation(mutation, destination
          ? { ...target, targetDeviceId: destination }
          : { ...target, kind, ...(args ? { args } : {}) }
        ))
      );
      while (performance.now() < deadline) {
        const outcome = await withinDeadline(deadline, async () =>
          outcomeSchema.parse(await connect.query('connect:mcpOutcome', { ...identity, commandId }))
        );
        if (outcome?.status === 'done') {
          const state = kind.startsWith('queue_') ? queueView(outcome.state) : { nowPlaying: nowPlaying(outcome.state) };
          return result({ commandId, ...state });
        }
        if (outcome?.status === 'failed') return failure(messageFor(outcome.errorCode, 'The device could not complete the command.'));
        if (!outcome) break;
        await delay(Math.max(0, Math.min(backoff, deadline - performance.now())));
        backoff = Math.min(500, backoff * 2);
      }
    } catch (error) {
      const parsed = errorSchema.safeParse(error);
      if (parsed.success) throw error;
    }
    return failure(unknownOutcome);
  }

  server.registerTool('get_now_playing', {
    description: 'Read the current track, estimated playback position, device and playback settings.',
    inputSchema: {}, annotations: read
  }, guarded(async (_args, connect) => {
    const [state, devices] = await Promise.all([readState(connect), list(connect)]);
    return result({ nowPlaying: nowPlaying(state), device: devices.find((device) => device.deviceId === state?.activeDeviceId) ?? null });
  }));

  server.registerTool('list_devices', {
    description: 'List online Allegra devices and the active device, if it is offline.',
    inputSchema: {}, annotations: read
  }, guarded(async (_args, connect) => result(await list(connect))));

  server.registerTool('transfer_playback', {
    description: 'Move the current song and queue to an online device. Use the device ID from list_devices.',
    inputSchema: { deviceId: z.string().min(1).max(128) }, annotations: write
  }, guarded(async ({ deviceId }, connect) => send(connect, 'take_over', undefined, deviceId)));

  const controls = [
    ['play', 'play', 'Resume playback.'],
    ['pause', 'pause', 'Pause playback.'],
    ['next_track', 'next', 'Skip to the next track.'],
    ['previous_track', 'prev', 'Go back to the previous track or restart the current track.']
  ] as const;
  for (const [name, kind, description] of controls) {
    server.registerTool(name, { description, inputSchema: {}, annotations: write },
      guarded(async (_args, connect) => send(connect, kind)));
  }

  server.registerTool('seek', {
    description: 'Seek to a position in seconds.', inputSchema: { seconds: z.number().min(0) }, annotations: write
  }, guarded(async ({ seconds }, connect) => send(connect, 'seek', { sec: seconds })));
  server.registerTool('set_volume', {
    description: 'Set playback volume from 0 to 1.', inputSchema: { volume: z.number().min(0).max(1) }, annotations: write
  }, guarded(async ({ volume }, connect) => send(connect, 'volume', { v: volume })));
  server.registerTool('set_shuffle', {
    description: 'Turn shuffle on or off.', inputSchema: { enabled: z.boolean() }, annotations: write
  }, guarded(async ({ enabled }, connect) => send(connect, 'shuffle', { on: enabled })));
  server.registerTool('set_repeat', {
    description: 'Set the playback repeat mode.', inputSchema: { mode: repeat }, annotations: write
  }, guarded(async ({ mode }, connect) => send(connect, 'repeat', { mode })));

  server.registerTool('get_queue', {
    description: 'Read the current queue. Use its zero-based indexes and song refs for edits.',
    inputSchema: {}, annotations: read
  }, guarded(async (_args, connect) => result(queueView(await readState(connect)))));

  server.registerTool('add_to_queue', {
    description: 'Add up to 50 catalog songs to the live queue in one command, at the end or immediately after the current track.',
    inputSchema: { songIds: z.array(songId).min(1).max(QUEUE_LIMIT), position: z.enum(['next', 'end']).optional() },
    annotations: { ...write, openWorldHint: true }
  }, guarded(async ({ songIds, position }, connect) => {
    const ids = [...new Set(songIds)];
    const songs = await services.catalog.getSongs(ids);
    const snapshots = snapshotsOf(songs);
    const [first, ...more] = snapshots;
    if (!first || songs.length !== ids.length || snapshots.length !== songs.length) {
      return failure('Some songs could not be added. Check their catalog IDs and try again.');
    }
    return send(connect, 'queue_add', { song: first, more, next: position === 'next' });
  }));

  server.registerTool('remove_from_queue', {
    description: 'Remove an item using its zero-based index and song ref from get_queue.',
    inputSchema: { index: queueIndex, ref: z.string().min(1).max(512) }, annotations: { ...write, destructiveHint: true }
  }, guarded(async ({ index, ref }, connect) => send(connect, 'queue_remove', { index, ref })));

  server.registerTool('move_in_queue', {
    description: 'Move a queued song to another zero-based index. Use its ref and current index from get_queue.',
    inputSchema: { from: queueIndex, to: queueIndex, ref: z.string().min(1).max(512) }, annotations: write
  }, guarded(async ({ from, to, ref }, connect) => send(connect, 'queue_move', { from, to, ref })));

  server.registerTool('clear_queue', {
    description: 'Clear the queued songs and keep the current track.', inputSchema: {},
    annotations: { ...write, destructiveHint: true }
  }, guarded(async (_args, connect) => send(connect, 'queue_clear')));

  server.registerTool('save_queue_as_playlist', {
    description: 'Save a snapshot of the live queue as a private playlist in the same order.',
    inputSchema: { name: z.string().trim().min(1).max(80) }, annotations: write
  }, guarded(async ({ name }, connect) => {
    const [caller, state] = await Promise.all([loadCaller(services.auth, userId), readState(connect)]);
    if (!caller) return failure('Your Allegra session could not be loaded.');
    if (!state?.queue.length) return failure('There are no songs in the queue to save.');
    const ids = state.queue.flatMap(({ ref }) => {
      const parsed = parseSongRef(ref);
      return parsed?.source === 'saavn' ? [parsed.id] : [];
    });
    if (ids.length === 0) return failure('None of the queued songs can be saved to an Allegra playlist.');
    const playlist = await services.actions.createPlaylist(caller.user, { name, isPublic: false }, ids);
    return result({
      id: playlist.id, name: playlist.name, path: `/playlist/${encodeURIComponent(playlist.id)}`,
      added: playlist.songIds.length, skippedUnsupported: state.queue.length - ids.length
    });
  }));

  type CollectionOptions = { fromSongId?: string | undefined; shuffle?: boolean | undefined };
  const collectionOptions = { fromSongId: songId.optional(), shuffle: z.boolean().optional() };
  const lookUp = { ...write, openWorldHint: true };
  const library = async () => (await loadCaller(services.auth, userId))?.user;
  const catalogSongs = (ids: readonly string[]) => services.catalog.getSongs([...ids]);

  function playSelection(connect: McpConnectGateway, songs: readonly UnifiedSong[], options: CollectionOptions = {}) {
    const snapshots = snapshotsOf(songs);
    const start = options.fromSongId;
    const selectedIndex = start === undefined ? 0 : snapshots.findIndex(({ ref }) => ref === start || parseSongRef(ref)?.id === start);
    if (selectedIndex < 0) return Promise.resolve(failure('That start song is unavailable in this selection.'));
    const ordered = options.shuffle ? shuffled(snapshots, start === undefined ? undefined : selectedIndex) : snapshots.slice(selectedIndex);
    const [first, ...queue] = ordered.slice(0, QUEUE_LIMIT + 1);
    if (!first) return Promise.resolve(failure('No playable songs were found in this selection.'));
    return send(connect, 'play_song', { song: first, queue });
  }

  async function playIds(connect: McpConnectGateway, ids: readonly string[], options: CollectionOptions) {
    const start = options.fromSongId;
    const from = start === undefined ? 0 : ids.indexOf(start);
    if (from < 0) return failure('That start song is not in this selection.');
    const ordered = options.shuffle ? shuffled(ids, start === undefined ? undefined : from) : ids.slice(from);
    const songs = await catalogSongs(ordered.slice(0, QUEUE_LIMIT + 1));
    return playSelection(connect, songs, start === undefined ? {} : { fromSongId: start });
  }

  server.registerTool('play_song', {
    description: 'Play a catalog ID or resolve a title and optional artist before playing. Ambiguous matches ask for a catalog ID.',
    inputSchema: { songId: songId.optional(), query: z.string().trim().min(1).max(200).optional(), artist: z.string().trim().max(120).optional() },
    annotations: lookUp
  }, guarded(async (args, connect) => {
    const { songId: id, query, artist } = args;
    if (Boolean(id) === Boolean(query)) return failure('Provide one song ID or search query.');
    if (id) return playSelection(connect, await catalogSongs([id]));
    const { results: [match] } = await searchBatch(services.catalog, [{ title: query, artist }], { limitPerQuery: 3 });
    if (match?.status === 'ambiguous') {
      const choices = [match.best, ...match.alternatives].filter((item) => item !== undefined);
      return failure(`More than one song matched. Choose a catalog ID: ${choices.map((item) => `${item.title} by ${item.artist} (${item.id})`).join(', ')}.`);
    }
    if (match?.status !== 'matched' || !match.best) return failure('No confident song match was found. Use a catalog ID or a title and artist.');
    return playSelection(connect, await catalogSongs([match.best.id]));
  }));

  server.registerTool('play_playlist', {
    description: 'Play one of your playlists, optionally starting at a track or shuffling.',
    inputSchema: { playlistId: z.string().min(1).max(80), ...collectionOptions }, annotations: lookUp
  }, guarded(async ({ playlistId, ...options }, connect) => {
    const playlist = (await library())?.libraries.find(({ id }) => id === playlistId);
    return playlist ? playIds(connect, playlist.songIds, options) : failure("Couldn't find that playlist.");
  }));

  server.registerTool('play_liked_songs', {
    description: 'Play your liked songs, optionally starting at a track or shuffling.',
    inputSchema: collectionOptions, annotations: lookUp
  }, guarded(async (options, connect) => {
    const user = await library();
    return user ? playIds(connect, user.likedSongIds, options) : failure('Your Allegra session could not be loaded.');
  }));

  server.registerTool('play_album', {
    description: 'Play an album by catalog ID in track order, optionally starting at a track or shuffling.',
    inputSchema: { albumId: z.string().min(1).max(120), ...collectionOptions }, annotations: lookUp
  }, guarded(async ({ albumId, ...options }, connect) =>
    playSelection(connect, (await services.catalog.getAlbum(albumId)).songs, options)));

  server.registerTool('play_artist', {
    description: 'Play the catalog’s top tracks for an artist, optionally starting at a track or shuffling.',
    inputSchema: { artist: z.string().trim().min(1).max(120), ...collectionOptions }, annotations: lookUp
  }, guarded(async ({ artist, ...options }, connect) =>
    playSelection(connect, (await services.catalog.getArtist(artist)).songs, options)));

  server.registerTool('play_mix', {
    description: 'Shuffle tracks from your playlists and the top tracks of named artists. Optionally save the exact playable mix privately.',
    inputSchema: {
      playlistIds: z.array(z.string().min(1).max(80)).max(5).optional(),
      artists: z.array(z.string().trim().min(1).max(120)).max(5).optional(),
      saveAs: z.string().trim().min(1).max(80).optional()
    }, annotations: lookUp
  }, guarded(async ({ playlistIds = [], artists = [], saveAs }, connect) => {
    if (playlistIds.length === 0 && artists.length === 0) return failure('Choose at least one playlist or artist.');
    const user = playlistIds.length > 0 || saveAs ? await library() : undefined;
    if ((playlistIds.length > 0 || saveAs) && !user) return failure('Your Allegra session could not be loaded.');
    const playlists = [...new Set(playlistIds)].map((id) => user?.libraries.find((item) => item.id === id));
    if (playlists.some((item) => !item)) return failure("Couldn't find one or more of your playlists.");
    const playlistIdsToLoad = shuffled([...new Set(playlists.flatMap((item) => item?.songIds ?? []))]).slice(0, QUEUE_LIMIT + 1);
    const [fromPlaylists, fromArtists] = await Promise.all([
      catalogSongs(playlistIdsToLoad),
      mapBounded([...new Set(artists)], 3, (artist) => services.catalog.getArtist(artist))
    ]);
    const tracks = shuffled(snapshotsOf([...fromPlaylists, ...fromArtists.flatMap(({ songs }) => songs)]))
      .slice(0, QUEUE_LIMIT + 1);
    const [first, ...queue] = tracks;
    if (!first) return failure('No playable songs were found in the mix.');
    const response = await send(connect, 'play_song', { song: first, queue });
    if (response.isError || !saveAs || !user) return response;
    const saveIds = tracks.flatMap(({ ref }) => {
      const parsed = parseSongRef(ref);
      return parsed?.source === 'saavn' ? [parsed.id] : [];
    });
    try {
      if (saveIds.length === 0) return { ...response, content: [...response.content, { type: 'text', text: 'Playback started. None of these tracks can be saved to a playlist.' }] };
      const playlist = await services.actions.createPlaylist(user, { name: saveAs, isPublic: false }, saveIds);
      return {
        ...response,
        content: [...response.content, ...result({ playlistId: playlist.id, added: playlist.songIds.length, skippedUnsupported: tracks.length - saveIds.length }).content]
      };
    } catch {
      return { ...response, content: [...response.content, { type: 'text', text: 'Playback started, but the playlist could not be saved.' }] };
    }
  }));

  server.registerTool('play_radio', {
    description: 'Start a queue with a seed song followed by catalog radio suggestions.',
    inputSchema: { songId }, annotations: lookUp
  }, guarded(async ({ songId: id }, connect) => {
    const user = await library();
    const [seed, pool] = await Promise.all([
      catalogSongs([id]),
      services.radio.pool(id, { languages: user ? userLanguages(user) : [], taste: radioTaste(user) })
    ]);
    if (seed.length === 0) return failure("Couldn't find the radio seed song.");
    return playSelection(connect, [...seed, ...pool.candidates.map(({ song: candidate }) => candidate)]);
  }));
}
