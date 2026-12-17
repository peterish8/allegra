import { BACKUP_LIMITS, cleanUri, importSummaryCopy, parseBackup, parseBackupText } from './backupFormat';

const NOW = new Date('2026-12-17T10:00:00.000Z');

const song = (over: Record<string, unknown> = {}) => ({
  id: 'song-1',
  title: 'Kesariya',
  artist: 'Arijit Singh',
  gradientId: 'dynamic',
  duration: 268,
  dateCreated: '2026-12-01T00:00:00.000Z',
  dateModified: '2026-12-02T00:00:00.000Z',
  playCount: 4,
  lyrics: [{ timestamp: 12.3, text: 'Mujhko itna bataye koi', lineOrder: 0, words: [{ text: 'Mujhko ', start: 12.3, end: 12.9 }] }],
  ...over,
});

const ok = (raw: unknown) => {
  const parsed = parseBackup(raw, NOW);
  if ('problem' in parsed) throw new Error(`expected a backup, got ${parsed.problem}`);
  return parsed;
};

describe('parseBackup', () => {
  it('reads a version 1 backup (songs only)', () => {
    const { backup, skipped } = ok({ version: '1.0', exportDate: '2026-01-01T00:00:00.000Z', songs: [song()] });
    expect(skipped).toBe(0);
    expect(backup.songs).toHaveLength(1);
    expect(backup.songs[0]).toMatchObject({ id: 'song-1', title: 'Kesariya', artist: 'Arijit Singh', playCount: 4 });
    expect(backup.songs[0].lyrics[0].words).toEqual([{ text: 'Mujhko ', start: 12.3, end: 12.9 }]);
    expect(backup.playlists).toEqual([]);
  });

  it('reads playlists and online likes from a version 2 backup', () => {
    const { backup } = ok({
      app: 'luvlyrics', version: 2, songs: [song()],
      playlists: [{ id: 'playlist_1', name: 'Road trip', isDefault: false, songIds: ['song-1', 'song-1'], onlineSongs: [{ ref: 'saavn:abc', title: 'Apna Bana Le', duration: 261, at: 1 }], itemOrder: ['saavn:abc', 'song-1'] }],
      likedOnline: [{ ref: 'saavn:xyz', title: 'Tum Hi Ho', artwork: 'https://c.saavncdn.com/a.jpg', duration: 262, at: 2 }],
    });
    expect(backup.playlists[0]).toMatchObject({ id: 'playlist_1', name: 'Road trip', songIds: ['song-1'], itemOrder: ['saavn:abc', 'song-1'] });
    expect(backup.playlists[0].onlineSongs[0]).toEqual({ ref: 'saavn:abc', title: 'Apna Bana Le', duration: 261, at: 1 });
    expect(backup.likedOnline[0].artwork).toBe('https://c.saavncdn.com/a.jpg');
  });

  it('refuses files that are not backups, and backups from a newer app', () => {
    expect(parseBackupText('not json', NOW)).toEqual({ ok: false, problem: 'not-json' });
    expect(parseBackup({ hello: 'world' }, NOW)).toEqual({ ok: false, problem: 'not-backup' });
    expect(parseBackup({ version: 'x', songs: [] }, NOW)).toEqual({ ok: false, problem: 'not-backup' });
    expect(parseBackup({ app: 'luvlyrics', version: 3, songs: [] }, NOW)).toEqual({ ok: false, problem: 'newer-version' });
    expect(parseBackup(['songs'], NOW)).toEqual({ ok: false, problem: 'not-backup' });
  });

  it('refuses a backup with more songs than any real library', () => {
    expect(parseBackup({ app: 'luvlyrics', version: 2, songs: new Array(BACKUP_LIMITS.songs + 1).fill(0) }, NOW)).toEqual({ ok: false, problem: 'too-large' });
  });

  it('skips broken and repeated items instead of failing the whole backup', () => {
    const { backup, skipped } = ok({ app: 'luvlyrics', version: 2, songs: [song(), song(), { id: '', title: 'x' }, { title: 'no id' }, 42, null], playlists: [{ name: 'no id' }], likedOnline: [{ ref: 'a b', title: 'space in ref' }] });
    expect(backup.songs).toHaveLength(1);
    expect(skipped).toBe(7);
  });

  it('drops addresses the app must never open and keeps safe ones', () => {
    const { backup } = ok({
      app: 'luvlyrics', version: 2,
      songs: [
        song({ id: 'a', audioUri: 'javascript:alert(1)', coverImageUri: 'intent://evil#Intent;end', coverRemoteUri: 'http://plain.example/a.jpg' }),
        song({ id: 'b', audioUri: 'file:///storage/emulated/0/Music/a.mp3', coverImageUri: 'content://media/external/images/1', coverRemoteUri: 'https://c.saavncdn.com/b.jpg' }),
      ],
    });
    expect(backup.songs[0].audioUri).toBeUndefined();
    expect(backup.songs[0].coverImageUri).toBeUndefined();
    expect(backup.songs[0].coverRemoteUri).toBeUndefined();
    expect(backup.songs[1]).toMatchObject({ audioUri: 'file:///storage/emulated/0/Music/a.mp3', coverImageUri: 'content://media/external/images/1', coverRemoteUri: 'https://c.saavncdn.com/b.jpg' });
    expect(cleanUri('https://user@evil.example', ['https:'])).toBeUndefined();
    expect(cleanUri('HTTPS://c.saavncdn.com/x.jpg', ['https:'])).toBe('HTTPS://c.saavncdn.com/x.jpg');
  });

  it('keeps only known fields, strips control characters and caps lengths', () => {
    const raw = JSON.parse(`{"app":"luvlyrics","version":2,"songs":[{"id":"s","title":"A\\u0000B","gradientId":"dynamic","__proto__":{"polluted":true},"constructor":"x","sql":"'); DROP TABLE songs;--","lyricsAlign":"diagonal","textCase":"uppercase","playCount":-5,"duration":"200","youtubeVideoId":"bad id","lyrics":[{"timestamp":-1,"text":"x"},{"timestamp":1,"text":"ok","words":[{"text":"o","start":2,"end":1}]}]}]}`);
    const { backup } = ok(raw);
    const parsed = backup.songs[0] as unknown as Record<string, unknown>;
    expect(parsed.title).toBe('AB');
    expect(parsed.sql).toBeUndefined();
    expect(Object.prototype.hasOwnProperty.call(parsed, 'constructor')).toBe(false);
    expect(({} as Record<string, unknown>).polluted).toBeUndefined();
    expect(parsed.lyricsAlign).toBeUndefined();
    expect(parsed.textCase).toBe('uppercase');
    expect(parsed.playCount).toBe(0);
    expect(parsed.duration).toBe(0);
    expect(parsed.youtubeVideoId).toBeUndefined();
    expect(backup.songs[0].lyrics).toEqual([{ timestamp: 1, text: 'ok', lineOrder: 1 }]);
    expect(ok({ app: 'luvlyrics', version: 2, songs: [song({ title: 'x'.repeat(5000) })] }).backup.songs[0].title).toHaveLength(500);
  });

  it('skips a song with more lyric lines than allowed instead of cutting it short', () => {
    const lyrics = Array.from({ length: BACKUP_LIMITS.linesPerSong + 50 }, (_, i) => ({ timestamp: i, text: `line ${i}`, lineOrder: i }));
    const { backup, skipped } = ok({ app: 'luvlyrics', version: 2, songs: [song({ lyrics }), song({ id: 'song-2' })] });
    expect(backup.songs.map(s => s.id)).toEqual(['song-2']);
    expect(skipped).toBe(1);
  });

  it('refuses a version 2 file from another app', () => {
    expect(parseBackup({ app: 'someone-else', version: 2, songs: [song()] }, NOW)).toEqual({ ok: false, problem: 'not-backup' });
    expect(parseBackup({ version: 2, songs: [song()] }, NOW)).toEqual({ ok: false, problem: 'not-backup' });
  });

  it('refuses more playlists or likes than allowed rather than dropping the rest', () => {
    const likes = Array.from({ length: BACKUP_LIMITS.onlineLikes + 1 }, (_, i) => ({ ref: `saavn:${i}`, title: 't' }));
    expect(parseBackup({ app: 'luvlyrics', version: 2, songs: [], likedOnline: likes }, NOW)).toEqual({ ok: false, problem: 'too-large' });
  });

  it('skips online songs this app cannot play', () => {
    const { backup, skipped } = ok({ app: 'luvlyrics', version: 2, songs: [], likedOnline: [{ ref: 'x', title: 'odd' }, { ref: 'gaana:1', title: 'fine' }] });
    expect(backup.likedOnline.map(r => r.ref)).toEqual(['gaana:1']);
    expect(skipped).toBe(1);
  });

  it('replaces a broken date with the import time', () => {
    expect(ok({ app: 'luvlyrics', version: 2, songs: [song({ dateCreated: 'yesterday-ish' })] }).backup.songs[0].dateCreated).toBe(NOW.toISOString());
  });
});

describe('importSummaryCopy', () => {
  it('says what was added and what was already here', () => {
    expect(importSummaryCopy({ songs: 12, playlists: 2, likes: 30, alreadyHere: 3, skipped: 0 })).toBe('Added 12 songs, 2 playlists and 30 likes. 3 songs were already here.');
    expect(importSummaryCopy({ songs: 1, playlists: 0, likes: 0, alreadyHere: 0, skipped: 0 })).toBe('Added 1 song.');
    expect(importSummaryCopy({ songs: 0, playlists: 0, likes: 0, alreadyHere: 1, skipped: 0 })).toBe('Nothing new to add. 1 song was already here.');
    expect(importSummaryCopy({ songs: 2, playlists: 0, likes: 0, alreadyHere: 0, skipped: 3 })).toBe('Added 2 songs. 3 items in the backup could not be read.');
  });
});
