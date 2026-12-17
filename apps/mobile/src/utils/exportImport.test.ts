jest.mock('expo-file-system/legacy', () => ({
  documentDirectory: 'file:///documents/',
  cacheDirectory: 'file:///cache/',
  writeAsStringAsync: jest.fn(),
  readAsStringAsync: jest.fn(),
  getInfoAsync: jest.fn(),
  EncodingType: {
    UTF8: 'utf8',
  },
}));

jest.mock('expo-document-picker', () => ({
  getDocumentAsync: jest.fn(),
}));

jest.mock('expo-sharing', () => ({
  isAvailableAsync: jest.fn(),
  shareAsync: jest.fn(),
}));

jest.mock('../database/backupQueries', () => ({
  readBackup: jest.fn(),
  applyBackup: jest.fn(),
}));

import * as DocumentPicker from 'expo-document-picker';
import * as FileSystem from 'expo-file-system/legacy';
import { applyBackup, readBackup } from '../database/backupQueries';
import { BACKUP_LIMITS } from './backupFormat';
import { BackupError, exportAllSongs, fileIsHere, importSongsFromJson, sanitizeFilename, TOO_BIG_TO_EXPORT } from './exportImport';

const mockedWriteAsStringAsync = jest.mocked(FileSystem.writeAsStringAsync);
const mockedReadAsStringAsync = jest.mocked(FileSystem.readAsStringAsync);
const mockedGetInfoAsync = jest.mocked(FileSystem.getInfoAsync);
const mockedPicker = jest.mocked(DocumentPicker.getDocumentAsync);
const mockedReadBackup = jest.mocked(readBackup);
const mockedApplyBackup = jest.mocked(applyBackup);

describe('sanitizeFilename', () => {
  it('leaves clean names untouched', () => {
    expect(sanitizeFilename('lyricflow-backup-1234567890')).toBe('lyricflow-backup-1234567890');
  });

  it('replaces colon', () => {
    expect(sanitizeFilename('My Song: Vol. 2')).toBe('My Song_ Vol. 2');
  });

  it('replaces forward slash', () => {
    expect(sanitizeFilename('AC/DC Greatest')).toBe('AC_DC Greatest');
  });

  it('replaces backslash', () => {
    expect(sanitizeFilename('path\\to\\song')).toBe('path_to_song');
  });

  it('replaces all Windows-reserved characters', () => {
    expect(sanitizeFilename('a\\b/c:d*e?f"g<h>i|j')).toBe('a_b_c_d_e_f_g_h_i_j');
  });

  it('strips control characters', () => {
    expect(sanitizeFilename('Song\x00Name\x1f')).toBe('SongName');
  });

  it('trims trailing spaces', () => {
    expect(sanitizeFilename('My Song   ')).toBe('My Song');
  });

  it('trims trailing dots', () => {
    expect(sanitizeFilename('My Song...')).toBe('My Song');
  });

  it('trims mixed trailing dots and spaces', () => {
    expect(sanitizeFilename('My Song . . ')).toBe('My Song');
  });

  it('truncates names over 200 characters', () => {
    const result = sanitizeFilename('a'.repeat(250));
    expect(result.length).toBeLessThanOrEqual(200);
  });

  it('does not end with a dot after truncation', () => {
    const result = sanitizeFilename('a'.repeat(198) + '..');
    expect(result.endsWith('.')).toBe(false);
  });

  it('returns fallback for empty string', () => {
    expect(sanitizeFilename('')).toBe('export');
  });

  it('returns fallback when input is only dots and spaces', () => {
    expect(sanitizeFilename('   ...')).toBe('export');
  });

  it('returns fallback for Windows device names', () => {
    expect(sanitizeFilename('CON')).toBe('export');
    expect(sanitizeFilename('LPT1.txt')).toBe('export');
  });

  it('produces identical output on repeated calls', () => {
    const input = 'Tum Hi Ho: Reprise / Final*';
    expect(sanitizeFilename(input)).toBe(sanitizeFilename(input));
  });
});

describe('exportAllSongs', () => {
  afterEach(() => {
    mockedWriteAsStringAsync.mockReset();
    mockedReadBackup.mockReset();
  });

  it('writes the whole library to a dated backup file', async () => {
    const backup = { app: 'luvlyrics', version: 2, exportDate: '2026-05-17T10:11:12.345Z', songs: [], playlists: [], likedOnline: [] } as const;
    mockedReadBackup.mockResolvedValue(backup as never);
    mockedWriteAsStringAsync.mockResolvedValue();

    const fileUri = await exportAllSongs();

    expect(fileUri).toMatch(/^file:\/\/\/cache\/luvlyrics-backup-\d{4}-\d{2}-\d{2}\.json$/);
    expect(mockedWriteAsStringAsync).toHaveBeenCalledWith(fileUri, JSON.stringify(backup), { encoding: FileSystem.EncodingType.UTF8 });
  });

  it('refuses to write a backup its own import would turn down', async () => {
    const songs = new Array(BACKUP_LIMITS.songs + 1).fill({ id: 's', title: 't' });
    mockedReadBackup.mockResolvedValue({ app: 'luvlyrics', version: 2, exportDate: '', songs, playlists: [], likedOnline: [] } as never);
    await expect(exportAllSongs()).rejects.toThrow(TOO_BIG_TO_EXPORT);
    expect(mockedWriteAsStringAsync).not.toHaveBeenCalled();
  });
});

describe('importSongsFromJson', () => {
  const backupText = JSON.stringify({
    app: 'luvlyrics',
    version: 2,
    exportDate: '2026-12-17T10:00:00.000Z',
    songs: [{ id: 'song-1', title: 'Kesariya', gradientId: 'dynamic', duration: 268, dateCreated: '2026-12-01T00:00:00.000Z', dateModified: '2026-12-01T00:00:00.000Z', playCount: 3, lyrics: [{ timestamp: 1, text: 'Mujhko itna bataye koi', lineOrder: 0 }] }],
    playlists: [],
    likedOnline: [],
  });

  beforeEach(() => {
    mockedPicker.mockReset();
    mockedReadAsStringAsync.mockReset();
    mockedGetInfoAsync.mockReset();
    mockedApplyBackup.mockReset();
    mockedGetInfoAsync.mockResolvedValue({ exists: true, size: backupText.length, uri: 'file:///cache/x', isDirectory: false, modificationTime: 0 } as never);
    mockedApplyBackup.mockResolvedValue({ songs: 1, playlists: 0, likes: 0, alreadyHere: 0 });
  });

  it('lets every file type be picked so a backup saved to Downloads is not greyed out', async () => {
    mockedPicker.mockResolvedValue({ canceled: true, assets: null } as never);
    await expect(importSongsFromJson()).resolves.toBeNull();
    expect(mockedPicker).toHaveBeenCalledWith(expect.objectContaining({ type: '*/*', copyToCacheDirectory: true }));
  });

  it('imports a backup that Android labelled application/octet-stream', async () => {
    mockedPicker.mockResolvedValue({ canceled: false, assets: [{ uri: 'file:///cache/backup', name: 'luvlyrics-backup-2026-12-17', mimeType: 'application/octet-stream', size: backupText.length }] } as never);
    mockedReadAsStringAsync.mockResolvedValue(backupText);

    await expect(importSongsFromJson()).resolves.toEqual({ songs: 1, playlists: 0, likes: 0, alreadyHere: 0, skipped: 0 });
    expect(mockedApplyBackup).toHaveBeenCalledWith(expect.objectContaining({ songs: [expect.objectContaining({ id: 'song-1', title: 'Kesariya' })] }), expect.any(Function));
  });

  it('refuses a file that is not a LuvLyrics backup without touching the library', async () => {
    mockedPicker.mockResolvedValue({ canceled: false, assets: [{ uri: 'file:///cache/photo', name: 'photo.jpg', size: 10 }] } as never);
    mockedReadAsStringAsync.mockResolvedValue('\u00ff\u00d8 not json');

    await expect(importSongsFromJson()).rejects.toBeInstanceOf(BackupError);
    expect(mockedApplyBackup).not.toHaveBeenCalled();
  });

  it('refuses an oversized file before reading it', async () => {
    mockedPicker.mockResolvedValue({ canceled: false, assets: [{ uri: 'file:///cache/huge', name: 'huge.json', size: 500 * 1024 * 1024 }] } as never);

    await expect(importSongsFromJson()).rejects.toThrow('too big');
    expect(mockedReadAsStringAsync).not.toHaveBeenCalled();
  });
});

describe('fileIsHere', () => {
  beforeEach(() => mockedGetInfoAsync.mockReset());

  it('keeps only files inside the app folder', async () => {
    mockedGetInfoAsync.mockResolvedValue({ exists: true, isDirectory: false, uri: '', size: 1, modificationTime: 0 } as never);
    await expect(fileIsHere('file:///documents/covers/a.jpg')).resolves.toBe(true);
    await expect(fileIsHere('file:///storage/emulated/0/DCIM/photo.jpg')).resolves.toBe(false);
    await expect(fileIsHere('file:///documents/../storage/photo.jpg')).resolves.toBe(false);
    await expect(fileIsHere('content://media/external/images/1')).resolves.toBe(false);
  });

  it('drops a folder or a missing file', async () => {
    mockedGetInfoAsync.mockResolvedValue({ exists: true, isDirectory: true, uri: '', size: 0, modificationTime: 0 } as never);
    await expect(fileIsHere('file:///documents/covers')).resolves.toBe(false);
    mockedGetInfoAsync.mockResolvedValue({ exists: false, isDirectory: false, uri: '' } as never);
    await expect(fileIsHere('file:///documents/gone.jpg')).resolves.toBe(false);
  });
});
