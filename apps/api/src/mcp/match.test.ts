import assert from 'node:assert/strict';
import test from 'node:test';

import { classify, coreTitle, detectVersion, MATCH_THRESHOLD, normalize, rankCandidates, scoreCandidate, stripNoise, type MatchCandidate, type MatchRequest } from './match.js';

const song = (title: string, artist: string, extra: Partial<MatchCandidate> = {}): MatchCandidate => ({ title, artist, ...extra });

function resolve(request: MatchRequest, candidates: readonly MatchCandidate[]) {
  const outcome = classify(rankCandidates(request, candidates));
  return { status: outcome.status, best: outcome.best?.candidate };
}

test('normalize folds case, diacritics, punctuation and spacing', () => {
  assert.equal(normalize('  Kàdhal   Ennum--Thervu! '), 'kadhal ennum thervu');
  assert.equal(normalize('Ｓahana'), 'sahana');
  assert.equal(normalize('Rock & Roll'), 'rock and roll');
});

test('stripNoise drops "(From ...)" and "feat." packaging, coreTitle also drops version tags', () => {
  assert.equal(stripNoise('Sahana (From "Sivaji")'), 'Sahana');
  assert.equal(stripNoise('Sahana - From "Sivaji: The Boss"'), 'Sahana');
  assert.equal(stripNoise('Song (feat. Someone)'), 'Song');
  assert.equal(stripNoise('Song feat. Someone Else'), 'Song');
  assert.equal(coreTitle('Pavazha Malli (Unplugged)'), 'pavazha malli');
  assert.equal(coreTitle('One Name - Theme'), 'one name');
});

test('detectVersion reads the version from the title; no tag means original', () => {
  assert.equal(detectVersion('Sahana'), 'original');
  assert.equal(detectVersion('Sahana (From "Sivaji")'), 'original');
  assert.equal(detectVersion('Kadhal (Remix)'), 'remix');
  assert.equal(detectVersion('Kadhal - DJ Remix'), 'remix');
  assert.equal(detectVersion('Kadhal (Karaoke Version)'), 'karaoke');
  assert.equal(detectVersion('Kadhal (Instrumental)'), 'instrumental');
  assert.equal(detectVersion('Pavazha Malli (Unplugged)'), 'unplugged');
  assert.equal(detectVersion('Kadhal (Live at Chennai)'), 'live');
  assert.equal(detectVersion('One Name (Theme)'), 'theme');
  assert.equal(detectVersion('Kadhal (Reprise)'), 'reprise');
  assert.equal(detectVersion('Kadhal (Cover)'), 'cover');
  assert.equal(detectVersion('Kadhal (Sped Up)'), 'sped up');
  assert.equal(detectVersion('Kadhal (Slowed + Reverb)'), 'slowed');
  assert.equal(detectVersion('Kadhal Lo-Fi'), 'lofi');
  // "Live" and "Theme" in a real title are not a version.
  assert.equal(detectVersion('Live Your Life'), 'original');
  assert.equal(detectVersion('Theme of Love'), 'original');
});

test('Sahana: the 2026 song by the named artist beats the older Sivaji song, and without an artist it is ambiguous', () => {
  const candidates = [song('Sahana (From "Sivaji")', 'A.R. Rahman, Chinmayi'), song('Sahana', 'Siri Xander')];
  const picked = resolve({ title: 'Sahana', artist: 'Siri Xander' }, candidates);
  assert.equal(picked.status, 'matched');
  assert.equal(picked.best?.artist, 'Siri Xander');
  assert.equal(resolve({ title: 'Sahana' }, candidates).status, 'ambiguous');
  // Asking for an artist nobody in the list has never names a wrong song.
  assert.equal(resolve({ title: 'Sahana', artist: 'Someone Else' }, candidates).status, 'unmatched');
});

test('Yaathe is never "Yathe Yathe"', () => {
  assert.equal(resolve({ title: 'Yaathe' }, [song('Yathe Yathe', 'Anirudh')]).status, 'unmatched');
  const both = resolve({ title: 'Yaathe' }, [song('Yathe Yathe', 'Anirudh'), song('Yaathe', 'Sid Sriram')]);
  assert.equal(both.status, 'matched');
  assert.equal(both.best?.title, 'Yaathe');
});

test('One Name picks the original over "One Name (Theme)", and a theme alone is not a match', () => {
  const both = resolve({ title: 'One Name' }, [song('One Name (Theme)', 'Composer'), song('One Name', 'Composer')]);
  assert.equal(both.status, 'matched');
  assert.equal(both.best?.title, 'One Name');
  assert.equal(resolve({ title: 'One Name' }, [song('One Name (Theme)', 'Composer')]).status, 'unmatched');
  // Asking for the theme finds it.
  assert.equal(resolve({ title: 'One Name (Theme)' }, [song('One Name', 'Composer'), song('One Name (Theme)', 'Composer')]).best?.title, 'One Name (Theme)');
});

test('Pavazha Malli picks the original over the unplugged cut, and excludeVersions removes it', () => {
  const candidates = [song('Pavazha Malli (Unplugged)', 'Singer'), song('Pavazha Malli', 'Singer')];
  assert.equal(resolve({ title: 'Pavazha Malli' }, candidates).best?.title, 'Pavazha Malli');
  assert.equal(resolve({ title: 'Pavazha Malli' }, [candidates[0] as MatchCandidate]).status, 'unmatched');
  const filtered = rankCandidates({ title: 'Pavazha Malli', excludeVersions: ['unplugged'] }, candidates);
  assert.deepEqual(filtered.map((entry) => entry.candidate.title), ['Pavazha Malli']);
});

test('Yaariva is never "Yaaro Ivan"', () => {
  assert.equal(resolve({ title: 'Yaariva' }, [song('Yaaro Ivan', 'Singer')]).status, 'unmatched');
  const both = resolve({ title: 'Yaariva' }, [song('Yaaro Ivan', 'Singer'), song('Yaariva', 'Singer')]);
  assert.equal(both.best?.title, 'Yaariva');
});

test('Unnal Dhano is never "Unnale"', () => {
  assert.equal(resolve({ title: 'Unnal Dhano' }, [song('Unnale', 'Singer')]).status, 'unmatched');
  assert.equal(resolve({ title: 'Unnal Dhano' }, [song('Unnale', 'Singer'), song('Unnal Dhano', 'Singer')]).best?.title, 'Unnal Dhano');
});

test('a karaoke or instrumental cut is never the song unless asked for', () => {
  assert.equal(resolve({ title: 'Kadhal' }, [song('Kadhal (Karaoke Version)', 'Karaoke Co')]).status, 'unmatched');
  assert.equal(resolve({ title: 'Kadhal (Instrumental)' }, [song('Kadhal', 'A'), song('Kadhal (Instrumental)', 'A')]).best?.title, 'Kadhal (Instrumental)');
});

test('scores are bounded, artist and language lift or lower them, and a partial title needs the artist to count', () => {
  const exact = scoreCandidate({ title: 'Kadhal', artist: 'Anirudh' }, song('Kadhal', 'Anirudh Ravichander'));
  assert.equal(exact, 1);
  assert.ok(scoreCandidate({ title: 'Kadhal', language: 'Tamil' }, song('Kadhal', 'A', { language: 'Hindi' })) < MATCH_THRESHOLD);
  assert.ok(scoreCandidate({ title: 'Kadhal', language: 'Tamil' }, song('Kadhal', 'A', { language: 'tamil' })) <= 1);
  const partial = scoreCandidate({ title: 'Kadhal' }, song('Kadhal Kadhal', 'A'));
  assert.ok(partial > 0 && partial < MATCH_THRESHOLD, `partial title scored ${partial}`);
  assert.equal(scoreCandidate({ title: 'Kadhal' }, song('Something Else', 'A')), 0);
});

test('a free-text query can carry "title by artist" and the same recording on two releases is not ambiguous', () => {
  const picked = resolve({ query: 'Sahana by Siri Xander' }, [song('Sahana (From "Sivaji")', 'A.R. Rahman'), song('Sahana', 'Siri Xander')]);
  assert.equal(picked.best?.artist, 'Siri Xander');
  const reissues = resolve({ title: 'Kadhal' }, [song('Kadhal', 'A', { album: 'Album 1' }), song('Kadhal', 'A', { album: 'Greatest Hits' })]);
  assert.equal(reissues.status, 'matched');
  const recredited = resolve({ title: 'Kadhal' }, [song('Kadhal', 'A, B', { album: 'Film' }), song('Kadhal (From "Film")', 'B & A, C', { album: 'Hits' })]);
  assert.equal(recredited.status, 'matched');
  // Different singers with the same title are still a real choice.
  assert.equal(resolve({ title: 'Kadhal' }, [song('Kadhal', 'A'), song('Kadhal', 'Z')]).status, 'ambiguous');
});

// Both seen against the live catalog: the right song came back unmatched.
test('a second name after a dash still matches the title ("Arabic Kuthu - Halamithi Habibo")', () => {
  const picked = resolve({ title: 'Arabic Kuthu', artist: 'Anirudh Ravichander' }, [
    song('Arabic Kuthu', 'Some Cover Band'),
    song('Arabic Kuthu - Halamithi Habibo', 'Anirudh Ravichander, Jonita Gandhi', { album: 'Beast' })
  ]);
  assert.equal(picked.status, 'matched');
  assert.equal(picked.best?.album, 'Beast');
  // A dash tag that is a version is still that version, not the song.
  assert.equal(resolve({ title: 'Sahana' }, [song('Sahana - Karaoke', 'A')]).status, 'unmatched');
});

test('a free-text query of title plus film or artist matches when the extra words name the album or artist', () => {
  const picked = resolve({ query: 'Naa Ready Leo' }, [
    song('Naa Ready Ready (For Leo No Alter Ego)', 'Someone'),
    song('Naa Ready', 'Anirudh Ravichander, Vijay', { album: 'Leo' })
  ]);
  assert.equal(picked.status, 'matched');
  assert.equal(picked.best?.album, 'Leo');
  // Extra words that name nothing about the song never turn a shorter title into a match.
  assert.equal(resolve({ query: 'Sahana Siri Xander' }, [song('Sahana', 'A.R. Rahman', { album: 'Sivaji' })]).status, 'unmatched');
});
