/**
 * Pure song matching for the MCP search tools: no I/O, so every rule here is unit tested.
 *
 * A catalog search returns whatever the provider thinks is relevant. An assistant building a
 * playlist needs the opposite question answered: "is this the song I asked for?" The heuristics
 * below score each candidate against the request (0..1) and refuse to name a winner when nothing
 * is convincing — a missing song is better than the wrong one.
 */

export const SONG_VERSIONS = ['original', 'remix', 'cover', 'karaoke', 'instrumental', 'unplugged', 'live', 'theme', 'reprise', 'sped up', 'slowed', 'lofi'] as const;
export type SongVersion = (typeof SONG_VERSIONS)[number];

/** Below this a candidate is not reported as a match. */
export const MATCH_THRESHOLD = 0.62;
/** Two candidates closer than this are reported as ambiguous instead of picking one. */
export const AMBIGUITY_GAP = 0.08;
/** Alternatives weaker than this are not worth showing. */
const ALTERNATIVE_FLOOR = 0.3;

// ── Normalising ──────────────────────────────────────────────────────────────

/** "(From "Sivaji")", "[From ...]", " - From ..." and "(feat. X)" are packaging, not part of the name. */
const FROM_SEGMENT = /\s*[([]\s*(?:from|film|movie|original motion picture|ost)\b[^)\]]*[)\]]/giu;
const FROM_SUFFIX = /\s+-\s+(?:from|film|movie)\b.*$/iu;
const FEAT_SEGMENT = /\s*[([]\s*(?:feat\.?|ft\.?|featuring|with)\b[^)\]]*[)\]]/giu;
const FEAT_SUFFIX = /\s+(?:feat\.?|ft\.?|featuring)\s+.*$/iu;
const ANY_BRACKET = /\s*[([][^)\]]*[)\]]/gu;

/** Lowercase, no diacritics or punctuation, single spaces. */
export function normalize(text: string): string {
  return text
    .normalize('NFKC')
    .toLowerCase()
    .replace(/&/gu, ' and ')
    .normalize('NFD')
    .replace(/\p{M}+/gu, '')
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim()
    .replace(/\s+/gu, ' ');
}

/** The title without "(From ...)" and "feat." noise. */
export function stripNoise(title: string): string {
  return title.replace(FROM_SEGMENT, '').replace(FROM_SUFFIX, '').replace(FEAT_SEGMENT, '').replace(FEAT_SUFFIX, '').trim();
}

/** The title's own words: noise and any bracketed version tag removed (unless that leaves nothing). */
export function coreTitle(title: string): string {
  const cleaned = stripNoise(title);
  const core = cleaned.replace(ANY_BRACKET, '').replace(/\s+-\s+[^-]+$/u, (suffix) => (detectTag(suffix) ? '' : suffix)).trim();
  return normalize(core || cleaned);
}

const UNAMBIGUOUS: readonly (readonly [SongVersion, RegExp])[] = [
  ['karaoke', /\bkaraoke\b/iu],
  ['instrumental', /\binstrumental\b/iu],
  ['unplugged', /\bunplugged\b/iu],
  ['sped up', /\b(?:sped|speed(?:ed)?)[\s-]*up\b/iu],
  ['slowed', /\bslowed\b/iu],
  ['lofi', /\blo[\s-]?fi\b/iu],
  ['remix', /\bremix(?:ed)?\b/iu]
];
/** Words that are common in real titles ("Live Your Life"), so only count inside brackets or after a dash. */
const TAGGED: readonly (readonly [SongVersion, RegExp])[] = [
  ['cover', /\bcover\b/iu],
  ['live', /\blive\b/iu],
  ['theme', /\btheme\b/iu],
  ['reprise', /\breprise\b/iu]
];

function detectTag(text: string): SongVersion | null {
  for (const [version, pattern] of [...UNAMBIGUOUS, ...TAGGED]) if (pattern.test(text)) return version;
  return null;
}

/** Which version of a song this title is. Anything without a tag is the original. */
export function detectVersion(title: string): SongVersion {
  const unambiguous = UNAMBIGUOUS.find(([, pattern]) => pattern.test(title));
  if (unambiguous) return unambiguous[0];
  const tags = [...title.matchAll(/[([]([^)\]]*)[)\]]/gu)].map((match) => match[1] ?? '');
  const dash = title.match(/\s+-\s+([^-]+)$/u);
  if (dash?.[1]) tags.push(dash[1]);
  for (const tag of tags) {
    const found = TAGGED.find(([, pattern]) => pattern.test(tag));
    if (found) return found[0];
  }
  return 'original';
}

// ── Scoring ──────────────────────────────────────────────────────────────────

export interface MatchRequest {
  /** What the assistant typed when it has no separate fields ("Sahana Siri Xander"). */
  readonly query?: string | undefined;
  readonly title?: string | undefined;
  readonly artist?: string | undefined;
  readonly album?: string | undefined;
  readonly language?: string | undefined;
  readonly excludeVersions?: readonly SongVersion[] | undefined;
}

export interface MatchCandidate {
  readonly title: string;
  readonly artist: string;
  readonly album?: string | undefined;
  readonly language?: string | undefined;
}

export interface Ranked<T> {
  readonly candidate: T;
  readonly score: number;
  readonly version: SongVersion;
  /** Position in the provider's own order. */
  readonly order: number;
}

function tokens(normalized: string): string[] {
  return normalized.length > 0 ? normalized.split(' ') : [];
}

function levenshtein(a: string, b: string): number {
  if (a === b) return 0;
  let previous = Array.from({ length: b.length + 1 }, (_, i) => i);
  for (let i = 1; i <= a.length; i += 1) {
    const row = [i];
    for (let j = 1; j <= b.length; j += 1) {
      row.push(Math.min((row[j - 1] ?? 0) + 1, (previous[j] ?? 0) + 1, (previous[j - 1] ?? 0) + (a[i - 1] === b[j - 1] ? 0 : 1)));
    }
    previous = row;
  }
  return previous[b.length] ?? 0;
}

function similarity(a: string, b: string): number {
  const longest = Math.max(a.length, b.length);
  return longest === 0 ? 1 : 1 - levenshtein(a, b) / longest;
}

/** How well a requested title fits a candidate's title: exact > prefix/contains > shared words. */
export function titleScore(requested: string, candidateTitle: string): number {
  const wanted = normalize(stripNoise(requested));
  const wantedCore = coreTitle(requested);
  const core = coreTitle(candidateTitle);
  const full = normalize(stripNoise(candidateTitle));
  if (!wanted || !core) return 0;
  if (wanted === core || wanted === full || wantedCore === core) return 1;
  // "Arabic Kuthu - Halamithi Habibo": the part before a dash is the song's name, the rest a second name.
  const head = normalize(stripNoise(candidateTitle).split(/\s+[-–—]\s+/u)[0] ?? '');
  if (head && head !== full && head === wantedCore) return 0.95;
  const near = similarity(wantedCore, core);
  // One dropped or doubled letter in a transliteration ("Yaariva" / "Yaarivaa"), never a different word.
  if (near >= 0.88 && Math.min(wantedCore.length, core.length) >= 5) return 0.9 * near;
  const want = tokens(wantedCore);
  const have = tokens(core);
  const shared = want.filter((word) => have.includes(word)).length;
  if (shared === 0) return 0;
  const lead = have.slice(0, want.length).join(' ') === wantedCore || want.slice(0, have.length).join(' ') === core;
  const contained = lead || ` ${core} `.includes(` ${wantedCore} `) || ` ${wantedCore} `.includes(` ${core} `);
  if (contained) return 0.35 + 0.25 * (Math.min(want.length, have.length) / Math.max(want.length, have.length));
  return 0.5 * ((2 * shared) / (want.length + have.length));
}

/** Share of the requested artist's words found among the candidate's artists (0..1). */
function artistFit(requested: string, candidateArtist: string): number {
  const want = tokens(normalize(requested));
  if (want.length === 0) return 1;
  const have = new Set(tokens(normalize(candidateArtist)));
  return want.filter((word) => have.has(word)).length / want.length;
}

const SOFT_VERSIONS: ReadonlySet<SongVersion> = new Set(['remix', 'live', 'unplugged', 'theme', 'reprise']);

function split(request: MatchRequest): readonly { readonly title: string; readonly artist: string | undefined }[] {
  const title = request.title?.trim();
  if (title) return [{ title, artist: request.artist?.trim() || undefined }];
  const query = request.query?.trim() ?? '';
  const options: { title: string; artist: string | undefined }[] = [{ title: query, artist: request.artist?.trim() || undefined }];
  const by = query.match(/^(.+?)\s+(?:by|-|–)\s+(.+)$/iu);
  if (by?.[1] && by[2] && !request.artist) options.push({ title: by[1], artist: by[2] });
  return options;
}

/**
 * A free-text query that is the title plus other words ("Naa Ready Leo"): the title must appear
 * whole in the query, and the leftover words count only when they name the candidate's artist or album.
 */
function freeTextScore(query: string, candidate: MatchCandidate): number {
  const wanted = normalize(stripNoise(query));
  const core = coreTitle(candidate.title);
  if (!core || !` ${wanted} `.includes(` ${core} `)) return 0;
  const leftover = tokens(` ${wanted} `.replace(` ${core} `, ' ').trim());
  if (leftover.length === 0) return 1;
  const context = new Set(tokens(normalize(`${candidate.artist} ${candidate.album ?? ''}`)));
  const fit = leftover.filter((word) => context.has(word)).length / leftover.length;
  return fit > 0 ? 0.6 + 0.4 * fit : 0;
}

/**
 * Confidence (0..1) that `candidate` is the requested song. Documented heuristic, not a probability:
 * title match (exact 1, near-exact ~0.8-0.9, prefix/contains <= 0.6, shared words <= 0.5), scaled by
 * the artist's fit (a wrong artist caps an exact title at 0.55), a small album/language lift (a
 * different language than asked for scales the score by 0.6), and a penalty for a version nobody asked for (a karaoke cut is never the song).
 */
export function scoreCandidate(request: MatchRequest, candidate: MatchCandidate): number {
  const version = detectVersion(candidate.title);
  const asked = detectVersion(request.title ?? request.query ?? '');
  let best = 0;
  for (const option of split(request)) {
    let score = titleScore(option.title, candidate.title);
    if (score === 0) continue;
    if (option.artist) score *= 0.55 + 0.45 * artistFit(option.artist, candidate.artist);
    best = Math.max(best, score);
  }
  if (!request.title?.trim() && request.query) best = Math.max(best, freeTextScore(request.query, candidate));
  if (best === 0) return 0;
  let score = best;
  if (request.album && candidate.album) {
    const album = normalize(request.album);
    const found = normalize(candidate.album);
    if (album && found && (found.includes(album) || album.includes(found))) score = Math.min(1, score + 0.05);
  }
  if (request.language && candidate.language) {
    score = normalize(request.language) === normalize(candidate.language) ? Math.min(1, score + 0.05) : score * 0.6;
  }
  if (version !== asked) score *= SOFT_VERSIONS.has(version) ? 0.6 : 0.4;
  return Math.round(score * 1000) / 1000;
}

/** Candidates with their scores, best first. Excluded versions are dropped; ties keep the provider's order. */
export function rankCandidates<T extends MatchCandidate>(request: MatchRequest, candidates: readonly T[]): Ranked<T>[] {
  const excluded = new Set(request.excludeVersions ?? []);
  return candidates
    .map((candidate, order): Ranked<T> => ({ candidate, score: scoreCandidate(request, candidate), version: detectVersion(candidate.title), order }))
    .filter((entry) => !excluded.has(entry.version))
    .sort((a, b) => b.score - a.score || a.order - b.order);
}

export type MatchStatus = 'matched' | 'ambiguous' | 'unmatched';

export interface MatchOutcome<T> {
  readonly status: MatchStatus;
  readonly best?: Ranked<T>;
  readonly alternatives: readonly Ranked<T>[];
}

/** A credit's names, each normalised: "A, B & C" and "B, A" share both people. */
function artistNames(artist: string): Set<string> {
  return new Set(artist.split(/\s*(?:,|&|\band\b|\bx\b|×|\/)\s*/iu).map(normalize).filter(Boolean));
}

/**
 * Two rows that are the same recording on different releases never make a match ambiguous. Releases
 * credit the same song differently ("A, B" on the album, "B, A, C" on a compilation), so the artists
 * only need to share most of the shorter credit.
 */
function sameRecording<T extends MatchCandidate>(a: Ranked<T>, b: Ranked<T>): boolean {
  if (a.version !== b.version || coreTitle(a.candidate.title) !== coreTitle(b.candidate.title)) return false;
  const left = artistNames(a.candidate.artist);
  const right = artistNames(b.candidate.artist);
  const shared = [...left].filter((name) => right.has(name)).length;
  return shared > 0 && shared * 2 >= Math.min(left.size, right.size);
}

/** Decides what a ranked list means: one clear match, a tie, or nothing trustworthy. */
export function classify<T extends MatchCandidate>(ranked: readonly Ranked<T>[], maxAlternatives = 2): MatchOutcome<T> {
  const top = ranked[0];
  if (!top || top.score < MATCH_THRESHOLD) {
    return { status: 'unmatched', alternatives: ranked.filter((entry) => entry.score >= ALTERNATIVE_FLOOR).slice(0, maxAlternatives) };
  }
  const rest = ranked.slice(1).filter((entry) => entry.score >= ALTERNATIVE_FLOOR);
  const rival = rest.find((entry) => !sameRecording(top, entry));
  const ambiguous = rival !== undefined && rival.score >= MATCH_THRESHOLD && top.score - rival.score < AMBIGUITY_GAP;
  return { status: ambiguous ? 'ambiguous' : 'matched', best: top, alternatives: rest.slice(0, maxAlternatives) };
}
