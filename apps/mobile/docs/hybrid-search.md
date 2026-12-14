# Hybrid search

LuvLyrics' online search asks YouTube Music which songs, artists, albums and playlists a query means, and falls back
to JioSaavn for songs when YouTube Music is slow or down. Audio always comes from the catalog (JioSaavn, then
Gaana): YouTube Music supplies metadata only, through the same InnerTube requests the music.youtube.com web client
makes, and `resolver.ts` matches each YouTube Music song to a playable catalog row.

Code: `src/services/search/hybrid/`. Screens: `SearchScreen.tsx` (songs) and
`components/search/SearchCategoryResults.tsx` (artists, albums, playlists), through `hooks/useHybridSearch.ts`.

## How one search runs

1. **Debounce.** A screen waits `fullDebounceMs` after the last keystroke and sends nothing online for fewer than
   `minChars` letters (letters, not UTF-16 units, so Tamil and Devanagari count properly). While it waits, Search
   shows the longest already-answered prefix, narrowed (`PrefixCache`), and the phone's own songs.
2. **Cache.** `SwrCache` (LRU, `lruSize` entries) answers by `tab|folded query`. Fresh (`staleAfterMs`): shown, no
   request. Stale (up to `maxAgeMs`): shown at once while a fresh answer loads. The `recentSize` newest answers are
   saved on the phone (`recentStore.ts`, AsyncStorage) and read back at the next launch; saved catalog songs are
   re-pointed at the Allegra stream route, since a catalog link can expire between launches.
3. **One request per key.** Everyone asking the same tab and query shares one run (`engine.ts`); a run is aborted
   only when its last listener leaves. Each screen is an `owner`, so a newer query replaces that screen's own
   run, and a late answer for an older query can never paint (generation numbers and the screen's sequence number).
4. **Hedged providers** (`hedge.ts`). YouTube Music starts at once. JioSaavn (songs only) starts with it when
   `catalogStart` is `parallel` (the default: its answer also primes catalog matching, saving one request per
   song) or at `hedgeDelayMs` when it is `hedged`. JioSaavn's answer is shown only after `hedgeDelayMs` and only if
   YouTube Music has not answered; YouTube Music's later answer replaces it. Each side has its own timeout.
5. **Matching, progressively** (`providers.ts`). YouTube Music's songs are matched to catalog rows with bounded
   concurrency and reported as an unbroken prefix: a song is reported only once every song before it in YouTube
   Music's order is settled. The engine ranks each update, so a newly matched song can still move above one already
   shown. Songs with no confident match
   are left out rather than guessed. Two listings matching one catalog row are shown once.
6. **Normalize, dedupe, rank.** Every answer becomes `SearchItem` (`normalize.ts`). Duplicates are merged by ISRC
   when both sides have one, otherwise by folded title, lead artist, duration (±4 s) and album. `rank.ts` orders a
   page with plain weights (`RANK_WEIGHTS`): title match on a phonetic key, artist words, exact artist rows first,
   unwanted versions (karaoke, lofi, slowed…) down unless asked for, audio tracks above videos above uploads, then
   play count and each provider's own order.
7. **Health.** `providerHealth.ts` counts consecutive YouTube Music failures. Past `breaker.failureThreshold` it
   stops asking for `breaker.openMs` (doubling up to `maxOpenMs` while probes fail): songs go straight to JioSaavn
   and the other tabs fail fast with a retry.
8. **Pages.** Artists, albums and playlists use YouTube Music's filtered search and its continuation token; Load
   more appends the next page, deduplicated against what is shown.
9. **Prewarm.** Once a song list has been on screen for `prewarmDelayMs`, the first
   `prewarmCount` playable songs get their lyrics looked up and their cover art fetched (`searchService.ts`). The
   prewarmer remembers the last 200 songs it warmed, so a song is warmed once unless it has dropped out of that list.

## Languages without a model

`searchText.ts` folds case, accents, width and punctuation, and transliterates Tamil and Devanagari to a Latin
phonetic key (consonants, vowel signs, virama, nukta), then collapses spelling variants common in typed Indian
English (aa/a, ee/i, oo/u, th/t, zh/l, double letters, v/w, and so on). "kannana kanne", "kanaana kane" and
"கண்ணான கண்ணே" meet on one key, so ranking can compare them. There is no LLM, embedding or search server.

## Settings and measurement

Every timing and size is in `SEARCH_TIMINGS` (`config.ts`); `withTimings()` overrides them and clamps bad values.
The values there are the spec's starting points, not measured optima. The engine reports `cache`, `first-results`,
`provider` and `done` metrics; `searchService.ts` keeps the latest 200 in memory (`recentSearchMetrics()`), and
the existing `androidPerformance` search attempts still wrap the songs search on Search.

`scripts/perf/bench-search.mjs` sends the app's own YouTube Music and JioSaavn requests for a fixed set of Tamil,
Hindi, English and transliterated queries and reports p50/p90 per provider and when the first songs could show
under each `catalogStart` policy. It measures the network where it runs, not a phone, and it does not time
catalog matching. Run with `NODE_USE_ENV_PROXY=1` behind a proxy.

## Known limits

- YouTube Music has no public search API; InnerTube is the web client's private API and can change without notice,
  and its terms may not allow this use. Parsers return empty results on surprises, and JioSaavn keeps songs working.
- JSON parsing of provider responses happens on the JS thread (React Native's `fetch().json()`); matching and
  ranking a page are small, but have not been timed on a low-end phone yet.
- Neither provider returns ISRCs in these responses today, so dedupe falls back to the metadata rule.
