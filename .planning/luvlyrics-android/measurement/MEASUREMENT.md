# N0 measurement inventory: startup, instrumentation, search, playback

Source reading only. Nothing here was built, run on a device or timed. The checkout had uncommitted work, so line
numbers are for that working tree. "unknown" means not confirmed.

Path prefixes: `M/` = `apps/mobile/src/`, `K/` = `apps/mobile/android/app/src/main/java/com/lyricflow/app/`,
`H/` = `M/services/search/hybrid/`.

## 1. Startup critical path (apps/mobile)

"Blocking" means the first usable screen waits for it. No step below has a measured duration.

| # | Step | Where | Blocking? | Delay / timeout / retry | Time it from outside |
|---|---|---|---|---|---|
| 1 | Process start, `MainApplication.onCreate`: display scale, `LaunchGuard.init`, delete old prefs file | `K/MainApplication.kt:44-61` | blocking | none | `am start -W` |
| 2 | Start `StartupPreloader` thread: read-only open of the library, all visible songs and playlists to one JSON string | `K/MainApplication.kt:57`, `K/startup/StartupPreloader.kt:16-121` | parallel; awaited at step 8 | grows with library size | no mark |
| 3 | `loadReactNative`, Expo lifecycle dispatch | `K/MainApplication.kt:67-68` | blocking | none | `am start -W` |
| 4 | Activity: launch guard read, then synchronous `commit()` write, display scale, `super.onCreate` | `K/MainActivity.kt:84-99`, `:22-42`, `K/recovery/LaunchGuard.kt:45-48` | blocking | 3 unhealthy starts open the rescue screen (`LaunchGuard.kt:15`) | `am start -W` |
| 5 | Splash is the window background only. Expo Updates is off, launch wait 0 | `res/values/styles.xml` (`Theme.App.SplashScreen`), `AndroidManifest.xml:43-45` | n/a | no `preventAutoHide` call found | screen recording |
| 6 | JS entry: font patch, `Sentry.init`, app import (the static import graph evaluates here), root registration, widget and JS-awake registration | `apps/mobile/index.ts:2-34` | blocking | Sentry `tracesSampleRate 0.2` (`:10`). `inlineRequires` setting unknown | no mark |
| 7 | `App` draws the loader and runs `initialize`; starts `preloadFeedCache` without awaiting it | `M/App.tsx:97-100`, `:241-251` | feed read is deferred | none | no mark |
| 8 | `Promise.all`: preloader result, audio mode, fonts (Ionicons and three SF OTF files, about 780 KB together) | `M/App.tsx:109-121`, `M/services/NativeStartup.ts:11-21`, `M/constants/fonts.ts:47-49` | blocking | preloader wait up to 3000 ms (`StartupPreloader.kt:34-36`), then `JSON.parse` of the whole library on the JS thread | no mark |
| 9 | `initDatabase`: open, pragmas, create tables, column checks | `M/App.tsx:124`, `M/database/db.ts:100-104`, `:109` onward | blocking | locked `is_hidden` migration: 3 tries, 500 ms apart (`db.ts:343-358`). If init throws, the database is **deleted and recreated** (`db.ts:64-82`) | no mark |
| 10 | Put preloaded songs and playlists in the stores | `M/App.tsx:126-140` | blocking (`fetchPlaylists` at `:139` is not) | none | no mark |
| 11 | `restoreNativeQueue`: starts the playback service and waits for its engine | `M/App.tsx:143`, `M/store/playerStore.ts:652-667`, `K/modules/MainPlayerModule.kt:393-396`, `:451-464` | **blocking** when a saved queue exists | polls every 20 ms, up to 100 times (2000 ms) | no mark |
| 12 | Fallback when the preload is empty or null: `fetchSongs`, `fetchPlaylists`, restore queue, last played | `M/App.tsx:148-155` | blocking, sequential | as step 11 | no mark |
| 13 | Queue the idle jobs, `setIsReady(true)` | `M/App.tsx:163-211` | jobs deferred | see below | no mark |
| 14 | Any error in 8-12 retries the whole block | `M/App.tsx:101-104`, `:214-224` | blocking | 3 attempts, **2000 ms** between them (`:221`), 4000 ms of fixed wait worst case | `[APP] Initialization error` in `ReactNativeJS` |
| 15 | Providers and navigator mount; initial tab `Stream` | `M/App.tsx:274-292`, `M/navigation/TabNavigator.tsx:184` | blocking | no readiness gate found in the providers (grep only) | no mark |
| 16 | `markStartHealthy` in an effect after `isReady` | `M/App.tsx:237-239` | not a frame or input signal | none | only CI's patched `LLBench` |
| 17 | Stream shows the cached feed if the step 7 read has finished, else placeholders; then loads the network feed | `M/screens/StreamScreen.tsx:98-99`, `:156-158`, `:244-249`, `M/services/stream/feedCache.ts:84-94` | content deferred | cache max age 3 days (`feedCache.ts:15`) | no mark |

There is no `reportFullyDrawn` call in the app's Kotlin sources.

**Idle jobs** (`M/services/bootPhases.ts:19-35`): after `InteractionManager`, then 1200 ms plus the extra delay.

| Job | Total delay after interactions | `M/App.tsx` |
|---|---|---|
| crash report, download queue | 1200 ms | 163, 167 |
| lyrics scan queue | 1350 ms | 171 |
| search index | 1800 ms | 182 |
| ListenBrainz, playlist migration | 2100 ms | 175, 205 |
| stream cache limit | 2400 ms | 178 |
| Luvs warm-up (skipped in Battery Saver) | 5200 ms | 187 |
| offline playlists | 6200 ms | 202 |
| update check | 7200 ms | 194 |
| update watcher | 9200 ms | 198 |

`StreamScreen` also preloads Settings after 8000 ms (`M/screens/StreamScreen.tsx:138-139`).

**A 4 to 5 s launch:** no unconditional fixed sleep on the blocking path explains it. The conditional waits are
the 2000 ms retries (step 14), the engine poll up to 2000 ms (step 11), the preloader wait up to 3000 ms
(step 8) and the 500 ms migration retries (step 9). Which of these fire, and the cost of bundle evaluation,
library JSON and fonts, are unknown until traced.

## 2. Existing instrumentation

| Instrument | Start and end it really measures | Samples | Cannot prove |
|---|---|---|---|
| `am start -W` `TotalTime` (`.github/scripts/mobile-bench.sh:37`) | launch intent to the activity's first drawn window | 12 per build and ART state (`mobile-bench.yml:124-125`) | that the React screen exists or accepts input |
| `LLBench ready <ms>` (marker patched in by `mobile-bench.yml:68-73`) | process start to the JS `markHealthy` call | same 12 | a drawn or interactive frame; absent from normal builds; emulator only |
| `mobile-bench.sh` frames (`:50-68`) | `gfxinfo` while flinging Settings | 3 per state | any other screen; phone behaviour |
| `LLPerf` `tapUp` / `playing` (`K/PerfMarks.kt`, `K/MainActivity.kt:70`, `K/services/PlaybackService.kt:167`) | last finger lift to the next `isPlaying = true`. Needs `setprop log.tag.LLPerf DEBUG` | per run: 1 + 5 Library, 3 Search (`apps/mobile/scripts/perf/low-end-baseline.sh:113-161`) | audible output; that the tap caused the playback; the right track |
| `low-end-baseline.sh` frames | `gfxinfo` for library scroll, Stream scroll, player open/close, lyrics | 1 per scenario per run | cold start; which thread caused jank |
| Shared trace (`packages/shared/performanceTrace.ts`) | monotonic events per attempt, one active attempt per scope, ring of 250 records (`:6`, `:158`) | whatever is driven by hand | anything by itself; off by default |
| Android trace (`M/services/performanceTrace.ts`; `EXPO_PUBLIC_PERF_TRACE=1`, `:153`) | `query.changed` (last keystroke) to `search.dispatched`, `catalog.completed`, `results.committed`, `results.presented` (next animation frame), `result.selected`, `playback.observed` (two consecutive advancing native status reports, `:104-120`). Exported to logcat as `[ALLEGRA_PERF_TRACE_*]` (`:138-144`), saved by `scripts/perf/capture_android_trace.py` | manual | real pixels or audio; startup; the engine's partial answers |
| Web trace (`apps/web/src/lib/performanceTrace.ts`; `NEXT_PUBLIC_PERF_TRACE=1`, `:7`) | same events from `CommandPalette.tsx:304-311` and `useAudioPlayer.ts:579-586` (position past its start). `results.presented` only when a harness calls it (`:78-81`) | manual or harness | audio output |
| Web harness (`tests/performance/search-to-play.web.spec.ts`) | fixed English query typed at 35 ms per key (`:7`, `:172`); first option visible plus one frame (`:196-205`); audio `currentTime > 0`, `readyState >= 3` (`:214-217`) | 1 to 20, default 20 (`:11`); stops at first failure (`:247`); 1 s gap (`:249`) | phone anything; a known backend cache state (`:253`); runs against live providers |
| `scripts/perf/bench-search.mjs` | YouTube Music and JioSaavn request times from the machine running it | 10 queries x 3 rounds by default | catalog matching, debounce, drawing, phone network |
| `recentSearchMetrics` (`H/searchService.ts:24-58`) | engine cache state, first results, provider outcomes; 200 entries in memory | live use | it has no caller in the app, so nothing exports it |
| `[diag:*]` logcat (`M/utils/diag.ts`) | free-form lines after `lyricflow://diagnose` | n/a | timing |
| `FrameWatch` (`K/startup/FrameWatch.kt`) | flags a phone slow after two 10 s windows with over 10% of frames above 18 ms | internal | not an exported measurement |
| `apps/mobile/scripts/perf/build_android_perf.ps1` | builds a trace-enabled release APK | n/a | n/a |

`docs/perf-low-end.md` sets budgets (cold start `TotalTime` under 1.5 s on a Galaxy M31, 0.8 s on a normal
phone) and says emulator numbers are not evidence. No recorded phone results were found by this read
(`.planning/luvlyrics-android/baseline/` holds only status and fingerprint files by name; contents unread).

## 3. Search timing and behaviour

### 3.1 Constants

| Rule | Value | Where | Test |
|---|---|---|---|
| Phone library debounce | 120 ms | `M/screens/SearchScreen.tsx:84`, `:234` | none found |
| Online debounce (songs) | 300 ms; 0 if the engine's answer is fresh | `H/config.ts:57`, `:111-120`; `SearchScreen.tsx:283` | `config.test.ts` |
| Autocomplete debounce | 120 ms, no caller passes `'autocomplete'` | `H/config.ts:56` | `config.test.ts` |
| Minimum query | 2 code points | `H/config.ts:58`, `:105`; `SearchScreen.tsx:276` | `config.test.ts` |
| Hedge delay / catalog start | 600 ms / `parallel` | `H/config.ts:59-60` | `hedge.test.ts`, `engine.test.ts` |
| Provider timeouts | YouTube Music 6000 ms, JioSaavn 8000 ms | `H/config.ts:67-68` | `hedge.test.ts`, `engine.test.ts` |
| Inner fetch timeout (under the 8 s abort) | 25000 ms | `M/services/MultiSourceSearchService.ts:88`, `:127` | unknown |
| Album request timeout | 12000 ms | `M/services/search/catalogSearch.ts:13` | unknown |
| Prewarm | 500 ms after a list, first 2 playable songs (lyrics and art), remembers 200 | `H/config.ts:61-62`; `H/prewarm.ts:27-55`; `H/searchService.ts:69-80` | `prewarm.test.ts` |
| Freshness | fresh under 5 min, stale under 24 h, then dropped; future-dated dropped | `H/config.ts:65-66`; `H/swrCache.ts:28-41` | `engine.test.ts`; `swrCache.test.ts` exists |
| Engine cache size and eviction | 80 entries, LRU, a read refreshes recency | `H/config.ts:63`; `H/swrCache.ts:37-50` | `swrCache.test.ts` |
| Saved between launches | 24 newest by write time, written after 2000 ms quiet, format version 1 | `H/config.ts:64`; `H/searchService.ts:22-23`, `:56`; `H/recentStore.ts:24`, `:76-80` | `recentStore.test.ts` exists, `engine.test.ts` |
| Weak answers | catalog-only, partial-timeout and empty answers are stored already stale | `H/engine.ts:315-325` | `engine.test.ts` |
| Engine cache key | `tab|` + query with U+0300-036F stripped, lowercased, spaces collapsed | `H/engine.ts:102-104` | `engine.test.ts` ("feat." case) |
| Shared catalog answer | key is `trim().toLowerCase()`, kept 30 s, 8 entries | `H/providers.ts:42-43`, `:52`, `:74-90` | `providers.test.ts`, `inflight.test.ts` |
| Catalog matching concurrency | 6 | `H/providers.ts:41` | `providers.test.ts` |
| Breaker | 3 failures, 15 s open, doubling to 5 min | `H/config.ts:70`; `H/providerHealth.ts:36-84` | `providerHealth.test.ts` |
| Page size | 20 in config; catalog URL also asks `limit=20` | `H/config.ts:69`; `MultiSourceSearchService.ts:125` | unknown |
| Dedupe | ISRC, else folded title, lead artist, duration within 4 s, album | `H/normalize.ts:96-175` | `normalize.test.ts` |
| Ranking | weights table; provider prior YouTube Music 6 | `H/rank.ts:17-32`, `:53-111` | `rank.test.ts` |
| Script folding | Tamil and Devanagari romanised, loose phonetic key, ranking only | `H/searchText.ts:41-181` | `searchText.test.ts` exists |
| Field focus on entering Search | 250 ms timer | `SearchScreen.tsx:202` | none found |

### 3.2 Typeahead prefix cache (`packages/shared/typeahead.ts`)

`normalizeQuery` `:10-12` (NFKC, locale lowercase, whitespace, trim; accents and punctuation kept).
`words` `:14-16`. `matchesQuery` `:22-27`. LRU of 200 with no age limit `:37-65`. `instant` `:71-82`.
`TYPEAHEAD_DEBOUNCE_MS = 90`, `TYPEAHEAD_LIMIT = 8` `:86-88` (web only).

`packages/shared/typeahead.test.ts` covers case and spacing, word prefixes, longest prefix, exact hit, null and
LRU. It does not cover NFKC width, diacritics, punctuation, Tamil or Hindi, trailing spaces, an empty narrowed
result or an ignored empty key. `fixtures/typeahead-cases.json` adds those.

### 3.3 Screen behaviour a rewrite must decide on

- Android: `onlineAnswers` is a session-long `PrefixCache` (`SearchScreen.tsx:86`). An exact hit returns early
  (`:266-272`) and never asks the engine again, so the 5 min freshness rule does not apply to it.
- A prefix answer is shown at once; engine `partial` snapshots are ignored while one exists. A failed search
  then replaces the narrowed rows with an empty list.
- Only non-empty answers are cached (`:301`).
- The artist request (`:309`) has the song debounce but no abort.
- Local results are not paged; "All" shows 4 phone and 8 online rows (`:89`, `:513-514`).
- Phone search: native index with `*` appended (`M/services/NativeSearch.ts:9-17`), else SQL `LIKE` over title,
  artist, album and lyrics with one query per hit (`M/database/queries.ts:414-434`). `SearchModule.kt` details
  unread.
- `useHybridSearch` (`M/hooks/useHybridSearch.ts`) drives category results
  (`M/components/search/SearchCategoryResults.tsx:83`), same 300 ms and 2-letter rules.

### 3.4 Web

| Rule | Value | Where |
|---|---|---|
| Palette debounce | 90 ms | `apps/web/src/components/CommandPalette.tsx:159-183` |
| Cache | module-level `PrefixCache`, exact hit skips the fetch for the whole visit | `CommandPalette.tsx:57`, `:147-156` |
| Rows | asks for 8, shows 5, plus up to 2 recently played matches first | `lib/api.ts:246-248`; `CommandPalette.tsx:213-215` |
| Minimum length | 1 character | `CommandPalette.tsx:140` |
| Cancel / failure | previous request aborted; failure clears the rows | `CommandPalette.tsx:157-187` |
| Full search page debounce | 250 ms | `apps/web/src/App.tsx:749` |
| Field focus | 60 ms | `CommandPalette.tsx:118` |
| Server suggest | cached 600 s, key `suggest v1`, provider timeout 4000 ms | `apps/api/src/catalog/catalog.ts:49`, `:145-161` |
| HTTP cache | `max-age=60, s-maxage=600, stale-while-revalidate=86400` | `apps/api/src/routes/catalog.ts:8`, `:23` |
| Rate limit | 240 per minute | `apps/api/src/app.ts:219`, `:261-262` |

## 4. Playback timings and quality selection

### 4.1 Timings

| Rule | Value | Where |
|---|---|---|
| Media3 buffers | min 30 s, max 240 s, **1.5 s before start**, 3 s after rebuffer | `K/services/PlaybackService.kt:282` |
| HTTP connect / read | 15 s / 20 s | `PlaybackService.kt:299-300` |
| Stall watchdog | 4 s ticks, 4 ticks (about 16 s), at most 2 reloads | `PlaybackService.kt:36-40` |
| JS play, pause, seek | each wrapped in `setTimeout(..., 0)` | `M/contexts/PlayerContext.tsx:267-271` |
| Engine wait on queue commands | up to 2000 ms | `K/modules/MainPlayerModule.kt:451-464` |
| Online pick | `StreamService.playFromSearch` | `M/services/stream/StreamService.ts:197-211` |

Time from selection to first byte or audio through `/api/stream` is unknown.

### 4.2 Where bitrate and artwork size are chosen

No network-aware choice was found: no use of `NetInfo`, `isActiveNetworkMetered` or network capabilities.

| Choice | Rule | Where |
|---|---|---|
| API normalise: audio | `320kbps`, else last listed | `apps/api/src/lib/normalize.ts:18`, `:316-327` |
| API normalise: art | `500x500`, else last listed | `normalize.ts:23`, `:298` |
| API stream resolver | `320kbps`, else last | `apps/api/src/lib/streamResolver.ts:195` |
| API catalog image | `500x500`, else last | `apps/api/src/catalog/catalog.ts:713-716` |
| Phone catalog art and audio | `500x500` / `320kbps`, else last | `M/services/MultiSourceSearchService.ts:33-37`, `:61-62` |
| Phone Luvs (Kotlin) | last entry for both | `K/luvs/SaavnClient.kt:109-124` |
| Download staging | labelled `320kbps`; art `highResArt || thumbnail` | `M/components/BackgroundDownloader.tsx:132-138` |
| YouTube Music art | rewritten to `w544-h544` | `M/services/ytmusic/parsers.ts:100` |
| YouTube Music page art | rewritten to `w1080-h1080` | `M/services/ytmusic/browse.ts:123` |
| Phone hero art | rewritten to 1200 | `M/components/playlist/heroFade.ts:62-65` |
| Search prewarm and thumbnails | `highResArt || thumbnail` (the large image) | `H/searchService.ts:77-78`, `H/normalize.ts:73` |
| Web artwork | 56 / 160 / 320 are element sizes; the URL is unchanged | `apps/web/src/components/ui.tsx:116-124` |

Whether the phone `Artwork` component decodes down to its drawn size is unknown.

## 5. Gaps against `05-VERIFICATION.md`

| Gate | Existing evidence | Missing evidence |
|---|---|---|
| Cold launch to accepted input, under 1 s p95 | `TotalTime`, CI `LLBench` (emulator) | `reportFullyDrawn` or input-effect mark, per-phase marks, Macrobenchmark, physical p50/p95, library-size fixtures |
| Resume under 500 ms | none | everything |
| Web and Windows time to usable search | none | cold and warm navigation timing; wrapper timing |
| Touch feedback on next frame | aggregate `gfxinfo` | down-to-pressed timing |
| Cached row under 100 ms incl. backspace | unit tests of cache logic; optional trace | device measurement of keystroke to drawn row (120 ms local debounce already exceeds 100 ms for new phone queries) |
| New online query under 1.5 s at 256 kbps | laptop provider benchmark; web harness | shaped network, phone timing, debounce included, correctness of first row |
| Playback to audible output | `LLPerf` progress proxy | output capture, cache states, bitrate tiers (only 320 is selected) |
| Stall ratio under 1% | none | stall and listening-time accounting |
| Gapless quality switching | none | no switching feature was found |
| Recovery under 3 s; next track under 200 ms | none | outage and transition timing |
| Local ML rank and suggest | none | no model measured |
| Speech to intent under 500 ms | none | everything |
| Matched evidence, 30+ paired trials, p99 | 12 cold starts in CI | attempt IDs across tap to audio, device record, paired runs, raw samples |
| Network fixtures table | none | shaping gateway (the existing gateway only routes) |
| Payload budgets (5 KB, 25 KB, 1 KB) | none | byte counts |

## 6. Fixtures

- `fixtures/library.json`: 60 invented songs (`id`, `title`, `artist`, `album`, `durationSec`).
- `fixtures/typeahead-cases.json`: stateful scenarios; run each scenario's steps in order on a new
  `PrefixCache(capacity)`, searching `"title artist"`. Expected values come from running
  `packages/shared/typeahead.ts`. `set` ids are the pretend network answer.

A Kotlin port must reproduce two JVM-sensitive rules: `toLocaleLowerCase` uses the device locale, and prefix
slicing counts UTF-16 units.
