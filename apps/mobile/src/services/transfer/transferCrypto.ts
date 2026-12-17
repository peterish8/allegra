/**
 * Move to a new phone: the transfer code and the encryption behind it.
 *
 * The old phone makes a random code, encrypts the backup with a key derived from it, and uploads
 * only the encrypted bytes. The new phone gets the same code from the QR or the keyboard, derives
 * the same key and decrypts. The key and the code never leave the two phones:
 *
 *   code (16 characters, 75 random bits + 1 check character)
 *     ├─ HKDF-SHA256 "lookup" → 32-byte id the server files the backup under
 *     └─ HKDF-SHA256 "key"    → AES-256-GCM key, never sent anywhere
 *
 * The two outputs are independent, so knowing the lookup id says nothing about the key. Guessing
 * the code means searching 2^75 values; the server also limits guesses and deletes the backup
 * after one download or ten minutes. GCM authenticates the data, so a changed or swapped upload
 * fails to decrypt instead of importing something else.
 *
 * Envelope: "LLM1" (4 bytes) | nonce (12) | ciphertext + tag (16). The plaintext is the backup JSON,
 * gzipped. Pure apart from the random source, which is passed in (expo-crypto on the phone).
 */
/* eslint-disable no-bitwise -- base32 digits and gzip's little-endian size field are bit fields. */
import { gcm } from '@noble/ciphers/aes';
import { hkdf } from '@noble/hashes/hkdf';
import { sha256 } from '@noble/hashes/sha2';
import { bytesToHex, utf8ToBytes } from '@noble/hashes/utils';
import { gunzipSync, gzipSync, strFromU8, strToU8 } from 'fflate';

export type RandomBytes = (length: number) => Uint8Array;

/** Crockford base32: no I, L, O or U, so nothing reads as another character. */
export const CODE_ALPHABET = '0123456789ABCDEFGHJKMNPQRSTVWXYZ';
export const CODE_LENGTH = 16;
/** What the QR holds. Upper case and a colon keep it in QR's compact alphanumeric mode. */
export const QR_PREFIX = 'LUVLYRICS-MOVE:';

const MAGIC = utf8ToBytes('LLM1');
const SALT = utf8ToBytes('luvlyrics-move-v1');
const NONCE_BYTES = 12;
const TAG_BYTES = 16;
/** Refuse to unzip a backup that claims to be bigger than this (a zip bomb). */
const MAX_PLAIN_BYTES = 64 * 1024 * 1024;

export class TransferCryptoError extends Error {}

const checkChar = (body: string): string =>
  CODE_ALPHABET[sha256(utf8ToBytes(`luvlyrics-move-check:${body}`))[0] & 31];

/** A new code: 15 random characters (rejection-free, 32 divides 256) and a check character. */
export const newTransferCode = (random: RandomBytes): string => {
  const bytes = random(CODE_LENGTH - 1);
  if (bytes.length !== CODE_LENGTH - 1) throw new TransferCryptoError('random source failed');
  let body = '';
  for (const byte of bytes) body += CODE_ALPHABET[byte & 31];
  return body + checkChar(body);
};

/** XXXX-XXXX-XXXX-XXXX, for reading aloud or typing. */
export const formatTransferCode = (code: string): string => code.replace(/(.{4})(?=.)/g, '$1-');

export type CodeCheck = { ok: true; code: string } | { ok: false; reason: 'short' | 'typo' };

/**
 * Reads a code as typed or scanned: case, spaces and dashes do not matter, O reads as 0 and
 * I or L as 1, and the QR prefix is accepted. The check character catches about 31 in 32
 * typos locally, so most typos are caught before they cost one of the server's limited guesses.
 */
export const readTransferCode = (input: string): CodeCheck => {
  let text = input.trim().toUpperCase();
  if (text.startsWith(QR_PREFIX)) text = text.slice(QR_PREFIX.length);
  text = text.replace(/[\s-]/g, '').replace(/O/g, '0').replace(/[IL]/g, '1');
  if (text.length < CODE_LENGTH) return { ok: false, reason: 'short' };
  if (text.length > CODE_LENGTH) return { ok: false, reason: 'typo' };
  for (const ch of text) if (!CODE_ALPHABET.includes(ch)) return { ok: false, reason: 'typo' };
  const body = text.slice(0, -1);
  if (checkChar(body) !== text.slice(-1)) return { ok: false, reason: 'typo' };
  return { ok: true, code: text };
};

export const qrPayload = (code: string): string => `${QR_PREFIX}${code}`;

export interface TransferKeys {
  /** Hex id the server stores the encrypted backup under. */
  readonly lookup: string;
  /** AES-256 key. Stays on the phone. */
  readonly key: Uint8Array;
}

export const deriveTransferKeys = (code: string): TransferKeys => {
  const ikm = utf8ToBytes(code);
  return {
    lookup: bytesToHex(hkdf(sha256, ikm, SALT, 'lookup', 32)),
    key: hkdf(sha256, ikm, SALT, 'key', 32),
  };
};

export const sealBackup = (json: string, key: Uint8Array, random: RandomBytes): Uint8Array => {
  const nonce = random(NONCE_BYTES);
  if (nonce.length !== NONCE_BYTES) throw new TransferCryptoError('random source failed');
  const sealed = gcm(key, nonce, MAGIC).encrypt(gzipSync(strToU8(json), { level: 6 }));
  const out = new Uint8Array(MAGIC.length + NONCE_BYTES + sealed.length);
  out.set(MAGIC, 0);
  out.set(nonce, MAGIC.length);
  out.set(sealed, MAGIC.length + NONCE_BYTES);
  return out;
};

/** Decrypts and unzips. Throws TransferCryptoError when the bytes were changed, are not ours, or are too big. */
export const openBackup = (blob: Uint8Array, key: Uint8Array): string => {
  if (blob.length < MAGIC.length + NONCE_BYTES + TAG_BYTES) throw new TransferCryptoError('too short');
  for (let i = 0; i < MAGIC.length; i++) if (blob[i] !== MAGIC[i]) throw new TransferCryptoError('not a transfer');
  const nonce = blob.subarray(MAGIC.length, MAGIC.length + NONCE_BYTES);
  let zipped: Uint8Array;
  try {
    zipped = gcm(key, nonce, MAGIC).decrypt(blob.subarray(MAGIC.length + NONCE_BYTES));
  } catch {
    throw new TransferCryptoError('could not decrypt');
  }
  // gzip's last four bytes are the unzipped size (mod 2^32): check it before unzipping anything.
  if (zipped.length < 18) throw new TransferCryptoError('not gzip');
  const n = zipped.length;
  const size = (zipped[n - 4] | (zipped[n - 3] << 8) | (zipped[n - 2] << 16) | (zipped[n - 1] << 24)) >>> 0;
  if (size > MAX_PLAIN_BYTES) throw new TransferCryptoError('too large');
  let plain: Uint8Array;
  try {
    plain = gunzipSync(zipped, { out: new Uint8Array(size) });
  } catch {
    throw new TransferCryptoError('not gzip');
  }
  if (plain.length !== size) throw new TransferCryptoError('size mismatch');
  return strFromU8(plain);
};
