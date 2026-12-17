/**
 * Move to a new phone: talks to the transfer routes in convex/transfers.ts.
 *
 * Send: make a code, encrypt the whole-library backup with it, upload the encrypted bytes.
 * Receive: read the code, download those bytes once, decrypt, check every field, add to the library.
 * Only encrypted bytes and a one-way id of the code ever leave the phone (transferCrypto.ts).
 */
import { getRandomBytes } from 'expo-crypto';
import { ALLEGRA_CONVEX_URL } from '../account/config';
import type { ImportSummary } from '../../utils/backupFormat';
import { BackupError, backupJson, importBackup, readBackupText } from '../../utils/exportImport';
import {
  TransferCryptoError,
  deriveTransferKeys,
  newTransferCode,
  openBackup,
  readTransferCode,
  sealBackup,
} from './transferCrypto';

/** Kept in step with convex/transfers.ts. */
export const TRANSFER_TTL_MS = 10 * 60 * 1000;
export const MAX_TRANSFER_BYTES = 16 * 1024 * 1024;
const REQUEST_TIMEOUT_MS = 90_000;
/** The countdown ends a little before the server deletes the backup, so a code shown as live always works. */
const COUNTDOWN_MARGIN_MS = 15_000;

export type TransferProblem = 'offline' | 'not-found' | 'busy' | 'too-big' | 'unavailable' | 'broken' | 'short' | 'typo';

export class TransferError extends Error {
  constructor(readonly problem: TransferProblem) {
    super(transferProblemCopy(problem));
  }
}

export const transferProblemCopy = (problem: TransferProblem): string => {
  switch (problem) {
    case 'offline': return 'Could not reach LuvLyrics. Check your internet and try again.';
    case 'not-found': return 'That code has expired or was already used. Make a new one on your old phone.';
    case 'busy': return 'Too many tries right now. Wait a minute and try again.';
    case 'too-big': return 'Your library is too big to move with a code. Use Export library instead.';
    case 'unavailable': return 'Moving with a code is not ready yet. Use Export library for now.';
    case 'broken': return 'That backup could not be opened. Make a new code on your old phone.';
    case 'short': return 'The code has 16 letters and numbers. Check you typed all of it.';
    case 'typo': return 'That code has a typo. Check each letter and number.';
  }
};

const random = (length: number): Uint8Array => getRandomBytes(length);

/** The deployment's HTTP host: https://name.convex.cloud serves functions, https://name.convex.site serves routes. */
export const transferSiteUrl = (): string => {
  const explicit = process.env.EXPO_PUBLIC_ALLEGRA_CONVEX_SITE_URL;
  if (explicit) return explicit.replace(/\/+$/, '');
  return ALLEGRA_CONVEX_URL.replace(/\.convex\.cloud$/, '.convex.site');
};

async function post(path: string, init: { headers: Record<string, string>; body: ArrayBuffer | string }): Promise<Response> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
  try {
    return await fetch(`${transferSiteUrl()}${path}`, { method: 'POST', headers: init.headers, body: init.body, signal: controller.signal });
  } catch {
    throw new TransferError('offline');
  } finally {
    clearTimeout(timer);
  }
}

/** Our routes always answer JSON errors; anything else (Convex's "no matching route") means they are not deployed. */
async function errorOf(response: Response): Promise<string | null> {
  try {
    const body: unknown = await response.json();
    if (typeof body === 'object' && body !== null && typeof (body as { error?: unknown }).error === 'string') {
      return (body as { error: string }).error;
    }
  } catch {
    // Not ours.
  }
  return null;
}

async function failure(response: Response): Promise<TransferError> {
  const error = await errorOf(response);
  if (error === null) return new TransferError('unavailable');
  if (response.status === 429) return new TransferError('busy');
  if (response.status === 413) return new TransferError('too-big');
  if (response.status === 404) return new TransferError('not-found');
  return new TransferError('broken');
}

export interface SentTransfer {
  readonly code: string;
  /** Phone clock: when to stop showing the code. */
  readonly showUntilMs: number;
}

/** Encrypts and uploads this phone's whole library. Throws TransferError. */
export async function sendLibrary(): Promise<SentTransfer> {
  const json = await backupJson();
  // A fresh code on the rare chance the id is already waiting on the server.
  for (let attempt = 0; attempt < 3; attempt++) {
    const code = newTransferCode(random);
    const { lookup, key } = deriveTransferKeys(code);
    const sealed = sealBackup(json, key, random);
    if (sealed.byteLength > MAX_TRANSFER_BYTES) throw new TransferError('too-big');
    const startedAt = Date.now();
    const body = sealed.buffer.slice(sealed.byteOffset, sealed.byteOffset + sealed.byteLength) as ArrayBuffer;
    const response = await post('/transfer/send', {
      headers: { 'Content-Type': 'application/octet-stream', 'X-Transfer-Id': lookup },
      body,
    });
    if (response.ok) return { code, showUntilMs: startedAt + TRANSFER_TTL_MS - COUNTDOWN_MARGIN_MS };
    if (response.status === 409) continue;
    throw await failure(response);
  }
  throw new TransferError('busy');
}

/** Deletes the waiting backup now. Best effort: it expires on its own anyway. */
export async function stopSharing(code: string): Promise<void> {
  try {
    const { lookup } = deriveTransferKeys(code);
    await post('/transfer/cancel', { headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ id: lookup }) });
  } catch {
    // The server deletes it within ten minutes regardless.
  }
}

/**
 * Downloads, decrypts, checks and adds a library sent from another phone.
 * Throws TransferError for code and network problems, BackupError for a backup that fails the checks.
 */
export async function receiveLibrary(input: string): Promise<ImportSummary> {
  const read = readTransferCode(input);
  if ('reason' in read) throw new TransferError(read.reason);
  const { lookup, key } = deriveTransferKeys(read.code);
  const response = await post('/transfer/receive', { headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ id: lookup }) });
  if (!response.ok) throw await failure(response);

  // The server has already given up the backup, so a dropped download reads as a network problem.
  let bytes: Uint8Array;
  try {
    bytes = new Uint8Array(await response.arrayBuffer());
  } catch {
    throw new TransferError('offline');
  }
  if (bytes.byteLength > MAX_TRANSFER_BYTES) throw new TransferError('broken');
  let json: string;
  try {
    json = openBackup(bytes, key);
  } catch (error) {
    if (error instanceof TransferCryptoError) throw new TransferError('broken');
    throw error;
  }
  const { backup, skipped } = readBackupText(json);
  return importBackup(backup, skipped);
}

export const transferErrorCopy = (error: unknown): string =>
  error instanceof TransferError || error instanceof BackupError
    ? error.message
    : 'Something went wrong. Try again.';
