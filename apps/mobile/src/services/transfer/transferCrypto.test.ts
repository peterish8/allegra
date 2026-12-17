import { randomBytes } from 'crypto';

import {
  CODE_ALPHABET, CODE_LENGTH, TransferCryptoError, deriveTransferKeys, formatTransferCode, newTransferCode, openBackup,
  qrPayload, readTransferCode, sealBackup,
} from './transferCrypto';

const random = (n: number) => new Uint8Array(randomBytes(n));
const json = JSON.stringify({ app: 'luvlyrics', version: 2, songs: [{ id: 's1', title: 'Kesariya', lyrics: [] }] });

describe('transfer code', () => {
  it('is 16 characters from the unambiguous alphabet and reads back from the QR and the keyboard', () => {
    const code = newTransferCode(random);
    expect(code).toHaveLength(CODE_LENGTH);
    expect([...code].every(ch => CODE_ALPHABET.includes(ch))).toBe(true);
    expect(formatTransferCode(code)).toMatch(/^[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}$/);
    expect(readTransferCode(qrPayload(code))).toEqual({ ok: true, code });
    const typed = ` ${formatTransferCode(code).toLowerCase().replace(/0/g, 'o').replace(/1/g, 'l')} `;
    expect(readTransferCode(typed)).toEqual({ ok: true, code });
  });

  it('catches a mistyped character before anything is sent', () => {
    const code = newTransferCode(random);
    let caught = 0;
    for (let pos = 0; pos < CODE_LENGTH; pos++) {
      for (const ch of CODE_ALPHABET) {
        if (ch === code[pos]) continue;
        if (!readTransferCode(code.slice(0, pos) + ch + code.slice(pos + 1)).ok) caught++;
      }
    }
    // One check character: about 31 in 32 single-character typos.
    expect(caught / (CODE_LENGTH * 31)).toBeGreaterThan(0.9);
    expect(readTransferCode(code.slice(0, 10))).toEqual({ ok: false, reason: 'short' });
    expect(readTransferCode(`${code}X`)).toEqual({ ok: false, reason: 'typo' });
    expect(readTransferCode(`${code.slice(0, -1)}U`)).toEqual({ ok: false, reason: 'typo' });
  });

  it('never repeats in practice', () => {
    const codes = new Set(Array.from({ length: 2000 }, () => newTransferCode(random)));
    expect(codes.size).toBe(2000);
  });

  it('refuses to make a code from a broken random source', () => {
    expect(() => newTransferCode(() => new Uint8Array(3))).toThrow(TransferCryptoError);
  });
});

describe('transfer keys and encryption', () => {
  it('derives a lookup id and a separate key from the code', () => {
    const keys = deriveTransferKeys('Z9WDRC4ANYVD6HN5');
    expect(keys.lookup).toMatch(/^[0-9a-f]{64}$/);
    expect(keys.key).toHaveLength(32);
    expect(Buffer.from(keys.key).toString('hex')).not.toBe(keys.lookup);
    expect(deriveTransferKeys('Z9WDRC4ANYVD6HN5')).toEqual(keys);
    expect(deriveTransferKeys('Z9WDRC4ANYVD6HN6').lookup).not.toBe(keys.lookup);
  });

  it('round-trips a backup, and the upload holds none of it in the clear', () => {
    const { key } = deriveTransferKeys(newTransferCode(random));
    const blob = sealBackup(json, key, random);
    expect(Buffer.from(blob).toString('latin1')).not.toContain('Kesariya');
    expect(openBackup(blob, key)).toBe(json);
  });

  it('uses a fresh nonce every time', () => {
    const { key } = deriveTransferKeys(newTransferCode(random));
    expect(Buffer.from(sealBackup(json, key, random)).equals(Buffer.from(sealBackup(json, key, random)))).toBe(false);
  });

  it('refuses a changed upload, the wrong code and foreign bytes', () => {
    const { key } = deriveTransferKeys(newTransferCode(random));
    const blob = sealBackup(json, key, random);
    const tampered = blob.slice();
    tampered[tampered.length - 20] ^= 1;
    expect(() => openBackup(tampered, key)).toThrow(TransferCryptoError);
    expect(() => openBackup(blob, deriveTransferKeys(newTransferCode(random)).key)).toThrow(TransferCryptoError);
    expect(() => openBackup(new Uint8Array(64), key)).toThrow(TransferCryptoError);
    expect(() => openBackup(blob.slice(0, 10), key)).toThrow(TransferCryptoError);
  });
});
