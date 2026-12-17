/**
 * LuvLyrics backups: export to a file, import from a file
 */

import * as FileSystem from 'expo-file-system/legacy';
import * as DocumentPicker from 'expo-document-picker';
import * as Sharing from 'expo-sharing';
import { applyBackup, readBackup } from '../database/backupQueries';
import { BACKUP_LIMITS, backupProblemCopy, parseBackupText, type Backup, type ImportSummary } from './backupFormat';

/**
 * Sanitizes a string for safe use as a filename across
 * Windows, iOS, and Android.
 *
 * - Replaces reserved chars: \ / : * ? " < > |
 * - Removes control characters (0x00-0x1f, 0x7f)
 * - Trims trailing dots and spaces (Windows path bug)
 * - Truncates to 200 chars to stay well under FS limits
 * - Avoids Windows reserved device names
 * - Falls back to 'export' if the result collapses to empty
 */
export function sanitizeFilename(name: string): string {
  const RESERVED = /[\\/:*?"<>|]/g;
  // eslint-disable-next-line no-control-regex
  const CONTROL = /[\x00-\x1f\x7f]/g;
  const WINDOWS_DEVICE_NAME =
    /^(con|prn|aux|nul|com[1-9]|lpt[1-9])(\..*)?$/i;

  let safe = name
    .replace(RESERVED, '_')
    .replace(CONTROL, '')
    .replace(/[\s.]+$/, '')
    .trim();

  if (safe.length > 200) {
    safe = safe.slice(0, 200).replace(/[\s.]+$/, '').trim();
  }

  if (!safe || WINDOWS_DEVICE_NAME.test(safe)) {
    return 'export';
  }

  return safe;
}

/** Thrown with copy the listener can read. */
export class BackupError extends Error {}

/** The day, for the file name: luvlyrics-backup-2026-12-17.json. */
export const backupFileName = (now: Date): string =>
  `${sanitizeFilename(`luvlyrics-backup-${now.toISOString().slice(0, 10)}`)}.json`;

/** The library as backup JSON text (songs, lyrics, playlists and likes). */
export const backupJson = async (now: Date = new Date()): Promise<string> =>
  JSON.stringify(await readBackup(now));

/**
 * Writes the whole library to a backup file in the app's cache.
 * @returns File URI of exported file
 */
export const exportAllSongs = async (): Promise<string> => {
  const now = new Date();
  const jsonString = await backupJson(now);
  const fileUri = (FileSystem.cacheDirectory ?? FileSystem.documentDirectory) + backupFileName(now);

  await FileSystem.writeAsStringAsync(fileUri, jsonString, {
    encoding: FileSystem.EncodingType.UTF8,
  });

  return fileUri;
};

/**
 * Share exported file
 * @param fileUri - URI of file to share
 */
export const shareExportedFile = async (fileUri: string): Promise<void> => {
  const isAvailable = await Sharing.isAvailableAsync();

  if (isAvailable) {
    await Sharing.shareAsync(fileUri, {
      mimeType: 'application/json',
      UTI: 'public.json',
      dialogTitle: 'Save your LuvLyrics backup',
    });
  } else {
    throw new Error('Sharing is not available on this device');
  }
};

/** A local file is only worth pointing at when it is on this phone too. */
const fileIsHere = async (uri: string): Promise<boolean> => {
  try {
    const info = await FileSystem.getInfoAsync(uri);
    return info.exists;
  } catch {
    return false;
  }
};

/** Adds a checked backup to this phone (file import and transfer code). Nothing here is overwritten. */
export const importBackup = async (backup: Backup, skipped = 0): Promise<ImportSummary> => {
  const applied = await applyBackup(backup, fileIsHere);
  return { ...applied, skipped };
};

/** Reads and checks backup JSON text; throws a BackupError with readable copy when it cannot be used. */
export const readBackupText = (text: string): { backup: Backup; skipped: number } => {
  const parsed = parseBackupText(text);
  if ('problem' in parsed) throw new BackupError(backupProblemCopy(parsed.problem));
  return { backup: parsed.backup, skipped: parsed.skipped };
};

/**
 * Lets the listener pick a backup file and adds it to this phone.
 *
 * The picker accepts every file type. A backup saved to Downloads from the share sheet is often
 * labelled application/octet-stream or text/plain rather than application/json, and a picker
 * filtered to JSON shows it greyed out and untappable. The file is checked after it is picked
 * instead: size first, then that it parses as a LuvLyrics backup.
 * @returns What was added, or null when the listener backed out.
 */
export const importSongsFromJson = async (): Promise<ImportSummary | null> => {
  const result = await DocumentPicker.getDocumentAsync({
    type: '*/*',
    copyToCacheDirectory: true,
    multiple: false,
  });

  if (result.canceled || !result.assets || result.assets.length === 0) {
    return null;
  }

  const asset = result.assets[0];
  if (typeof asset.size === 'number' && asset.size > BACKUP_LIMITS.maxBytes) {
    throw new BackupError(backupProblemCopy('too-large'));
  }
  const info = await FileSystem.getInfoAsync(asset.uri);
  if (info.exists && 'size' in info && typeof info.size === 'number' && info.size > BACKUP_LIMITS.maxBytes) {
    throw new BackupError(backupProblemCopy('too-large'));
  }

  let text: string;
  try {
    text = await FileSystem.readAsStringAsync(asset.uri, { encoding: FileSystem.EncodingType.UTF8 });
  } catch {
    throw new BackupError('Could not open that file. Copy it to this phone and try again.');
  }
  const { backup, skipped } = readBackupText(text);
  return importBackup(backup, skipped);
};

/**
 * Get storage usage info
 * @returns Object with total size in bytes and formatted string
 */
export const getStorageInfo = async (): Promise<{ bytes: number; formatted: string }> => {
  const docDir = FileSystem.documentDirectory;
  if (!docDir) return { bytes: 0, formatted: '0 KB' };

  try {
    const info = await FileSystem.getInfoAsync(docDir);
    const bytes = info.exists && 'size' in info ? info.size : 0;

    // Format bytes
    if (bytes < 1024) return { bytes, formatted: `${bytes} B` };
    if (bytes < 1024 * 1024) return { bytes, formatted: `${(bytes / 1024).toFixed(1)} KB` };
    return { bytes, formatted: `${(bytes / (1024 * 1024)).toFixed(1)} MB` };
  } catch {
    return { bytes: 0, formatted: '0 KB' };
  }
};
