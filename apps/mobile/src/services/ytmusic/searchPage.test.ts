/**
 * Synthetic InnerTube fixtures in the shapes YouTube Music's web client returns for /search and
 * /music/get_search_suggestions (the same renderer shapes the existing parsers read). They are hand-written,
 * not captured responses.
 */
import { parseSearchPage, parseSuggestions } from './searchPage';

const run = (text: string, endpoint?: object) => (endpoint ? { text, navigationEndpoint: endpoint } : { text });
const SEP = run(' • ');
const browse = (browseId: string, pageType: string) => ({
  browseEndpoint: { browseId, browseEndpointContextSupportedConfigs: { browseEndpointContextMusicConfig: { pageType } } },
});
const thumbs = (url: string) => ({ musicThumbnailRenderer: { thumbnail: { thumbnails: [{ url: `${url}=w60-h60`, width: 60 }, { url: `${url}=w120-h120`, width: 120 }] } } });
const flex = (...lines: object[][]) => lines.map(runs => ({ musicResponsiveListItemFlexColumnRenderer: { text: { runs } } }));

const songRow = (videoId: string, title: string, artist: string, album: string, time: string, label = 'Song') => ({
  musicResponsiveListItemRenderer: {
    playlistItemData: { videoId },
    thumbnail: thumbs(`https://lh3.example/${videoId}`),
    flexColumns: flex(
      [run(title, { watchEndpoint: { videoId } })],
      [run(label), SEP, run(artist, browse('UCartist', 'MUSIC_PAGE_TYPE_ARTIST')), SEP, run(album, browse('MPREalbum', 'MUSIC_PAGE_TYPE_ALBUM')), SEP, run(time)],
    ),
    overlay: { musicItemThumbnailOverlayRenderer: { content: { musicPlayButtonRenderer: { playNavigationEndpoint: { watchEndpoint: {
      videoId, watchEndpointMusicSupportedConfigs: { watchEndpointMusicConfig: { musicVideoType: 'MUSIC_VIDEO_TYPE_ATV' } },
    } } } } } },
  },
});
const pageRow = (browseId: string, pageType: string, title: string, subtitle: string) => ({
  musicResponsiveListItemRenderer: {
    navigationEndpoint: browse(browseId, pageType),
    thumbnail: thumbs(`https://lh3.example/${browseId}`),
    flexColumns: flex([run(title)], [run(subtitle)]),
  },
});
const shelf = (title: string, contents: object[], token?: string) => ({
  musicShelfRenderer: {
    title: { runs: [run(title)] },
    contents,
    ...(token ? { continuations: [{ nextContinuationData: { continuation: token } }] } : {}),
  },
});
const page = (...sections: object[]) => ({
  contents: { tabbedSearchResultsRenderer: { tabs: [{ tabRenderer: { content: { sectionListRenderer: { contents: sections } } } }] } },
});

describe('parseSearchPage', () => {
  it('reads the top result card and every shelf in order', () => {
    const json = page(
      { musicCardShelfRenderer: {
        title: { runs: [run('Anirudh Ravichander', browse('UCani', 'MUSIC_PAGE_TYPE_ARTIST'))] },
        subtitle: { runs: [run('Artist'), SEP, run('12M monthly audience')] },
        thumbnail: thumbs('https://lh3.example/ani'),
        contents: [songRow('in-card', 'Card Song', 'X', 'Y', '1:00')],
      } },
      shelf('Songs', [songRow('v1', 'Hukum', 'Anirudh Ravichander', 'Jailer', '3:24'), songRow('v2', 'Naa Ready', 'Anirudh Ravichander', 'Leo', '4:01')]),
      shelf('Albums', [pageRow('MPREjailer', 'MUSIC_PAGE_TYPE_ALBUM', 'Jailer', 'Album • Anirudh Ravichander • 2023')]),
      shelf('Community playlists', [pageRow('VLPL1', 'MUSIC_PAGE_TYPE_PLAYLIST', 'Anirudh Hits', 'Playlist • Fan • 2M views')]),
    );
    const result = parseSearchPage(json);
    expect(result.top).toMatchObject({ kind: 'artist', browseId: 'UCani', title: 'Anirudh Ravichander' });
    expect(result.items.map(i => (i.kind === 'song' ? `song:${i.song.videoId}` : `${i.kind}:${i.browseId}`)))
      .toEqual(['song:v1', 'song:v2', 'album:MPREjailer', 'playlist:VLPL1']);
    const first = result.items[0];
    expect(first.kind === 'song' && first.song).toMatchObject({
      title: 'Hukum', artists: ['Anirudh Ravichander'], album: 'Jailer', duration: 204, musicVideoType: 'MUSIC_VIDEO_TYPE_ATV',
    });
    expect(result.continuation).toBeUndefined();
  });

  it('reads a song as the top result', () => {
    const json = page({ musicCardShelfRenderer: {
      title: { runs: [run('Kanimaa', { watchEndpoint: { videoId: 'kan' } })] },
      subtitle: { runs: [run('Song'), SEP, run('Santhosh Narayanan', browse('UCsn', 'MUSIC_PAGE_TYPE_ARTIST')), SEP, run('3:42')] },
      thumbnail: thumbs('https://lh3.example/kan'),
    } });
    expect(parseSearchPage(json).top).toMatchObject({ kind: 'song', song: { videoId: 'kan', title: 'Kanimaa', artists: ['Santhosh Narayanan'], duration: 222 } });
  });

  it('reads a filtered page and its continuation token', () => {
    const json = page(shelf('Albums', [pageRow('MPRE1', 'MUSIC_PAGE_TYPE_ALBUM', 'Leo', 'Album • Anirudh')], 'TOKEN-1'));
    expect(parseSearchPage(json)).toMatchObject({ items: [{ kind: 'album', browseId: 'MPRE1', title: 'Leo' }], continuation: 'TOKEN-1' });
  });

  it('reads a continuation response, including the newer continuation item shape', () => {
    const json = { continuationContents: { musicShelfContinuation: {
      contents: [pageRow('UC2', 'MUSIC_PAGE_TYPE_ARTIST', 'Anirudh Fans', 'Artist'),
        { continuationItemRenderer: { continuationEndpoint: { continuationCommand: { token: 'TOKEN-2' } } } }],
    } } };
    expect(parseSearchPage(json)).toMatchObject({ items: [{ kind: 'artist', browseId: 'UC2' }], continuation: 'TOKEN-2' });
  });

  it('skips the same item listed twice and anything it cannot read', () => {
    const json = page(shelf('Songs', [songRow('v1', 'Hukum', 'A', 'B', '3:00'), songRow('v1', 'Hukum', 'A', 'B', '3:00'), { musicResponsiveListItemRenderer: {} }, {}]));
    expect(parseSearchPage(json).items).toHaveLength(1);
  });

  it('returns nothing for nothing', () => {
    expect(parseSearchPage(null)).toEqual({ items: [] });
    expect(parseSearchPage({ error: { code: 403 } })).toEqual({ items: [] });
  });
});

describe('parseSuggestions', () => {
  it('reads typed suggestions and the artist, album or song rows offered with them', () => {
    const json = { contents: [
      { searchSuggestionsSectionRenderer: { contents: [
        { searchSuggestionRenderer: { suggestion: { runs: [{ text: 'kani', bold: true }, { text: 'maa' }] } } },
        { searchSuggestionRenderer: { suggestion: { runs: [{ text: 'kani', bold: true }, { text: 'maa lyrics' }] } } },
        { searchSuggestionRenderer: { suggestion: { runs: [{ text: 'kani', bold: true }, { text: 'maa' }] } } },
      ] } },
      { searchSuggestionsSectionRenderer: { contents: [pageRow('UCsn', 'MUSIC_PAGE_TYPE_ARTIST', 'Santhosh Narayanan', 'Artist')] } },
    ] };
    const result = parseSuggestions(json);
    expect(result.queries).toEqual(['kanimaa', 'kanimaa lyrics']);
    expect(result.items).toMatchObject([{ kind: 'artist', browseId: 'UCsn' }]);
  });

  it('returns nothing for nothing', () => {
    expect(parseSuggestions(undefined)).toEqual({ queries: [], items: [] });
  });
});
