/**
 * YouTube Music /search pages beyond the songs filter: the unfiltered page (top result card plus song, artist,
 * album and playlist shelves), filtered pages with their continuation tokens, continuation responses, and
 * /music/get_search_suggestions. Metadata only, like the other parsers here; every parser tolerates missing
 * fields and returns empty results.
 */
import { itemFromResponsive, releaseKey, type YTItem } from './browse';
import { bestThumbnail, oddElements, parseTime, splitBySeparator } from './parsers';

export interface YTSearchPage {
  /** The "Top result" card, when the page has one. */
  top?: YTItem;
  items: YTItem[];
  /** Token for the next page of a filtered search. */
  continuation?: string;
}

export interface YTSuggestions {
  queries: string[];
  items: YTItem[];
}

interface Run {
  text?: string;
  navigationEndpoint?: {
    watchEndpoint?: { videoId?: string };
    browseEndpoint?: { browseId?: string; browseEndpointContextSupportedConfigs?: { browseEndpointContextMusicConfig?: { pageType?: string } } };
  };
}
interface Card {
  title?: { runs?: Run[] };
  subtitle?: { runs?: Run[] };
  thumbnail?: { musicThumbnailRenderer?: { thumbnail?: { thumbnails?: { url?: string; width?: number }[] } } };
}
type Responsive = Parameters<typeof itemFromResponsive>[0];

/** Every value under `key`, depth first, without descending into a match. */
const collect = <T>(node: unknown, key: string, out: T[] = []): T[] => {
  if (Array.isArray(node)) {
    for (const child of node) collect(child, key, out);
  } else if (node && typeof node === 'object') {
    for (const [k, v] of Object.entries(node as Record<string, unknown>)) {
      if (k === key) out.push(v as T);
      else collect(v, key, out);
    }
  }
  return out;
};

const pageTypeKind = (type: string | undefined, id: string): 'artist' | 'album' | 'playlist' | null => {
  if (type === 'MUSIC_PAGE_TYPE_ARTIST' || type === 'MUSIC_PAGE_TYPE_USER_CHANNEL' || (!type && id.startsWith('UC'))) return 'artist';
  if (type === 'MUSIC_PAGE_TYPE_ALBUM' || type === 'MUSIC_PAGE_TYPE_AUDIOBOOK' || (!type && id.startsWith('MPRE'))) return 'album';
  if (type === 'MUSIC_PAGE_TYPE_PLAYLIST' || (!type && id.startsWith('VL'))) return 'playlist';
  return null;
};

const fromCard = (card: Card): YTItem | null => {
  const head = card.title?.runs?.[0];
  const title = head?.text;
  if (!title) return null;
  const thumbnail = bestThumbnail(card.thumbnail?.musicThumbnailRenderer?.thumbnail);
  const subtitleRuns = card.subtitle?.runs ?? [];
  const subtitle = subtitleRuns.map(r => r.text ?? '').join('') || undefined;
  const videoId = head?.navigationEndpoint?.watchEndpoint?.videoId;
  if (videoId) {
    const parts = splitBySeparator(subtitleRuns);
    const meta = parts.length > 1 && parts[0].length === 1 && !parts[0][0].navigationEndpoint ? parts.slice(1) : parts;
    const artists = oddElements(meta[0] ?? []).map(r => r.text ?? '').filter(Boolean);
    const duration = parseTime(meta[meta.length - 1]?.[0]?.text);
    return { kind: 'song', song: { videoId, title, artists, duration, thumbnail } };
  }
  const browse = head?.navigationEndpoint?.browseEndpoint;
  const browseId = browse?.browseId;
  if (!browseId) return null;
  const kind = pageTypeKind(browse.browseEndpointContextSupportedConfigs?.browseEndpointContextMusicConfig?.pageType, browseId);
  return kind ? { kind, browseId, title, subtitle, thumbnail } : null;
};

const shelfItems = (json: unknown): YTItem[] => {
  const shelves = [
    ...collect<{ contents?: unknown[] }>(json, 'musicShelfRenderer'),
    ...collect<{ contents?: unknown[] }>(json, 'musicShelfContinuation'),
  ];
  const seen = new Set<string>();
  const items: YTItem[] = [];
  for (const row of shelves.flatMap(s => s.contents ?? [])) {
    const renderer = (row as { musicResponsiveListItemRenderer?: Responsive }).musicResponsiveListItemRenderer;
    const item = renderer ? itemFromResponsive(renderer) : null;
    if (!item) continue;
    const key = releaseKey(item);
    if (seen.has(key)) continue;
    seen.add(key);
    items.push(item);
  }
  return items;
};

const continuationOf = (json: unknown): string | undefined =>
  collect<{ continuation?: string }>(json, 'nextContinuationData').find(c => c.continuation)?.continuation
  ?? collect<{ token?: string }>(json, 'continuationCommand').find(c => c.token)?.token;

/** /search (any filter, or none) or a continuation of it. */
export function parseSearchPage(json: unknown): YTSearchPage {
  if (!json || typeof json !== 'object') return { items: [] };
  const card = collect<Card>(json, 'musicCardShelfRenderer')[0];
  const top = card ? fromCard(card) ?? undefined : undefined;
  const items = shelfItems(json);
  const continuation = continuationOf(json);
  return { ...(top ? { top } : {}), items, ...(continuation ? { continuation } : {}) };
}

/** /music/get_search_suggestions: what people type, and the entities offered beside it. */
export function parseSuggestions(json: unknown): YTSuggestions {
  if (!json || typeof json !== 'object') return { queries: [], items: [] };
  const queries: string[] = [];
  for (const s of collect<{ suggestion?: { runs?: { text?: string }[] } }>(json, 'searchSuggestionRenderer')) {
    const text = (s.suggestion?.runs ?? []).map(r => r.text ?? '').join('').trim();
    if (text && !queries.includes(text)) queries.push(text);
  }
  const items = collect<Responsive>(json, 'musicResponsiveListItemRenderer')
    .map(itemFromResponsive)
    .filter((item): item is YTItem => item !== null);
  return { queries, items };
}
