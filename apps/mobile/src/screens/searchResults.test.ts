import type { UnifiedSong } from '../types/song';
import { resultsState, sameSong, uniqueBy, uniqueSongs, type ResultsInput, type ResultsState } from './searchResults';

const song = (id: string, title: string, artist: string): UnifiedSong =>
  ({ id, title, artist, source: 'Saavn', highResArt: '', downloadUrl: `https://cdn.example/${id}.mp4` });

describe('uniqueSongs', () => {
  it('shows a song matched from both the audio track and the music video once', () => {
    const list = [
      song('a', 'Kesariya (From "Brahmastra")', 'Pritam, Arijit Singh'),
      song('b', 'Kesariya', 'Arijit Singh'),
      song('c', 'Deva Deva', 'Pritam, Arijit Singh'),
    ];
    expect(uniqueSongs(list).map(s => s.id)).toEqual(['a', 'c']);
  });

  it('drops a repeated catalog id', () => {
    expect(uniqueSongs([song('a', 'Leo', 'Anirudh'), song('a', 'Leo', 'Anirudh')]).map(s => s.id)).toEqual(['a']);
  });

  it('keeps different songs that share a title', () => {
    const list = [song('a', 'Believer', 'Imagine Dragons'), song('b', 'Believer', 'Major Lazer')];
    expect(uniqueSongs(list)).toHaveLength(2);
  });

  it('leaves out online songs that are already on this phone', () => {
    const phone = [{ title: 'Leo Das Entry', artist: 'Anirudh Ravichander' }];
    const online = [song('a', 'Leo Das Entry', 'Anirudh Ravichander, Vijay'), song('b', 'Badass', 'Anirudh Ravichander')];
    expect(uniqueSongs(online, phone).map(s => s.id)).toEqual(['b']);
  });
});

it('sameSong ignores case, accents and the "feat." credit', () => {
  expect(sameSong({ title: 'Despacito (feat. Daddy Yankee)', artist: 'Luis Fonsi' }, { title: 'despacito', artist: 'Luis Fonsi, Daddy Yankee' })).toBe(true);
});

it('uniqueBy keeps the first of each id', () => {
  expect(uniqueBy([{ id: 1 }, { id: 2 }, { id: 1 }], x => String(x.id))).toEqual([{ id: 1 }, { id: 2 }]);
});

describe('resultsState', () => {
  const base: ResultsInput = { shown: 0, pending: false, failed: false, online: true, query: true };
  it.each<[string, Partial<ResultsInput>, ResultsState]>([
    ['no query', { query: false, pending: true }, 'idle'],
    ['something to show, even while more loads', { shown: 2, pending: true, failed: true }, 'results'],
    ['nothing yet and still loading', { pending: true }, 'loading'],
    ['one letter and nothing on the phone', { online: false }, 'hint'],
    ['the catalog failed with nothing to show', { failed: true }, 'failed'],
    ['everything answered and nothing matched', {}, 'empty'],
  ])('%s', (_name, over, expected) => {
    expect(resultsState({ ...base, ...over })).toBe(expected);
  });
});
