import type { UnifiedSong } from '../../../types/song';
import type { YTSong } from '../../ytmusic/parsers';
import { fromCatalogSong, fromYTPageItem, fromYTSong, type SearchItem } from './normalize';
import { prepareQuery, rankItems, scoreItem } from './rank';

let n = 0;
const ytSong = (title: string, artists: string[], over: Partial<YTSong> = {}): SearchItem =>
  fromYTSong({ videoId: `v${++n}`, title, artists, duration: 200, musicVideoType: 'MUSIC_VIDEO_TYPE_ATV', ...over }, n);
const catalog = (title: string, artist: string, over: Partial<UnifiedSong> = {}): SearchItem =>
  fromCatalogSong({ id: `s${++n}`, title, artist, highResArt: '', downloadUrl: '', source: 'Saavn', duration: 200, ...over }, 0);
const titles = (items: SearchItem[]) => items.map(i => i.title);

describe('prepareQuery', () => {
  it('keeps the words asked for and the versions asked for', () => {
    const q = prepareQuery('  Kanimaa LOFI ');
    expect(q.tokens).toEqual(['kanima', 'lopi']);
    expect(q.variants).toEqual(['lofi']);
    expect(q.empty).toBe(false);
  });

  it('an empty query ranks nothing up or down', () => {
    expect(prepareQuery('   ').empty).toBe(true);
    const items = [ytSong('Zeta', ['A']), ytSong('Alpha', ['B']), ytSong('Mid', ['C'])];
    expect(rankItems('   ', items).map(i => i.title)).toEqual(['Zeta', 'Alpha', 'Mid']);
  });
});

describe('rankItems', () => {
  it('puts the exact title first, then a title that starts with the query, then one that only contains it', () => {
    const items = [
      ytSong('Kanimaa Story', ['A'], { musicVideoType: undefined }),
      ytSong('Ode to Kanimaa', ['B']),
      ytSong('Kanimaa', ['Santhosh Narayanan']),
    ];
    expect(titles(rankItems('kanimaa', items))[0]).toBe('Kanimaa');
    expect(titles(rankItems('kanimaa', items))[1]).toBe('Kanimaa Story');
  });

  it('matches across spellings and scripts', () => {
    const items = [ytSong('Vaathi Coming', ['Anirudh Ravichander']), ytSong('Kaadhal Cricket', ['Anirudh Ravichander'])];
    expect(titles(rankItems('kathal', items))[0]).toBe('Kaadhal Cricket');
    expect(titles(rankItems('வாத்தி', items))[0]).toBe('Vaathi Coming');
  });

  it('lets a query name the artist as well as the song', () => {
    const items = [ytSong('Hukum', ['Some Cover Band']), ytSong('Hukum', ['Anirudh Ravichander'])];
    expect(rankItems('hukum anirudh', items)[0].artists).toEqual(['Anirudh Ravichander']);
  });

  it('pushes karaoke, covers and slowed edits down unless the query asks for them', () => {
    const items = [catalog('Kesariya (Slowed + Reverb)', 'Lofi Guy'), catalog('Kesariya Karaoke', 'Track Co'), ytSong('Kesariya', ['Arijit Singh'])];
    expect(titles(rankItems('kesariya', items))[0]).toBe('Kesariya');
    expect(titles(rankItems('kesariya slowed', items))[0]).toBe('Kesariya (Slowed + Reverb)');
  });

  it('prefers the audio track to a user upload of the same song', () => {
    const upload = ytSong('Naa Ready', ['Fan Channel'], { musicVideoType: 'MUSIC_VIDEO_TYPE_UGC' });
    const audio = ytSong('Naa Ready', ['Anirudh Ravichander'], { musicVideoType: 'MUSIC_VIDEO_TYPE_ATV' });
    expect(rankItems('naa ready', [upload, audio])[0]).toBe(audio);
  });

  it('breaks ties with the provider prior, then the play count, then the provider order', () => {
    const fromSaavn = catalog('Tum Hi Ho', 'Arijit Singh', { playCount: 10 });
    const fromYT = ytSong('Tum Hi Ho', ['Arijit Singh']);
    expect(rankItems('tum hi ho', [fromSaavn, fromYT])[0]).toBe(fromYT);
    const quiet = catalog('Tum Hi Ho', 'Arijit Singh', { playCount: 10 });
    const loud = catalog('Tum Hi Ho', 'Arijit Singh', { playCount: 5_000_000 });
    expect(rankItems('tum hi ho', [quiet, loud])[0]).toBe(loud);
  });

  it('puts an artist whose name is the query at the top', () => {
    const artist = fromYTPageItem({ kind: 'artist', browseId: 'UC1', title: 'Anirudh Ravichander' }, 3);
    const songs = [ytSong('Anirudh Mashup', ['DJ'], { musicVideoType: undefined }), ytSong('Hukum', ['Anirudh Ravichander'])];
    expect(rankItems('anirudh ravichander', [...songs, artist])[0]).toBe(artist);
  });

  it('is stable: equal scores keep their order', () => {
    const a = ytSong('Same', ['X']);
    const b = ytSong('Same', ['X']);
    expect(rankItems('same', [a, b], { providerOrderWeight: 0 })).toEqual([a, b]);
  });

  it('scores an unrelated title far below a match', () => {
    const q = prepareQuery('kanimaa');
    expect(scoreItem(q, ytSong('Kanimaa', ['X']))).toBeGreaterThan(scoreItem(q, ytSong('Something Else', ['Y'])) + 50);
  });
});
