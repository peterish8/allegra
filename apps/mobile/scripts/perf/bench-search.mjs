#!/usr/bin/env node
/**
 * Hybrid search provider benchmark: how long YouTube Music (InnerTube /search, songs filter) and JioSaavn (the
 * app's catalog search) take for a fixed set of Tamil, Hindi, English and transliterated queries, and what that
 * means for the hedged search (services/search/hybrid). It sends the same requests the app sends, from wherever it
 * runs, so a laptop or CI number is a network number for that place, not a phone's. Tune SEARCH_TIMINGS from
 * phone traces; use this to compare settings and to see when a provider is slow or failing.
 *
 *   node apps/mobile/scripts/perf/bench-search.mjs [--rounds 3] [--hedge 600] [--yt-timeout 6000] [--saavn-timeout 8000] [--json]
 *
 * It does not time catalog matching (one more catalog request per YouTube Music song that the shared catalog
 * answer does not cover), so "first YouTube Music songs" below is a lower bound for the app.
 */
const args = process.argv.slice(2);
const flag = (name, fallback) => {
  const i = args.indexOf(`--${name}`);
  return i >= 0 && args[i + 1] ? Number(args[i + 1]) : fallback;
};
const ROUNDS = flag('rounds', 3);
const HEDGE_MS = flag('hedge', 600);
// The app's own deadlines (SEARCH_TIMINGS.primaryTimeoutMs and fallbackTimeoutMs): an answer after them never shows.
const YT_TIMEOUT_MS = flag('yt-timeout', 6_000);
const SAAVN_TIMEOUT_MS = flag('saavn-timeout', 8_000);
const JSON_OUT = args.includes('--json');

const QUERIES = [
  { lang: 'Tamil (script)', q: 'கண்ணான கண்ணே' },
  { lang: 'Tamil (transliterated)', q: 'kannana kanne' },
  { lang: 'Tamil (transliterated)', q: 'vaathi coming' },
  { lang: 'Hindi (script)', q: 'तुम ही हो' },
  { lang: 'Hindi (transliterated)', q: 'tum hi ho' },
  { lang: 'Hindi (transliterated)', q: 'kesariya' },
  { lang: 'English', q: 'blinding lights' },
  { lang: 'English', q: 'shape of you' },
  { lang: 'Artist', q: 'anirudh' },
  { lang: 'Typo', q: 'arijt singh' },
];

// The app's own request shapes (YTMusicClient.ts and MultiSourceSearchService.ts).
const YT_API = 'https://music.youtube.com/youtubei/v1/search?prettyPrint=false';
const YT_VERSION = '1.20260213.01.00';
const FILTER_SONG = 'EgWKAQIIAWoKEAkQBRAKEAMQBA==';
const SAAVN_API = 'https://jiosaavn-api-byprats.vercel.app/api/search/songs';

async function timed(run, timeoutMs) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  const started = performance.now();
  try {
    const count = await run(controller.signal);
    return { ms: performance.now() - started, ok: count > 0, count };
  } catch {
    return { ms: performance.now() - started, ok: false, count: 0 };
  } finally {
    clearTimeout(timer);
  }
}

const countKey = (json, key) => {
  let n = 0;
  const walk = node => {
    if (!node || typeof node !== 'object') return;
    if (Array.isArray(node)) { node.forEach(walk); return; }
    for (const [k, v] of Object.entries(node)) {
      if (k === key) n += 1;
      walk(v);
    }
  };
  walk(json);
  return n;
};

const youTubeMusic = q => timed(async signal => {
  const res = await fetch(YT_API, {
    method: 'POST',
    signal,
    headers: {
      'Content-Type': 'application/json',
      'X-YouTube-Client-Name': '67',
      'X-YouTube-Client-Version': YT_VERSION,
      Origin: 'https://music.youtube.com',
      Referer: 'https://music.youtube.com/',
    },
    body: JSON.stringify({ context: { client: { clientName: 'WEB_REMIX', clientVersion: YT_VERSION, hl: 'en', gl: 'IN' } }, query: q, params: FILTER_SONG }),
  });
  if (!res.ok) return 0;
  return countKey(await res.json(), 'musicResponsiveListItemRenderer');
}, YT_TIMEOUT_MS);

const jioSaavn = q => timed(async signal => {
  const res = await fetch(`${SAAVN_API}?query=${encodeURIComponent(q)}&limit=20`, { signal, headers: { Accept: 'application/json' } });
  if (!res.ok) return 0;
  const json = await res.json();
  return Array.isArray(json?.data?.results) ? json.data.results.length : 0;
}, SAAVN_TIMEOUT_MS);

const quantile = (values, p) => {
  if (values.length === 0) return null;
  const sorted = [...values].sort((a, b) => a - b);
  return sorted[Math.min(sorted.length - 1, Math.floor(p * sorted.length))];
};
const fmt = v => (v === null ? '—' : `${Math.round(v)} ms`);

/**
 * When the first songs could show under each start policy, from one measured pair. YouTube Music wins when it
 * answers; JioSaavn may show from the hedge delay, or from the moment YouTube Music failed or came back empty if
 * that was sooner ('parallel' starts its request at once, 'hedged' at that moment).
 */
function firstResults(yt, saavn, policy) {
  const release = yt.ok ? HEDGE_MS : Math.min(HEDGE_MS, yt.ms);
  const fallbackAt = policy === 'parallel' ? Math.max(release, saavn.ms) : release + saavn.ms;
  const candidates = [];
  if (yt.ok) candidates.push({ ms: yt.ms, source: 'youtube-music' });
  if (saavn.ok) candidates.push({ ms: fallbackAt, source: 'jiosaavn' });
  candidates.sort((a, b) => a.ms - b.ms);
  return candidates[0] ?? null;
}

const rows = [];
for (let round = 0; round < ROUNDS; round++) {
  for (const { lang, q } of QUERIES) {
    // One at a time, so the two requests never queue behind each other here.
    const yt = await youTubeMusic(q);
    const saavn = await jioSaavn(q);
    rows.push({ round, lang, q, yt, saavn, parallel: firstResults(yt, saavn, 'parallel'), hedged: firstResults(yt, saavn, 'hedged') });
  }
}

const pick = (list, f) => list.map(f).filter(v => v !== null && v !== undefined);
const ytOk = rows.filter(r => r.yt.ok);
const saavnOk = rows.filter(r => r.saavn.ok);
const summary = {
  ranAt: new Date().toISOString(),
  node: process.version,
  rounds: ROUNDS,
  hedgeDelayMs: HEDGE_MS,
  requests: rows.length,
  youTubeMusic: { answered: ytOk.length, p50: quantile(pick(ytOk, r => r.yt.ms), 0.5), p90: quantile(pick(ytOk, r => r.yt.ms), 0.9) },
  jioSaavn: { answered: saavnOk.length, p50: quantile(pick(saavnOk, r => r.saavn.ms), 0.5), p90: quantile(pick(saavnOk, r => r.saavn.ms), 0.9) },
  firstResults: Object.fromEntries(['parallel', 'hedged'].map(policy => {
    const firsts = pick(rows, r => r[policy]);
    return [policy, {
      p50: quantile(firsts.map(f => f.ms), 0.5),
      p90: quantile(firsts.map(f => f.ms), 0.9),
      fromJioSaavn: firsts.filter(f => f.source === 'jiosaavn').length,
      none: rows.length - firsts.length,
    }];
  })),
};

if (JSON_OUT) {
  console.log(JSON.stringify({ summary, rows }, null, 2));
} else {
  console.log(`Hybrid search provider benchmark, ${rows.length} queries (${ROUNDS} rounds), hedge ${HEDGE_MS} ms, node ${process.version}`);
  console.log('');
  for (const r of rows.filter(row => row.round === ROUNDS - 1)) {
    console.log(`${r.lang.padEnd(24)} ${r.q.padEnd(18)} YTM ${fmt(r.yt.ms).padStart(8)} ${r.yt.ok ? `${r.yt.count} songs` : 'failed'} · JioSaavn ${fmt(r.saavn.ms).padStart(8)} ${r.saavn.ok ? `${r.saavn.count} songs` : 'failed'}`);
  }
  console.log('');
  console.log(`YouTube Music  answered ${summary.youTubeMusic.answered}/${rows.length}  p50 ${fmt(summary.youTubeMusic.p50)}  p90 ${fmt(summary.youTubeMusic.p90)}`);
  console.log(`JioSaavn       answered ${summary.jioSaavn.answered}/${rows.length}  p50 ${fmt(summary.jioSaavn.p50)}  p90 ${fmt(summary.jioSaavn.p90)}`);
  for (const [policy, s] of Object.entries(summary.firstResults)) {
    console.log(`First songs (${policy.padEnd(8)}) p50 ${fmt(s.p50)}  p90 ${fmt(s.p90)}  from JioSaavn ${s.fromJioSaavn}  none ${s.none}`);
  }
}
