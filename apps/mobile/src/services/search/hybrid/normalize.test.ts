import type { UnifiedSong } from '../../../types/song';
import type { YTSong } from '../../ytmusic/parsers';
import { dedupe, fromCatalogSong, fromYTPageItem, fromYTSong, sameRecording } from './normalize';

const yt = (over: Partial<YTSong> = {}): YTSong => ({
  videoId: 'v1', title: 'Kanimaa (From "Retro")', artists: ['Santhosh Narayanan'], album: 'Retro', duration: 222,
  thumbnail: 'https://lh3.example/yt.jpg', musicVideoType: 'MUSIC_VIDEO_TYPE_ATV', ...over,
});
const saavn = (over: Partial<UnifiedSong> = {}): UnifiedSong => ({
  id: 's1', title: 'Kanimaa', artist: 'Santhosh Narayanan, Others', album: 'Retro (Original Motion Picture Soundtrack)',
  highResArt: 'https://c.saavn.example/s.jpg', downloadUrl: 'https://aac.saavn.example/s.mp4', source: 'Saavn', duration: 223,
  playCount: 1200, language: 'tamil', ...over,
});

describe('normalized search items', () => {
  it('a YouTube Music song keeps its identity and a playable catalog row when one is known', () => {
    const playable = saavn({ id: 'match' });
    const item = fromYTSong(yt(), 0, playable);
    expect(item).toMatchObject({
      key: 'ytmusic:song:v1', kind: 'song', provider: 'ytmusic', title: 'Kanimaa (From "Retro")',
      artists: ['Santhosh Narayanan'], album: 'Retro', durationS: 222, rank: 0, videoType: 'MUSIC_VIDEO_TYPE_ATV',
    });
    expect(item.song).toBe(playable);
    expect(item.yt?.videoId).toBe('v1');
  });

  it('a JioSaavn song splits its artist line and keeps its play count and language', () => {
    const item = fromCatalogSong(saavn(), 3);
    expect(item).toMatchObject({ key: 'saavn:song:s1', provider: 'saavn', artists: ['Santhosh Narayanan', 'Others'], popularity: 1200, language: 'tamil', rank: 3 });
    expect(item.song?.id).toBe('s1');
  });

  it('an artist, album or playlist row keeps its browse id', () => {
    expect(fromYTPageItem({ kind: 'album', browseId: 'MPRE1', title: 'Retro', subtitle: 'Album • Santhosh Narayanan • 2025' }, 1))
      .toMatchObject({ key: 'ytmusic:album:MPRE1', kind: 'album', browseId: 'MPRE1', subtitle: 'Album • Santhosh Narayanan • 2025' });
  });
});

describe('sameRecording', () => {
  it('matches a duo whose name has "&" in it', () => {
    const ytItem = fromYTSong(yt({ title: 'The Boxer', artists: ['Simon & Garfunkel'], album: undefined }), 0);
    const catalog = fromCatalogSong(saavn({ title: 'The Boxer', artist: 'Simon & Garfunkel', album: undefined }), 0);
    expect(catalog.artists).toEqual(['Simon & Garfunkel']);
    expect(sameRecording(ytItem, catalog)).toBe(true);
  });

  it('matches one song listed by both providers', () => {
    expect(sameRecording(fromYTSong(yt(), 0), fromCatalogSong(saavn(), 0))).toBe(true);
  });

  it('keeps a different artist apart', () => {
    expect(sameRecording(fromYTSong(yt(), 0), fromCatalogSong(saavn({ artist: 'Anirudh Ravichander' }), 0))).toBe(false);
  });

  it('keeps a much longer version (live, extended) apart', () => {
    expect(sameRecording(fromYTSong(yt(), 0), fromCatalogSong(saavn({ duration: 290 }), 0))).toBe(false);
  });

  it('keeps a song from another album apart when both name one', () => {
    expect(sameRecording(fromYTSong(yt(), 0), fromCatalogSong(saavn({ album: 'Kanimaa (Unplugged)' }), 0))).toBe(false);
  });

  it('trusts a shared ISRC over the text', () => {
    const a = { ...fromYTSong(yt({ title: 'Love Theme' }), 0), isrc: 'INH102500123' };
    const b = { ...fromCatalogSong(saavn({ title: 'Kadhal Theme' }), 0), isrc: 'inh102500123' };
    expect(sameRecording(a, b)).toBe(true);
  });

  it('never merges two different kinds', () => {
    expect(sameRecording(fromYTSong(yt(), 0), fromYTPageItem({ kind: 'album', browseId: 'MPRE1', title: 'Kanimaa' }, 0))).toBe(false);
  });
});

describe('dedupe', () => {
  it('keeps the first listing of a song, notes where else it is, and fills its gaps', () => {
    const first = fromYTSong(yt({ thumbnail: undefined }), 0);
    const second = fromCatalogSong(saavn(), 0);
    const out = dedupe([first, second]);
    expect(out).toHaveLength(1);
    expect(out[0].key).toBe('ytmusic:song:v1');
    expect(out[0].alsoOn).toEqual(['saavn']);
    expect(out[0].thumbnail).toBe('https://c.saavn.example/s.jpg');
    expect(out[0].popularity).toBe(1200);
  });

  it('drops a repeated key and keeps the order of the rest', () => {
    const a = fromYTSong(yt(), 0);
    const b = fromYTSong(yt({ videoId: 'v2', title: 'Kannadi Poove', artists: ['Santhosh Narayanan'], duration: 250 }), 1);
    expect(dedupe([a, b, a]).map(i => i.key)).toEqual(['ytmusic:song:v1', 'ytmusic:song:v2']);
  });
});
