import { randomBytes } from 'crypto';

jest.mock('expo-crypto', () => ({
  getRandomBytes: (n: number) => new Uint8Array(randomBytes(n)),
}));
jest.mock('../account/config', () => ({
  ALLEGRA_CONVEX_URL: 'https://example-deployment-123.convex.cloud',
}));

const SECRET_TITLE = 'Song nobody else should read';
const backup = { app: 'luvlyrics', version: 2, songs: [{ id: 's1', title: SECRET_TITLE }], playlists: [], likedOnline: [] };

jest.mock('../../utils/exportImport', () => {
  class BackupError extends Error {}
  return {
    BackupError,
    backupJson: jest.fn(async () => JSON.stringify(backup)),
    readBackupText: jest.fn((text: string) => ({ backup: JSON.parse(text), skipped: 0 })),
    importBackup: jest.fn(async () => ({ songs: 1, playlists: 0, likes: 0, alreadyHere: 0, skipped: 0 })),
  };
});

import { importBackup } from '../../utils/exportImport';
import { formatTransferCode } from './transferCrypto';
import { receiveLibrary, sendLibrary, stopSharing, transferSiteUrl, TransferError } from './transferClient';

type Call = { url: string; headers: Record<string, string>; body: ArrayBuffer | string };

/** A stand-in for convex/transfers.ts: stores bytes by id, hands them out once. */
function fakeServer() {
  const stored = new Map<string, Uint8Array<ArrayBuffer>>();
  const calls: Call[] = [];
  const fetchMock = jest.fn(async (url: string, init: { headers: Record<string, string>; body: ArrayBuffer | string }) => {
    calls.push({ url, headers: init.headers, body: init.body });
    const json = (status: number, body: object) => new Response(JSON.stringify(body), { status });
    if (url.endsWith('/transfer/send')) {
      stored.set(init.headers['X-Transfer-Id'], new Uint8Array(init.body as ArrayBuffer));
      return json(200, { expiresAtMs: Date.now() + 600_000 });
    }
    const id = (JSON.parse(init.body as string) as { id: string }).id;
    if (url.endsWith('/transfer/cancel')) { stored.delete(id); return json(200, { ok: true }); }
    const bytes = stored.get(id);
    if (!bytes) return json(404, { error: 'not_found' });
    stored.delete(id);
    return new Response(bytes, { status: 200 });
  });
  global.fetch = fetchMock as unknown as typeof fetch;
  return { stored, calls, fetchMock };
}

describe('transfer client', () => {
  beforeEach(() => jest.clearAllMocks());

  it('talks to the deployment HTTP host', () => {
    expect(transferSiteUrl()).toBe('https://example-deployment-123.convex.site');
  });

  it('moves a library from one phone to another and sends only encrypted bytes', async () => {
    const server = fakeServer();
    const sent = await sendLibrary();
    expect(sent.code).toMatch(/^[0-9A-Z]{16}$/);

    const upload = server.calls[0];
    expect(upload.url).toBe('https://example-deployment-123.convex.site/transfer/send');
    expect(upload.headers['X-Transfer-Id']).toMatch(/^[0-9a-f]{64}$/);
    const uploaded = Buffer.from(upload.body as ArrayBuffer);
    expect(uploaded.includes(Buffer.from(SECRET_TITLE))).toBe(false);
    expect(uploaded.includes(Buffer.from(sent.code))).toBe(false);
    expect(JSON.stringify(server.calls)).not.toContain(sent.code);

    // Typed sloppily on the new phone.
    const summary = await receiveLibrary(formatTransferCode(sent.code).toLowerCase());
    expect(summary.songs).toBe(1);
    expect(importBackup).toHaveBeenCalledWith(backup, 0);
    expect(server.stored.size).toBe(0);

    await expect(receiveLibrary(sent.code)).rejects.toThrow('expired or was already used');
  });

  it('catches a typo before asking the server', async () => {
    const server = fakeServer();
    const sent = await sendLibrary();
    const wrongLast = sent.code.slice(0, -1) + (sent.code.endsWith('0') ? '1' : '0');
    await expect(receiveLibrary(wrongLast)).rejects.toMatchObject({ problem: 'typo' });
    await expect(receiveLibrary('ABCD-EFGH')).rejects.toMatchObject({ problem: 'short' });
    expect(server.fetchMock).toHaveBeenCalledTimes(1);
  });

  it('stops sharing on request', async () => {
    const server = fakeServer();
    const sent = await sendLibrary();
    await stopSharing(sent.code);
    expect(server.stored.size).toBe(0);
  });

  it('turns server answers into words a listener can act on', async () => {
    const respond = (response: Response) => { global.fetch = jest.fn(async () => response) as unknown as typeof fetch; };
    const code = (await (async () => { fakeServer(); return (await sendLibrary()).code; })());

    respond(new Response('No matching routes found', { status: 404 }));
    await expect(receiveLibrary(code)).rejects.toMatchObject({ problem: 'unavailable' });
    respond(new Response(JSON.stringify({ error: 'rate_limited' }), { status: 429 }));
    await expect(receiveLibrary(code)).rejects.toMatchObject({ problem: 'busy' });
    respond(new Response(new Uint8Array([1, 2, 3]), { status: 200 }));
    await expect(receiveLibrary(code)).rejects.toMatchObject({ problem: 'broken' });

    global.fetch = jest.fn(async () => { throw new Error('network down'); }) as unknown as typeof fetch;
    await expect(receiveLibrary(code)).rejects.toBeInstanceOf(TransferError);
    await expect(sendLibrary()).rejects.toMatchObject({ problem: 'offline' });
  });
});
