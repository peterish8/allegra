/**
 * What the Now Playing ••• menu does (Echo Music's PlayerMenu, on LuvLyrics'
 * player). Each action reports back in plain words for a toast.
 */
import { Share } from 'react-native';
import { prepareNextInQueue, resumeNextLoadAt, usePlayerStore } from '../../store/playerStore';
import { Song, UnifiedSong } from '../../types/song';
import { defaultDeps, findSeedVideoId } from '../stream/recommend';
import { StreamService } from '../stream/StreamService';
import { isOnDevice, isStreamSongId, toStreamSong, withRoutedStream } from '../stream/streamSong';
import { ALLEGRA_API_URL } from '../account/config';
import { useSongsStore } from '../../store/songsStore';
import { useStreamHistoryStore } from '../../store/streamHistoryStore';
import { heardKeys, MixResult, QueueMix, rebuildUpcoming, songKey } from '../../components/player/queueMix';
import { NativeAudioPlayer } from '../NativeAudioPlayer';
import { shareMessage, songShareTarget } from '../share/shareService';
import { positionSV } from '../../playback/positionBus';

/** The catalog shape recommend/resolve work with, for any song in the player. */
export const seedFor = (song: Song): UnifiedSong => StreamService.catalogFor(song.id) ?? {
  id: song.id,
  title: song.title,
  artist: song.artist ?? '',
  highResArt: song.coverImageUri ?? '',
  downloadUrl: song.audioUri ?? 'local',
  source: 'Local',
  duration: song.duration,
};

/** The song's YouTube Music id (what Echo and YouTube Music links use), or null. */
export const youtubeIdFor = async (song: Song): Promise<string | null> => {
  if (song.youtubeVideoId) return song.youtubeVideoId;
  return findSeedVideoId(seedFor(song), defaultDeps).catch(() => null);
};

/**
 * 1.44.0: the song's own link (packages/shared/shareLinks): it opens LuvLyrics for someone who has it and the website
 * for everyone else. A song with no catalog id is shared by its title and artist and found again by name.
 */
export const shareSong = async (song: Song): Promise<void> => {
  const line = `${song.title}${song.artist ? ` — ${song.artist}` : ''}`;
  await Share.share({ message: shareMessage(songShareTarget(song), line) }).catch(() => undefined);
};

/** Shuffles what's left after the current song. Returns how many moved. */
export const shuffleUpcoming = (): number => {
  const s = usePlayerStore.getState();
  const queue = s.playlistQueue;
  if (!queue) return 0;
  const at = Math.max(0, s.currentQueueIndex);
  const rest = queue.slice(at + 1);
  if (rest.length < 2) return 0;
  for (let i = rest.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [rest[i], rest[j]] = [rest[j], rest[i]];
  }
  s.updateQueue([...queue.slice(0, at + 1), ...rest]);
  // Media3 may already have staged the old "next".
  prepareNextInQueue();
  return rest.length;
};

/**
 * Up next's Familiar / Discover: what plays next becomes only songs already heard, or only songs not heard yet.
 * Familiar refills from the most-played library songs, then the stream history; Discover from songs on the phone
 * that were never played. The playing song and everything before it stay as they are.
 */
export const mixUpcoming = (mode: QueueMix): MixResult<Song> | null => {
  const s = usePlayerStore.getState();
  const queue = s.playlistQueue;
  if (!queue) return null;
  // Everything playable on the phone. Playlist-only downloads count for Discover; Familiar draws from the library.
  const onPhone = useSongsStore.getState().songs.filter(song => !!song.audioUri && !song.isHidden);
  const library = onPhone.filter(song => !song.playlistOnly);
  const streamed = useStreamHistoryStore.getState().plays;
  const keys = heardKeys(onPhone, streamed.map(p => p.song));
  const heard = (song: Song) => keys.has(songKey(song));
  // Streamed songs from history play through the stream route (their saved CDN links expire) and are registered with
  // StreamService before they are queued, so Save, Like and lyrics find them even after a restart.
  const history = mode === 'familiar' ? [...streamed].sort((a, b) => b.plays - a.plays).map(p => withRoutedStream(p.song, ALLEGRA_API_URL)) : [];
  const pool: Song[] = mode === 'familiar'
    ? [...library.filter(heard).sort((a, b) => b.playCount - a.playCount), ...history.map(song => toStreamSong(song))]
    : onPhone.filter(song => !heard(song)).sort((a, b) => (b.dateCreated ?? '').localeCompare(a.dateCreated ?? ''));
  const out = rebuildUpcoming(queue, s.currentQueueIndex, mode, heard, pool);
  if (!out.changed) return out;
  const queued = new Set(out.queue.map(song => song.id));
  const added = history.filter(song => queued.has(toStreamSong(song).id));
  if (added.length > 0) StreamService.register(added);
  s.updateQueue(out.queue);
  // Media3 may already have staged the old "next".
  prepareNextInQueue();
  return out;
};

const waitFor = async (check: () => boolean, timeoutMs: number): Promise<boolean> => {
  const until = Date.now() + timeoutMs;
  while (Date.now() < until) {
    if (check()) return true;
    await new Promise(r => setTimeout(r, 100));
  }
  return check();
};

/**
 * Echo's "Refetch": load the current song's audio again and carry on from the
 * same spot — for a stream that stalled or a file that played garbled.
 */
export const refetchCurrent = async (): Promise<boolean> => {
  const s = usePlayerStore.getState();
  const id = s.currentSongId;
  if (!id) return false;
  const at = positionSV.value;
  const wasPlaying = s.isPlaying;
  // The loader seeks to `at` before it plays, so it carries on, not from zero.
  resumeNextLoadAt(id, at);
  s.setLoadedAudioId(null);
  const loaded = await waitFor(() => usePlayerStore.getState().loadedAudioId === id, 10_000);
  if (!loaded || usePlayerStore.getState().currentSongId !== id) return false;
  usePlayerStore.getState().requestPlayback(wasPlaying);
  return true;
};

export const canSetRingtone = (song: Song): boolean =>
  NativeAudioPlayer.isAvailable() && !isStreamSongId(song.id) && isOnDevice(song.audioUri);

export const setAsRingtone = async (song: Song): Promise<string> => {
  if (!song.audioUri) return 'This song isn’t saved on the phone';
  const result = await NativeAudioPlayer.setRingtone(song.audioUri, song.title);
  switch (result) {
    case 'ok': return `“${song.title}” is your ringtone`;
    case 'permission': return 'Allow LuvLyrics to modify system settings, then try again';
    case 'unsupported': return 'Setting a ringtone needs Android 10 or later';
    case 'missing': return 'Couldn’t find the song file';
    default: return 'Couldn’t set the ringtone';
  }
};
