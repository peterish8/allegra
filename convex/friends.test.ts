/// <reference types="vite/client" />
import { convexTest } from 'convex-test';
import presenceTest from '@convex-dev/presence/test';
import rateLimiterTest from '@convex-dev/rate-limiter/test';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { api, internal } from './_generated/api';
import schema from './schema';

const modules = { ...import.meta.glob('./**/*.ts'), ...import.meta.glob('./_generated/*.js') };
const song = { ref: 'saavn:test', title: 'Test song', artist: 'Someone', artwork: 'https://example.test/c.jpg', duration: 180 };
const TABLES = ['handles', 'friendships', 'blocks', 'moments', 'momentReactions', 'listening', 'knocks', 'nearby'] as const;

function backend() {
  const t = convexTest(schema, modules);
  presenceTest.register(t);
  rateLimiterTest.register(t);
  return t;
}
type Backend = ReturnType<typeof backend>;
const as = (t: Backend, id: string) => t.withIdentity({ subject: `users:${id}|friends-test` });
async function join(t: Backend, id: string) {
  const who = as(t, id);
  await who.mutation(api.friends.claim, { name: id, adult: true });
  return who;
}
async function befriend(t: Backend, a: string, b: string) {
  await as(t, a).mutation(api.friends.ask, { name: b });
  await as(t, b).mutation(api.friends.answer, { name: a, yes: true });
}
function expectCode(promise: Promise<unknown>, code: string) {
  return expect(promise).rejects.toMatchObject({ data: expect.objectContaining({ code }) });
}

/** Owner has a live moment, is listening and has a nearby token. */
async function scene(t: Backend) {
  const owner = await join(t, 'owner');
  const pal = await join(t, 'pal');
  await befriend(t, 'owner', 'pal');
  const momentId = await owner.mutation(api.moments.leave, { song, startSec: 30, line: 'a line', words: 'listen' });
  await owner.mutation(api.friends.setShowListening, { on: true });
  await owner.mutation(api.knocks.playing, { song, positionSec: 10 });
  const { token } = await owner.mutation(api.nearby.open, {});
  return { owner, pal, momentId, token };
}

/** What [who] can see of the owner: nothing. */
async function seesNothing(who: ReturnType<typeof as>, momentId: Awaited<ReturnType<typeof scene>>['momentId'], token: string) {
  expect(await who.query(api.moments.friends, {})).toEqual([]);
  expect(await who.query(api.knocks.listening, {})).toEqual([]);
  expect(await who.query(api.knocks.incoming, {})).toEqual([]);
  expect(await who.query(api.knocks.sent, {})).toEqual([]);
  expect(await who.mutation(api.nearby.who, { tokens: [token] })).toEqual([]);
  await expectCode(who.mutation(api.moments.react, { id: momentId, emoji: '🔥' }), 'moment_gone');
  await expectCode(who.mutation(api.moments.report, { id: momentId, reason: 'abuse' }), 'moment_gone');
  await expectCode(who.mutation(api.knocks.knock, { name: 'owner', token }), 'not_found');
}

beforeEach(() => vi.useFakeTimers());
afterEach(() => vi.useRealTimers());

describe('who sees what', () => {
  it('shows a friend the moment, the listening and whose token it is', async () => {
    const t = backend();
    const { pal, owner, momentId, token } = await scene(t);
    expect((await pal.query(api.moments.friends, {}))[0]).toMatchObject({ from: { name: 'owner' }, moment: { line: 'a line' }, mine: null });
    expect(await pal.query(api.knocks.listening, {})).toHaveLength(1);
    expect((await pal.mutation(api.nearby.who, { tokens: [token, 'ff'] })).map(x => x.from.name)).toEqual(['owner']);
    await pal.mutation(api.moments.react, { id: momentId, emoji: '🔥' });
    await pal.mutation(api.moments.react, { id: momentId, song });
    const mine = await owner.query(api.moments.mine, {});
    expect(mine?.reactions).toEqual([{ name: 'pal', displayName: 'pal', song }]);
  });

  it('shows a stranger, a former friend, a blocked person and a blocker nothing', async () => {
    for (const how of ['stranger', 'former', 'blocked', 'blocker'] as const) {
      const t = backend();
      const { owner, pal, momentId, token } = await scene(t);
      let other = pal;
      await pal.mutation(api.knocks.knock, { name: 'owner' });
      await pal.mutation(api.moments.react, { id: momentId, emoji: '✨' });
      if (how === 'stranger') other = await join(t, 'stranger');
      if (how === 'former') await owner.mutation(api.friends.remove, { name: 'pal' });
      if (how === 'blocked') await owner.mutation(api.friends.block, { name: 'pal' });
      if (how === 'blocker') await pal.mutation(api.friends.block, { name: 'owner' });
      await seesNothing(other, momentId, token);
      if (how !== 'stranger') {
        expect((await owner.query(api.moments.mine, {}))?.reactions, how).toEqual([]);
        expect(await owner.query(api.knocks.incoming, {}), how).toEqual([]);
      }
    }
  });

  it('refuses a signed-out caller', async () => {
    const t = backend();
    const { momentId, token } = await scene(t);
    expect(await t.query(api.friends.me, {})).toBeNull();
    for (const refused of [
      t.query(api.friends.list, {}), t.query(api.moments.friends, {}), t.query(api.moments.mine, {}), t.query(api.moments.diary, {}),
      t.query(api.knocks.listening, {}), t.query(api.knocks.incoming, {}), t.query(api.knocks.sent, {}),
      t.mutation(api.nearby.who, { tokens: [token] }), t.mutation(api.moments.react, { id: momentId, emoji: '🔥' }),
      t.mutation(api.knocks.knock, { name: 'owner' })
    ]) await expectCode(refused, 'unauthenticated');
  });
});

describe('names and asking', () => {
  it('treats two handles that differ only in capitals as one, keeps words back and asks for 16', async () => {
    const t = backend();
    await as(t, 'a').mutation(api.friends.claim, { name: 'Arun_K', adult: true });
    await expectCode(as(t, 'b').mutation(api.friends.claim, { name: 'arun_k', adult: true }), 'name_taken');
    await expectCode(as(t, 'b').mutation(api.friends.claim, { name: 'Ad.min', adult: true }), 'name_reserved');
    await expectCode(as(t, 'b').mutation(api.friends.claim, { name: 'no spaces', adult: true }), 'invalid_name');
    await expectCode(as(t, 'b').mutation(api.friends.claim, { name: 'bina' }), 'needs_adult');
    await expectCode(as(t, 'a').mutation(api.friends.claim, { name: 'arun2' }), 'too_soon');
    vi.advanceTimersByTime(15 * 24 * 60 * 60 * 1000);
    await expect(as(t, 'a').mutation(api.friends.claim, { name: 'arun2' })).resolves.toBe('arun2');
  });

  it('changes the shown name at any time, and takes out what cannot be seen', async () => {
    const t = backend();
    const who = await join(t, 'owner');
    await who.mutation(api.friends.claim, { name: 'owner', displayName: '  Ow\u{202e}n\u{200b}er\n One ' });
    expect(await who.query(api.friends.me, {})).toMatchObject({ name: 'owner', displayName: 'Owner One' });
    await who.mutation(api.friends.claim, { name: 'owner', displayName: `${'a'.repeat(39)}🎧🎧` });
    expect(await who.query(api.friends.me, {})).toMatchObject({ displayName: `${'a'.repeat(39)}🎧` });
    await who.mutation(api.friends.claim, { name: 'owner', displayName: '\u{200b}' });
    expect(await who.query(api.friends.me, {})).toMatchObject({ displayName: 'owner' });
    await expectCode(who.mutation(api.friends.claim, { name: 'other' }), 'too_soon');
  });

  it('finds by the start of a name without ids, and not the blocked', async () => {
    const t = backend();
    const a = await join(t, 'aaaa');
    const b = await join(t, 'arun');
    expect(await a.mutation(api.friends.search, { prefix: 'ar' })).toEqual([]);
    expect(await a.mutation(api.friends.search, { prefix: 'ARU' })).toEqual([{ name: 'arun', displayName: 'arun' }]);
    await b.mutation(api.friends.block, { name: 'aaaa' });
    expect(await a.mutation(api.friends.search, { prefix: 'aru' })).toEqual([]);
    expect(await b.mutation(api.friends.search, { prefix: 'aaa' })).toEqual([]);
    await expectCode(a.mutation(api.friends.ask, { name: 'arun' }), 'not_found');
    await b.mutation(api.friends.unblock, { name: 'aaaa' });
    await expect(a.mutation(api.friends.ask, { name: 'arun' })).resolves.toBe('asked');
  });

  it('says nothing about a no, and makes friends of two who ask each other', async () => {
    const t = backend();
    const a = await join(t, 'ann');
    const b = await join(t, 'bob');
    await a.mutation(api.friends.ask, { name: 'bob' });
    const before = await a.query(api.friends.list, {});
    await b.mutation(api.friends.answer, { name: 'ann', yes: false });
    expect(await a.query(api.friends.list, {})).toEqual(before);
    await expect(a.mutation(api.friends.ask, { name: 'bob' })).resolves.toBe('asked');
    expect((await b.query(api.friends.list, {})).asks).toEqual([]);
    await expect(b.mutation(api.friends.ask, { name: 'ann' })).resolves.toBe('friends');
    expect((await a.query(api.friends.list, {})).friends.map(f => f.name)).toEqual(['bob']);
  });

  it('holds the limits on open asks, searches and moments', async () => {
    const t = backend();
    const a = await join(t, 'limited');
    for (let i = 0; i < 21; i++) await join(t, `other${i}`);
    for (let i = 0; i < 20; i++) await a.mutation(api.friends.ask, { name: `other${i}` });
    await expectCode(a.mutation(api.friends.ask, { name: 'other20' }), 'asks_full');
    for (let i = 0; i < 60; i++) await a.mutation(api.friends.search, { prefix: 'oth' });
    await expectCode(a.mutation(api.friends.search, { prefix: 'oth' }), 'rate_limited');
    for (let i = 0; i < 10; i++) await a.mutation(api.moments.leave, { song, startSec: i });
    await expectCode(a.mutation(api.moments.leave, { song, startSec: 1 }), 'rate_limited');
    const diary = await a.query(api.moments.diary, {});
    expect(diary.items).toHaveLength(10);
    expect((await a.query(api.moments.mine, {}))?.moment.startSec).toBe(9);
  });
});

describe('knocking', () => {
  it('looks the same after Later as after silence', async () => {
    const t = backend();
    const { owner, pal } = await scene(t);
    const { id } = await pal.mutation(api.knocks.knock, { name: 'owner' });
    const silent = await pal.query(api.knocks.sent, {});
    await owner.mutation(api.knocks.later, { id });
    expect(await owner.query(api.knocks.incoming, {})).toEqual([]);
    expect(await pal.query(api.knocks.sent, {})).toEqual(silent);
    await expect(pal.mutation(api.knocks.knock, { name: 'owner' })).resolves.toMatchObject({ id });
    vi.advanceTimersByTime(61_000);
    expect(await pal.query(api.knocks.sent, {})).toEqual([]);
    await t.finishInProgressScheduledFunctions();
    await t.mutation(internal.knocks.sweep, {});
    expect(await t.run(ctx => ctx.db.query('knocks').collect())).toEqual([]);
  });

  it('only hands over a room the receiver hosts, to the knocker alone', async () => {
    const t = backend();
    const { owner, pal } = await scene(t);
    const { id } = await pal.mutation(api.knocks.knock, { name: 'owner' });
    const someone = await join(t, 'someone');
    const theirs = await someone.mutation(api.luvLink.createRoom, { displayName: 'Someone' });
    await expectCode(owner.mutation(api.knocks.letIn, { id, code: theirs.code }), 'not_your_room');
    await expectCode(pal.mutation(api.knocks.letIn, { id, code: theirs.code }), 'knock_gone');
    const own = await owner.mutation(api.luvLink.createRoom, { displayName: 'Owner' });
    await owner.mutation(api.knocks.letIn, { id, code: own.code });
    expect((await pal.query(api.knocks.sent, {}))[0]?.code).toBe(own.code);
    expect(await owner.query(api.knocks.sent, {})).toEqual([]);
    expect(await someone.query(api.knocks.sent, {})).toEqual([]);
    await pal.mutation(api.knocks.cancel, { id });
    expect(await t.run(ctx => ctx.db.query('knocks').collect())).toEqual([]);
  });

  it('asks any friend, also one who listens to nothing or keeps it to themselves', async () => {
    const t = backend();
    const { owner, pal, token } = await scene(t);
    await owner.mutation(api.friends.setShowListening, { on: false });
    expect(await t.run(ctx => ctx.db.query('listening').collect())).toEqual([]);
    await expect(owner.mutation(api.knocks.playing, { song })).resolves.toBe(false);
    const { id } = await pal.mutation(api.knocks.knock, { name: 'owner' });
    expect((await owner.query(api.knocks.incoming, {})).map(k => k.id)).toEqual([id]);
    // An older phone beside them still sends the token it heard.
    await expect(pal.mutation(api.knocks.knock, { name: 'owner', token })).resolves.toMatchObject({ id });
    await expectCode((await join(t, 'nobody')).mutation(api.knocks.knock, { name: 'owner' }), 'not_found');
    await owner.mutation(api.nearby.close, {});
    expect(await pal.mutation(api.nearby.who, { tokens: [token] })).toEqual([]);
  });

  it('ends both ways once the two are in one room', async () => {
    const t = backend();
    const { owner, pal } = await scene(t);
    await pal.mutation(api.friends.setShowListening, { on: true });
    await pal.mutation(api.knocks.knock, { name: 'owner' });
    await owner.mutation(api.knocks.knock, { name: 'pal' });
    const { code } = await owner.mutation(api.luvLink.createRoom, { displayName: 'Owner' });
    await pal.mutation(api.luvLink.joinRoom, { code, displayName: 'Pal' });
    for (const who of [owner, pal]) {
      expect(await who.query(api.knocks.incoming, {})).toEqual([]);
      expect(await who.query(api.knocks.sent, {})).toEqual([]);
    }
  });
});

it('shows the chosen colours to friends and in a room, and not to strangers', async () => {
  const t = backend();
  const { owner, pal, momentId } = await scene(t);
  expect((await pal.query(api.friends.list, {})).friends[0]).not.toHaveProperty('flow');
  await owner.mutation(api.friends.setFlow, { flow: 'Aurora' });
  expect((await pal.query(api.friends.list, {})).friends).toEqual([{ name: 'owner', displayName: 'owner', flow: 'Aurora' }]);
  expect(await owner.query(api.friends.me, {})).toMatchObject({ flow: 'Aurora' });
  const stranger = await join(t, 'stranger');
  expect(await stranger.mutation(api.friends.search, { prefix: 'own' })).toEqual([{ name: 'owner', displayName: 'owner' }]);
  // What is said to a moment carries the person too.
  await pal.mutation(api.friends.setFlow, { flow: 'Rose' });
  await pal.mutation(api.moments.react, { id: momentId, emoji: '🔥' });
  expect((await owner.query(api.moments.mine, {}))?.reactions).toEqual([{ name: 'pal', displayName: 'pal', flow: 'Rose', emoji: '🔥' }]);
  const { roomId } = await owner.mutation(api.luvLink.createRoom, { displayName: 'Owner' });
  expect((await owner.query(api.luvLink.getMembers, { roomId }))[0]).toMatchObject({ flow: 'Aurora' });
  await expectCode(as(t, 'noname').mutation(api.friends.setFlow, { flow: 'Gold' }), 'needs_name');
});

it('erasing an account leaves no row of it on either side, and the export holds its own', async () => {
  const t = backend();
  const { owner, pal, momentId } = await scene(t);
  await join(t, 'third');
  await as(t, 'third').mutation(api.friends.ask, { name: 'owner' });
  await owner.mutation(api.friends.answer, { name: 'third', yes: false });
  await pal.mutation(api.moments.react, { id: momentId, emoji: '❤️' });
  await pal.mutation(api.knocks.knock, { name: 'owner' });
  await join(t, 'blocker');
  await as(t, 'blocker').mutation(api.friends.block, { name: 'owner' });
  await owner.mutation(api.friends.block, { name: 'third' });
  process.env.CONVEX_SERVER_SECRET = 'test-secret';
  const secret = 'test-secret';
  const extras = await t.query(api.account.extras, { secret, userId: 'users:owner' });
  expect(extras.friends).toMatchObject({ name: 'owner', friends: ['pal'], moments: [{ line: 'a line' }] });
  await t.mutation(api.account.erase, { secret, userId: 'users:owner' });
  const left = await t.run(async ctx => (await Promise.all(TABLES.map(table => ctx.db.query(table).collect()))).flat());
  expect(left.map(row => JSON.stringify(row)).filter(row => row.includes('users:owner'))).toEqual([]);
});

describe('profile pictures', () => {
  const sent: { url: string; method?: string }[] = [];
  let answers = 204;
  beforeEach(() => {
    sent.length = 0;
    answers = 204;
    vi.stubEnv('FACES_URL', 'https://faces.test');
    vi.stubEnv('FACES_SECRET', 'a test secret');
    vi.stubGlobal('fetch', async (url: string, init?: RequestInit) => { sent.push({ url, method: init?.method }); return new Response(null, { status: answers }); });
  });
  afterEach(() => { vi.unstubAllEnvs(); vi.unstubAllGlobals(); });
  const settle = (t: Backend) => t.finishAllScheduledFunctions(vi.runAllTimers);
  const gone = () => sent.map(s => `${s.method} ${new URL(s.url).pathname.slice(1)}`);
  async function wear(who: ReturnType<typeof as>) {
    const { face } = await who.mutation(api.faces.begin, {});
    await who.mutation(api.faces.finish, { face });
    return face;
  }

  it('shows a picture to friends and to its owner, and never to strangers', async () => {
    const t = backend();
    const owner = await join(t, 'owner');
    const pal = await join(t, 'pal');
    const stranger = await join(t, 'stranger');
    await befriend(t, 'owner', 'pal');
    await owner.mutation(api.friends.ask, { name: 'stranger' });
    const { face, url } = await owner.mutation(api.faces.begin, {});
    expect(url).toMatch(new RegExp(`^https://faces\\.test/${face}\\?until=\\d+&sig=[0-9a-f]{64}$`));
    expect((await pal.query(api.friends.list, {})).friends[0]).not.toHaveProperty('picture');
    await owner.mutation(api.faces.finish, { face });
    const picture = `https://faces.test/${face}`;
    expect(await owner.query(api.friends.me, {})).toMatchObject({ picture, pictures: true });
    expect((await pal.query(api.friends.list, {})).friends).toEqual([{ name: 'owner', displayName: 'owner', picture }]);
    expect((await stranger.query(api.friends.list, {})).asks).toEqual([{ name: 'owner', displayName: 'owner' }]);
    expect(await stranger.mutation(api.friends.search, { prefix: 'own' })).toEqual([{ name: 'owner', displayName: 'owner' }]);
    await pal.mutation(api.friends.remove, { name: 'owner' });
    expect(JSON.stringify(await pal.query(api.friends.list, {}))).not.toContain(face);
  });

  it('takes the old picture off Cloudflare when it is changed, removed or the account goes', async () => {
    const t = backend();
    const owner = await join(t, 'owner');
    const first = await wear(owner);
    const second = await wear(owner);
    await settle(t);
    expect(gone()).toEqual([`DELETE ${first}`]);
    await owner.mutation(api.faces.remove, {});
    await settle(t);
    expect(gone()).toContain(`DELETE ${second}`);
    expect(await owner.query(api.friends.me, {})).not.toHaveProperty('picture');
    const third = await wear(owner);
    const { face: waiting } = await owner.mutation(api.faces.begin, {});
    vi.stubEnv('CONVEX_SERVER_SECRET', 'server');
    await t.mutation(api.account.erase, { secret: 'server', userId: 'users:owner' });
    await settle(t);
    expect(gone()).toEqual(expect.arrayContaining([`DELETE ${third}`, `DELETE ${waiting}`]));
  });

  it('tries again when Cloudflare does not answer', async () => {
    const t = backend();
    const owner = await join(t, 'owner');
    const face = await wear(owner);
    answers = 503;
    await owner.mutation(api.faces.remove, {});
    await settle(t);
    expect(gone().length).toBeGreaterThan(1);
    expect(new Set(gone())).toEqual(new Set([`DELETE ${face}`]));
  });

  it('takes only a picture this listener was given a place for, and says so when there is nowhere to keep one', async () => {
    const t = backend();
    const owner = await join(t, 'owner');
    const pal = await join(t, 'pal');
    const { face } = await owner.mutation(api.faces.begin, {});
    await expectCode(pal.mutation(api.faces.finish, { face }), 'not_found');
    vi.stubEnv('FACES_URL', '');
    await expectCode(pal.mutation(api.faces.begin, {}), 'faces_off');
    expect(await pal.query(api.friends.me, {})).toMatchObject({ pictures: false });
  });
});
