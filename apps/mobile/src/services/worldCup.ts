import { cupCatalogId, type CupAction, type CupSong, type CupSummary, type CupView, type QuickCupInput } from '@shared/worldCup';
import type { UnifiedSong as CatalogSong } from '@shared/types';
import type { UnifiedSong } from '../types/song';
import { ALLEGRA_API_URL } from './account/config';
import { call } from './blend/blendApi';

const root = '/api/world-cup';
const endpoint = (id: string) => `${root}/${encodeURIComponent(id)}`;
export const listCups = (token: string, archived = false, signal?: AbortSignal, before?: number) =>
  call<CupSummary[]>('GET', `${root}?archived=${archived ? 1 : 0}${before ? `&before=${before}` : ''}`, token, undefined, { signal });
export const getCup = (token: string, id: string, signal?: AbortSignal) => call<CupView>('GET', endpoint(id), token, undefined, { signal });
export const makeCup = (token: string, options: QuickCupInput) => call<CupView>('POST', `${root}/quick`, token, options);
export const changeCup = (token: string, id: string, command: CupAction) => call<CupView>('POST', `${endpoint(id)}/action`, token, command);
export const exportCup = (token: string, id: string, size: 4 | 8 | 'all') =>
  call<{ playlistId: string; name: string }>('POST', `${endpoint(id)}/playlist`, token, { size });
export const cupMix = (token: string, signal?: AbortSignal) =>
  call<{ title: string; songs: CatalogSong[] } | null>('GET', `${root}/mix`, token, undefined, { signal });
export const searchCupTracks = (token: string, query: string) =>
  call<{ results: CatalogSong[] }>('GET', `/api/search?q=${encodeURIComponent(query)}`, token);

export function cupTrack(song: CupSong): UnifiedSong {
  const url = `${ALLEGRA_API_URL}/api/stream/${encodeURIComponent(cupCatalogId(song))}`;
  return { id: song.source === 'Gaana' ? song.id.replace(/^gaana:/, '') : song.id, artist: song.artist, title: song.title, highResArt: song.artwork, thumbnail: song.artwork,
    downloadUrl: url, streamUrl: url, source: song.source, duration: song.duration, hasLyrics: false, language: song.language };
}
