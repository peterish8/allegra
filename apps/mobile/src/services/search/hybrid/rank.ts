/**
 * Orders a merged page of results with plain, inspectable rules (no model):
 *
 * - how well the title matches the typed words, on the phonetic key (exact > starts with > all words > some);
 * - words of the query that name an artist instead of the title still count ("hukum anirudh");
 * - an artist row whose name is the query goes to the top;
 * - karaoke, covers, lofi and similar edits go down unless the query asks for them;
 * - YouTube Music's audio tracks above music videos above user uploads;
 * - then a small provider prior, the play count (log scale) and each provider's own order break ties.
 *
 * Every weight is in RANK_WEIGHTS so it can be tuned, and the sort is stable.
 */
import { variantsIn } from '../../ytmusic/variants';
import type { SearchItem, SearchProvider } from './normalize';
import { phoneticKey, tokens as keyTokens } from './searchText';

export const RANK_WEIGHTS = Object.freeze({
  titleExact: 100,
  titleStarts: 70,
  titleAllWords: 50,
  titleSomeWords: 30,
  artistWords: 25,
  artistExact: 140,
  unwantedVariant: -45,
  audioTrack: 6,
  musicVideo: 2,
  userUpload: -12,
  popularityCap: 8,
  providerOrder: 0.5,
});

export const PROVIDER_PRIOR: Readonly<Record<SearchProvider, number>> = Object.freeze({ ytmusic: 6, saavn: 0 });

export interface PreparedQuery {
  empty: boolean;
  key: string;
  tokens: string[];
  /** Version words in the query ("lofi", "live"): results carrying them are not pushed down. */
  variants: string[];
}

export function prepareQuery(query: string): PreparedQuery {
  const key = phoneticKey(query);
  return { empty: key.length === 0, key, tokens: keyTokens(query), variants: variantsIn(query) };
}

/** Share of the query's words that start a word of `have`. */
const coverage = (want: string[], have: string[]): number => {
  if (want.length === 0) return 0;
  return want.filter(w => have.some(h => h.startsWith(w))).length / want.length;
};

export function scoreItem(q: PreparedQuery, item: SearchItem, prior: Readonly<Record<SearchProvider, number>> = PROVIDER_PRIOR): number {
  if (q.empty) return 0;
  const w = RANK_WEIGHTS;
  const title = phoneticKey(item.title);
  const titleWords = title.split(' ').filter(Boolean);
  const artistWords = item.artists.flatMap(a => keyTokens(a));
  let score = 0;

  if (item.kind === 'artist') {
    if (title === q.key) score += w.artistExact;
    else score += w.titleAllWords * coverage(q.tokens, titleWords);
  } else if (title === q.key) {
    score += w.titleExact;
  } else if (title.startsWith(q.key)) {
    score += w.titleStarts;
  } else {
    const inTitle = coverage(q.tokens, titleWords);
    // Words not in the title may name the artist: "hukum anirudh".
    const rest = q.tokens.filter(t => !titleWords.some(h => h.startsWith(t)));
    const inArtist = coverage(rest, artistWords);
    const together = (q.tokens.length - rest.length + rest.length * inArtist) / q.tokens.length;
    if (together >= 1) score += w.titleAllWords;
    else if (inTitle > 0) score += w.titleSomeWords * inTitle;
  }
  // The artist named in the query, on top of the title match.
  if (item.kind !== 'artist' && artistWords.length > 0) {
    const named = q.tokens.filter(t => !titleWords.some(h => h.startsWith(t)));
    if (named.length > 0) score += w.artistWords * coverage(named, artistWords);
  }

  if (item.kind === 'song') {
    // "Slowed + Reverb" carries two markers; asking for either one is asking for that version.
    const versions = variantsIn(item.title);
    if (versions.length > 0 && !versions.some(v => q.variants.includes(v))) score += w.unwantedVariant;
    if (item.videoType === 'MUSIC_VIDEO_TYPE_ATV') score += w.audioTrack;
    else if (item.videoType === 'MUSIC_VIDEO_TYPE_OMV') score += w.musicVideo;
    else if (item.videoType === 'MUSIC_VIDEO_TYPE_UGC') score += w.userUpload;
  }
  score += prior[item.provider] ?? 0;
  if (item.popularity && item.popularity > 0) score += Math.min(w.popularityCap, Math.log10(1 + item.popularity));
  return score;
}

export interface RankOptions {
  prior?: Readonly<Record<SearchProvider, number>>;
  /** Points lost per place in the provider's own order (its own relevance). */
  providerOrderWeight?: number;
}

/** Highest score first; equal scores keep their input order. */
export function rankItems(query: string | PreparedQuery, items: readonly SearchItem[], options: RankOptions = {}): SearchItem[] {
  const q = typeof query === 'string' ? prepareQuery(query) : query;
  if (q.empty) return [...items];
  const orderWeight = options.providerOrderWeight ?? RANK_WEIGHTS.providerOrder;
  return items
    .map((item, index) => ({ item, index, score: scoreItem(q, item, options.prior) - orderWeight * item.rank }))
    .sort((a, b) => b.score - a.score || a.index - b.index)
    .map(entry => entry.item);
}
