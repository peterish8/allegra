import { derivativeKind } from '../lib/derivative.js';
import { creditedRelease, isCompilationAlbum, isOwnReleaseOf } from '../lib/normalize.js';
import type { StoreRelease } from '../providers/itunes.js';
import { normalText } from '../services/importMatch.js';
import { creditedArtists } from '../shared/identity.js';
import type { UnifiedSong } from '../types.js';

/**
 * Which record's cover belongs on a song.
 *
 * The streaming provider lists a hit once per playlist it was licensed to, each with that
 * playlist's picture. A record store lists the same recording on the record it was released on,
 * with the artist's own cover, but on "Best of" sets too, and next to other people's versions.
 * So a store row counts only when title, people and length all agree, and never when it is a set.
 */

type Wanted = Pick<UnifiedSong, 'title' | 'artist' | 'album' | 'duration'>;

/** Two masters of one recording differ by a second or two; a remix or a cover by far more. */
const MAX_LENGTH_DRIFT_SECONDS = 4;
/** Sets that `isCompilationAlbum` lets through because a playlist name alone would not prove it. */
const STORE_SET = /\b(ultimate|highlights|melodies|revisited|jhankar|romantic songs|mass songs|very best|tribute|lullaby)\b/iu;
/** The same record sold again with extras, or another take's single: the plain one is the cover people know. */
const EDITION = /\b(deluxe|expansion|bonus|edition|remix(?:es)?|version|acoustic|instrumental|live)\b/iu;

export function officialRelease(song: Wanted, releases: readonly StoreRelease[]): StoreRelease | null {
  let best: { readonly release: StoreRelease; readonly score: number } | null = null;
  for (const release of releases) {
    const shared = sameRecording(song, release);
    if (shared === 0 || isSet(release)) continue;
    const edition = EDITION.test(release.album) && !EDITION.test(song.title);
    const score = 8 * Number(albumsAgree(song.album, release.album))
      + 4 * Number(!edition && isOwnReleaseOf(song.title, release))
      + 2 * Number(plain(song.title) === plain(release.title))
      + 2 * shared
      - Number(edition);
    // The store's own order settles a tie: its first answer is the best known release.
    if (!best || score > best.score) best = { release, score };
  }
  return best?.release ?? null;
}

/** The song on its real release. The provider's album stays when it names the same record. */
export function withOfficialCover(song: UnifiedSong, releases: readonly StoreRelease[]): UnifiedSong | null {
  const release = officialRelease(song, releases);
  if (!release) return null;
  if (albumsAgree(song.album, release.album)) return { ...song, artwork: release.artwork };
  // The provider already has it on a record that either title names: its film, or its own single.
  if (isOwnReleaseOf(release.title, song)) return song;
  // The provider's album id belongs to the provider's album name: drop it with the name.
  const { albumId: _replacedAlbumId, ...rest } = song;
  void _replacedAlbumId;
  return { ...rest, album: storeAlbum(release.album), artwork: release.artwork };
}

/** 0 when these are two recordings, else how much of the credits they share (up to 1). */
function sameRecording(song: Wanted, release: StoreRelease): number {
  if (!fold(normalText(song.title)) || fold(normalText(song.title)) !== fold(normalText(release.title))) return 0;
  if (derivativeKind(song.title, song.artist) !== derivativeKind(release.title, release.artist)) return 0;
  const timed = song.duration > 0 && release.duration > 0;
  if (timed && Math.abs(song.duration - release.duration) > MAX_LENGTH_DRIFT_SECONDS) return 0;

  const ours = people(song.artist);
  const theirs = people(release.artist);
  const shared = ours.filter((name) => theirs.includes(name)).length;
  const sameLead = ours[0] !== undefined && ours[0] === theirs[0];
  // One film song in three languages has one composer and one length: a shared composer alone
  // would put the Tamil record's cover on the Telugu song.
  if (!sameLead && (!timed || shared * 2 <= Math.min(ours.length, theirs.length))) return 0;
  return shared / new Set([...ours, ...theirs]).size;
}

/** A set of songs from other records, whatever it calls itself. */
function isSet(release: StoreRelease): boolean {
  if (/\bvarious artists\b/iu.test(release.albumArtist)) return true;
  if (isCompilationAlbum(release.album) || STORE_SET.test(release.album)) return true;
  if (isOwnReleaseOf(release.title, release)) return false;
  // `Hukum (From "Jailer")` on anything but Jailer or its own single.
  if (creditedRelease(release.title)) return true;
  // "Loveholic Arijit Singh", "A. R. Rahman Vibration": named after the person, not the record.
  const album = ` ${plain(release.album)} `;
  return [...people(release.artist), ...people(release.albumArtist)]
    .some((name) => name.length >= 4 && album.includes(` ${name} `) && album.trim() !== name);
}

function albumsAgree(ours: string | undefined, theirs: string): boolean {
  if (!ours || isCompilationAlbum(ours)) return false;
  return recordName(ours) === recordName(theirs);
}

/** Some records are named with a sign alone ("÷"), which has no letters to compare. */
function recordName(album: string): string {
  return fold(normalText(album)) || album.replace(/[([].*$/u, '').trim();
}

/** "Husn - Single" and "Aashiqui 2 (Original Motion Picture Soundtrack)" as people say them. */
function storeAlbum(album: string): string {
  return album.replace(/ - (?:Single|EP)$/u, '').replace(/\s*[([]Original (?:Motion Picture )?Soundtrack[)\]]/iu, '').trim() || album;
}

function people(credit: string): string[] {
  return creditedArtists(credit).map(plain).filter(Boolean);
}

function plain(value: string): string {
  return fold(value.normalize('NFKC').toLowerCase().replace(/[^\p{L}\p{M}\p{N}]+/gu, ' ').trim());
}

/** Latin accents only ("ROSALÍA" is "Rosalia"); the marks of Indic scripts are part of the letter. */
function fold(value: string): string {
  return value.normalize('NFD').replace(/[\u{0300}-\u{036f}]/gu, '').normalize('NFC');
}
