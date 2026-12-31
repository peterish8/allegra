# Source evidence and research handoff

## Three reports from the read-only references agent

### 1 · Kotlin interaction precedents

- **Prodit** `C:/dev/prodit/app/src/main/java/com/peterish8/prodit/ui/Kit.kt:147` gives a quick, firm press and a softer release. Use that distinction for Play, clear and filter controls. Keep typing and scrolling direct.
- **Prodit** `ui/App.kt:281–286` skips stagger on first placement and animates existing objects by identity. Show restored content immediately and keep the search field anchored as discovery changes to recent searches.
- **Rosit** `C:/dev/rosit-last-light-release/app/src/main/java/com/peterish8/rosit/v2/Motion.kt:51–66` preserves motion on retarget and snaps to destination in calm mode. `Stage.kt:762–774` uses drag distance and release velocity together. Apply this to interrupted Back gestures and player expansion. These are source observations, unverified on device.

### 2 · Search caching and ranking

- `apps/mobile/src/screens/SearchScreen.tsx:254–307` shows exact cached song matches immediately, including when backspacing to a previously answered query. `packages/shared/typeahead.ts:36–83` holds up to 200 normalized entries and filters the longest shorter cached prefix. It cannot recover a shorter query from a longer one alone. Exact hits bypass the hybrid engine’s freshness check (`engine.ts:221–244`). Preserve immediate results while adding stale refresh and account scoping.
- `apps/mobile/src/store/quickPicksStore.ts:42–60` uses history, likes, listens and languages. `apps/mobile/src/services/luvsTaste.ts:1–9` describes recency-weighted, artist-diverse seeds with online enrichment. Kotlin `luvs/LuvsEngine.kt:35–62` consumes a mutable candidate queue and seeds preferences from the library. Expose a read-only snapshot for discovery so Search never drains Luvs. No need to rebuild personalization or block startup on remote enrichment.

🌱 graft saved ~7,147 tokens this turn, 1 call.

### 3 · Historical data, sync and restoration

- Local history persists the 10 most recent distinct searches and 60 distinct streamed songs with counts and timestamps. Both use fixed AsyncStorage keys, without per-account keys. `apps/mobile/src/store/searchHistoryStore.ts:9–33`, `streamHistoryStore.ts:11–43`.
- A separate device SQLite log stores individual listens, start time, heard duration and exit type. Quick Picks uses the last 28 days for refresh signals, plus likes, languages and stream history, and requests account recommendations when signed in. `database/listenLogQueries.ts:1–49`, `store/quickPicksStore.ts:42–60`.
- With sync active, valid plays after five seconds enter a user-scoped outbox. Recently played and taste signals are sent separately with offline retry. `services/sync/LibrarySync.ts:188–221,376–414`.
- I found no app-level cross-device restoration of recent search strings or full local listen logs. Android allows system backup (`AndroidManifest.xml:39`), which does not establish what restores. Keep local personalization distinct from shared account history and verify device transfer separately. No edits.

## Primary session findings

Inspection snapshot 2026-12-30, C:/dev/allegra at c2ec0480 with 45 status entries. Only about 2.3 GB free on C at inspection. These are historical observations, not a clean baseline. No device profile, build, provider probe, deployment, model training, benchmark or feature implementation took place. Codebase-memory and graft were used for orientation, with direct source checks. Recheck current paths and dirty changes. Never assume a fresh clone includes uncommitted work.

| Evidence at snapshot | Consequence |
|---|---|
| apps/mobile/App.tsx redirects to src/App.tsx. Its lines 98–245 preload feed, join native data, audio mode and fonts, open the database, restore songs/playlists and native queue before ready. Retry can add 2 s twice. Loading view has looping MusicLoader bars. | Instrument before blaming React Native or retries. Keep existing post-frame jobs deferred. Do not mark a healthy start from an empty splash. |
| apps/mobile/src/navigation/TabNavigator.tsx 201–205 already includes Search last. RootNavigator.tsx suppresses mini player on Luvs. | Reuse the four destinations and Luvs focus/audio behavior. A missing tab on a shipped build would require version comparison. |
| apps/mobile/src/screens/SearchScreen.tsx 202 schedules focus at 250 ms. Lines 254–307 use the hybrid engine and prefix answers. Lines 615–677 expose profile, help, scanner, voice, scope, categories and top match. | Replace unconditional focus with entry intent. Retain secondary functions. Existing cache is not proof of complete restoration. |
| apps/mobile/src/services/search/hybrid/config.ts 56–61 uses 120 ms suggestions, 300 ms full search, 600 ms fallback delay, parallel catalog, 500 ms prewarm. | Benchmark before tuning. searchService.ts, engine.ts, hedge.ts, inflight.ts, swrCache.ts and tests are first references. |
| apps/mobile/src/services/stream/officialSearch.ts 37–43 waits for two initial results. It is a separate helper used in voice, Connect and other paths. | Earlier transcript overgeneralizes this to all search. Do not replace the main hybrid engine with this helper. |
| apps/web/src/App.tsx 532–555, 749 and 1899–1917 connect search and CommandPalette. SearchResults.tsx supports artist, album and song views. | Preserve keyboard, DJ, top-result, route and search-all semantics. Verify real route at current HEAD. |
| apps/api/src/lib/streamResolver.ts 114, 184–203 caches URL by song and prefers 320. apps/mobile/src/services/MultiSourceSearchService.ts 33–37 prefers 500px artwork and 320. Android native SaavnClient also needs review. | Inspect actual stream variants and all playback entry points. Quality labels alone do not prove seamless switching. |
| apps/mobile/src/hooks/useVoiceCommands.ts 65–78 and store/voiceSearchStore.ts 104–111 can start catalog lookup from partial speech. utils/voiceIntentParser.ts handles explicit commands. services/voicePlay.ts routes through Connect. | Stop personal text at the input boundary before any speculative request. Preserve remote playback routing. |
| apps/mobile/android/app/src/main/java/com/lyricflow/app/modules/VoiceInputModule.kt 78–107 prefers on-device and can use system recognition. | Default system fallback may use a network. Explicitly enforce local-only behavior for private conversations. |
| 114 Android .kt files, 28 screen .tsx files counted. Media3 declared in apps/mobile/android/app/build.gradle. | Counts are not parity coverage. Inventory native services, JS jobs, deep links and obscure dialogs too. |
| tests/performance/search-to-play.web.spec.ts 240–255 records progress and checks at least one success. Both clients have performanceTrace utilities. | Extend existing instrumentation. One successful sample is inadequate for the release gate. |

## Reference systems and research trail

Read C:/dev/rosit-last-light-release/app/build.gradle.kts and version catalog again. Observed Kotlin, Compose, lifecycle, coroutines, Room, DataStore, Coil, WorkManager, Android Convex and ML Kit dependencies. Match architecture where appropriate. Keep Allegra media capabilities, visual identity and protocols. Rosit and Prodit Kotlin references above were inspected in source only.

Local skills under C:/Users/nithy/.codex/skills include fbx, fbx-feel, fbx-behave, fbx-benchmark, fbx-polish, ui-unified-app and its references, daylight-moodboard, gfx-art-direction, gfx-animation, codebase-memory. Reanimate and grill-me/grilling are under C:/Users/nithy/.agents/skills. FDX was explicitly corrected to FBX. Use native motion and graphics where they help. No implicit need for character animation. Existing Reanimate scripts target browser/video. Android requires matched recording and frame extraction. The interview is completed, do not repeat it.

Daylight locally inspected [layered cover study](https://in.pinterest.com/pin/1145392117763598648/) and [artwork/list composition](https://in.pinterest.com/pin/1145392117762043709/). Treat as composition cues only. They are neither approved screens nor reusable artwork. No finished visual references were captured.

- [Media3 networking and disk cache](https://developer.android.com/media/media3/exoplayer/network-stacks), [preloading](https://developer.android.com/media/media3/exoplayer/preloading-media/preloadmanager), [analytics](https://developer.android.com/media/media3/exoplayer/analytics), [HTTP Range](https://developer.mozilla.org/en-US/docs/Web/HTTP/Guides/Range_requests). Instrument actual transferred bytes, playback state and stalls.
- [RFC 8216](https://datatracker.ietf.org/doc/html/rfc8216#section-6.2.4) and [Apple authoring requirements](https://developer.apple.com/streaming/hls-authoring-specification-for-apple-devices.html). Require aligned media timelines. No provider support was established.
- [Offline-first Android](https://developer.android.com/topic/architecture/data-layer/offline-first), [Compose migration](https://developer.android.com/develop/ui/compose/migrate/strategy), [Macrobenchmark](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-metrics). Compose guidance concerns Views. The user superseded the earlier migration proposal with an isolated build.
- [Recommendation stages](https://developers.google.com/machine-learning/recommendation/overview/types), [XGBoost ranking](https://xgboost.readthedocs.io/en/stable/tutorials/learning_to_rank.html), [ONNX mobile](https://onnxruntime.ai/docs/tutorials/mobile/). Benchmark simple ranking first. [King reporting](https://mobilegamer.biz/how-king-balances-human-and-ai-powered-design-in-candy-crush-saga/) did not establish XGBoost use for this case.
- [Android speech](https://developer.android.com/reference/android/speech/SpeechRecognizer), [ML Kit recognition](https://developers.google.com/ml-kit/genai/speech-recognition/android), [on-device prompt API](https://developers.google.com/ml-kit/genai/prompt/android). Check supported models, languages and device availability at implementation. No guaranteed multilingual or offline support.

## Latest workflow and worktree cleanup · supersedes historical clone suggestions

C:/dev/allegra is the sole registered Git worktree, still on codex/monochrome-allegra at c2ec0480. The user means primary workspace, not a request to rename or switch branch. Build the independent app in this one checkout. No extra Git worktrees for workers. All 32 existing local branch refs and the shared stash were compared before and after and matched. No product code was edited here. Six secondary registrations removed, five already missing registrations pruned. C free space increased from about 2.31 to 14.30 GB decimal during cleanup. Recheck before large builds.

Private local recovery folder outside Git at C:/Users/nithy/AppData/Local/AllegraWorktreeBackup/20261230-0140. It contains the three release prototype files, a local environment file, debug keystore, four native libraries, worktree list, branch and stash refs. File copies were hash checked. Do not print, upload, commit, share or automatically import the backup.

Git reported Directory not empty for three paths after detaching them. Automatic approval review blocked direct removal by policy, including targeted link removal. Residual folders contain node_modules, links and other checkout files. These paths are not registered worktrees. Measurements are logical bytes, not guaranteed freed disk space.

- C:/Users/nithy/.codex/worktrees/luv-reliability/allegra — 1,613,151,931 bytes
- C:/Users/nithy/.codex/worktrees/music-world-cup/allegra — 1,613,158,680 bytes
- C:/Users/nithy/.t3/worktrees/allegra/t3-ce687db3-a3f9d809e314018c — 1,613,149,267 bytes

Do not treat any of these as the current source or start work in them.
