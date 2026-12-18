import assert from 'node:assert/strict';
import test from 'node:test';
import request from 'supertest';
import { createApp } from './app.js';
import { createServices } from './services.js';
import { WorldCupService } from './services/worldCup.js';
import { applyCupCommand, cupBracket, cupPreference, WORLD_CUP_SIZES, type CupView, type WorldCup } from './shared/worldCup.js';
import type { UnifiedSong } from './types.js';

const tracks: UnifiedSong[] = Array.from({ length: 64 }, (_, index) => ({
  id: `song-${index}`, title: `Track ${index}`, artist: `Artist ${index % 16}`, artwork: '', duration: 120,
  language: index % 2 ? 'tamil' : 'hindi', source: 'Saavn', hasLyrics: false, playCount: 0, streamUrl: ''
}));

test('every Cup size assigns a single winner, runner-up and third-place song', () => {
  for (const size of WORLD_CUP_SIZES) {
    let cup: WorldCup = { id: 'cup', name: 'Test Cup', description: '', mode: 'ai', status: 'playing', songs: tracks.slice(0, size),
      votes: [], revision: 0, updatedAt: 0 };
    for (let index = 0; index < size; index++) {
      const battle = cupBracket(cup).current;
      assert.ok(battle);
      assert.equal(battle.roundName === 'Third-place battle', index === size - 2);
      const vote = { action: 'vote' as const, revision: cup.revision, battleId: battle.id, winnerId: battle.songs[0].id };
      const next = applyCupCommand(cup, vote, index, Math.random);
      assert.ok('cup' in next);
      assert.deepEqual(applyCupCommand(next.cup, vote, index, Math.random), next);
      cup = next.cup;
    }
    assert.equal(cup.status, 'complete');
    const { podium, current } = cupBracket(cup);
    assert.equal(current, null);
    assert.equal(new Set(podium.map(song => song.id)).size, 3);
    const undone = applyCupCommand(cup, { action: 'undo', revision: cup.revision }, size, Math.random);
    assert.ok('cup' in undone);
    assert.equal(cupBracket(undone.cup).current?.roundName, 'Final');
    assert.equal(cupPreference([undone.cup]).comparisons, size - 1);
  }
});

test('replacing an entrant cannot introduce a second release of the same recording', () => {
  const song = tracks[0]!;
  const cup: WorldCup = { id: 'cup', name: 'Test Cup', description: '', mode: 'quick',
    status: 'ready', songs: tracks.slice(0, 8), votes: [], revision: 0, updatedAt: 0 };
  assert.deepEqual(applyCupCommand(cup, {
    action: 'replace', revision: 0, songId: tracks[1]!.id,
    song: { ...song, id: 'gaana:g1', source: 'Gaana', title: song.title + ' (From Film)' }
  }, 1, Math.random), { error: 'That action is unavailable for this Cup.' });
});

test('private app routes resume on another device and accept one winner per current battle', async () => {
  const services = createServices({ jwtSecret: 'world-cup-test', accountVerifier: {
    verify: async token => token.startsWith('convex:') ? { userId: token.slice(7), source: 'convex' } : null
  } });
  const worldCups = new WorldCupService({
    getSongs: async ids => tracks.filter(song => ids.includes(song.id)),
    search: async () => ({ results: tracks, source: 'Saavn' })
  }, () => services.auth.library);
  const server = createApp({ version: 'test', services: { ...services, worldCups }, rateLimit: false });
  const mobile = request(server);
  const web = request(server);
  const authorization = 'Bearer convex:listener';
  await web.get('/api/world-cup').expect(401);
  await web.get('/api/world-cup').set('Authorization', authorization).expect(200);
  const aiCup = await worldCups.createCurated('listener', {
    name: 'Soundtrack derby', description: 'A private AI Cup', songIds: tracks.slice(0, 8).map(song => song.id),
    matchupMode: 'ordered', roundNames: ['Opening face-off', 'Second act', 'Encore']
  });
  assert.equal(cupBracket(aiCup).current?.roundName, 'Opening face-off');
  assert.deepEqual(cupBracket(aiCup).current?.songs.map(song => song.id), ['song-0', 'song-1']);
  const invitations = (await mobile.get('/api/world-cup').set('Authorization', authorization).expect(200)).body.data;
  assert.ok(invitations.some((cup: CupView) => cup.id === aiCup.id && cup.status === 'ready' && cup.mode === 'ai'));
  const draft = (await web.post('/api/world-cup/quick').set('Authorization', authorization)
    .send({ size: 8, pool: 'surprise' }).expect(201)).body.data as CupView;
  const path = `/api/world-cup/${draft.id}`;
  await mobile.get(path).set('Authorization', 'Bearer convex:someone-else').expect(404);
  const replacement = tracks.find(track => !draft.songs.some(song => song.id === track.id));
  assert.ok(replacement);
  const replaced = (await web.post(`${path}/action`).set('Authorization', authorization).send({
    action: 'replace', revision: draft.revision, songId: draft.songs[0]!.id, replacementId: replacement.id
  }).expect(200)).body.data as CupView;
  assert.deepEqual(replaced.songs.map(song => song.id), [replacement.id, ...draft.songs.slice(1).map(song => song.id)]);
  const onPhone = (await mobile.get(path).set('Authorization', authorization).expect(200)).body.data as CupView;
  assert.deepEqual(onPhone.songs, replaced.songs);
  const started = (await web.post(`${path}/action`).set('Authorization', authorization).send({ action: 'start', revision: replaced.revision }).expect(200)).body.data as CupView;
  assert.ok((await mobile.get('/api/world-cup').set('Authorization', authorization).expect(200)).body.data.some((cup: CupView) => cup.id === draft.id && cup.status === 'playing'));
  const battle = started.current;
  assert.ok(battle);
  const vote = { action: 'vote', revision: started.revision, battleId: battle.id, winnerId: battle.songs[0].id };
  await web.post(`${path}/action`).set('Authorization', authorization).send(vote).expect(200);
  await mobile.post(`${path}/action`).set('Authorization', authorization).send({ ...vote, winnerId: battle.songs[1].id }).expect(409);
  const replay = (await mobile.post(`${path}/action`).set('Authorization', authorization).send(vote).expect(200)).body.data as CupView;
  assert.equal(replay.votes.length, 1);
  assert.notEqual(replay.current?.id, battle.id);
});
