# Verification and replacement gates

Nothing here has passed yet. These are planned checks. Tie every entry in 02 to at least one behavior test and one observable result. Mark each pass, fail, blocked, unsupported or untested, with an artifact. State unsupported product requirements explicitly rather than calling fallback full coverage.

## Matched evidence

Record SHA plus dirty delta fingerprint, exact build type, device model, API, RAM and refresh rate, locale, text size, accessibility, battery saver, account fixture, library size, audio output, model version, connectivity and cache state. Use release-like physical Android builds. Debug JS, emulators and synthetic network runs are separate evidence. Baseline/candidate alternate order. Use identical known tracks, search strings and backend fixtures. No production load testing, private speech capture, real credentials, session replay or copyrighted test downloads.

Use monotonic timestamps and an anonymous attempt ID across tap, committed input, lookup, matching, row draw, selection, resolution, first byte, buffer ready, playback progressing, first audio and recovery. Distinguish request acceptance from durable action and actual audible playback. Measure first audio with controlled synthetic markers and output capture where possible. Otherwise label the progress proxy. Include timeouts, count attempts, failures, aborts and retries separately. Retain raw sanitized observations. Start with 30 paired trials for critical cases, repeat noisy cases, aim for 100+ for tail reporting. Report p50/p95 and p99 only when supported by adequate samples. Never sum percentiles.

## Proposed targets for sign-off

| Measurement | Start and finish | Target to test |
|---|---|---|
| Android cold launch | Launcher intent to correct restored screen accepting a real tap or keystroke and displaying its effect | Under 1,000 ms, stretch under 500 ms. Report p50 and p95 by class. Require p95 under 1 s on agreed reference phones before claiming the goal. |
| Resume | Task foreground to preserved usable destination | Under 500 ms. No branding replay. |
| Web and Windows | Navigation or wrapper start to same usable search action | Report separately cold/warm and network-dependent timing. Target subsecond warm. |
| Touch feedback | Down to visible pressed response | Next rendered frame where possible. No deferred gesture timer. |
| Search | Final edit to usable exact cached row | Under 100 ms including backspace. No unnecessary fresh request. |
| New online query | Last edit through debounce to first correct playable visible row at 256 kbps | Under 1.5 s. Blank art allowed. |
| Playback | Selection to audible output | Stretch under 500 ms strong, under 1 s typical, 2 s at 256, 4 s at 128 kbps. Report all tiers and cache states. |
| Continuity | Stall time divided by active listening time after startup, excluding seeks and pauses | Under 1% on sustainable links. No wrong tracks, involuntary resumes or double playback. |
| Switching | Timestamped output at controlled quality boundary | No inserted gap, duplicated phrase, timeline jump or click. Report buffer-adjusted upgrade delay. |
| Recovery | Connectivity restored to progressing audio when stalled and still requested | Aim under 3 s. Prepared next-track transition under 200 ms. |
| Local ML | Candidate ready to ranking, then suggestion displayed | Rank under 10 ms, suggestions under 30 ms. Measure model size, CPU, battery and incremental memory. |
| Speech | End of speech to finalized intent, then audible output separately | Aim under 500 ms to intent on capable devices. Track transcript accuracy, intent, chosen track, false activation and cancellation. |

Use Macrobenchmark, StartupTimingMetric, reportFullyDrawn only after meaningful readiness, Perfetto, jank/frame timings and native audio analytics. Compare compilation with and without a Baseline Profile. Record longest stall, memory, thermal throttling and bytes per successful play. Compare compressed initial result payload against 5 KB, first five thumbnails against 25 KB combined and resolution metadata against 1 KB. Revisit any target that harms correctness or audio quality. These are budgets, not measured promises.

## Network fixtures

| Download | Round-trip latency | Packet loss |
|---|---|---|
| 50 Mbps | 20 ms | 0% |
| 5 Mbps | 80 ms | 0.5% |
| 750 kbps | 180 ms | 1% |
| 256 kbps | 350 ms | 2% |
| 128 kbps | 600 ms | 3% |
| 64 kbps | 900 ms | 5% |

Reproduce constant links plus train traces, 5 Mbps → 128 kbps → offline 30 s → recovery, Wi-Fi to cellular, large latency spikes, burst loss, cold TLS, 429/5xx, refused/expired rendition, out-of-order providers and partial body disconnects. Test both full and depleted buffer at outage. Shape through a controlled local gateway for packet loss and jitter. Browser throttling alone is insufficient. Verify applied network conditions. Test range and seek through the actual API rewrite, including second request after seek and invalid range. Confirm active audio wins against feed art, downloading, scan and next-track preloading.

## Reanimate and human FBX review

1. Save a spec for each scenario before capture. Record legacy for parity. Establish an approved improved target separately. Identify target, destination, intentional differences, exact states, event, timing, curve, position, corners and accessibility. Use synthetic album art, static fixtures and identical fonts. Capture matching resolution, viewport, density, keyboard, trigger, fps and duration. Use Android device video for Compose and the browser tools for web. Record traces separately from capture overhead.
2. Compare launch sweep, discovery → focus, keyboard arrival, predictive arrow, typing/backspace, list refresh, scrolling to detail and back, song selection, mini → full player, swipe reversal, offline recovery and reduced motion. Compare by trigger and gesture progress. Keep each round's frames, filmstrips, side-by-side sheets, diff images and residuals under local .reanimate directories. Check actual diff visibility rules before committing anything.
3. Use motion-faithful timing within ±80 ms as an outer comparison limit, tighter for short transitions. For approved same-platform pixel matches aim for ≤2% mean frame mismatch, inspect worst frames too. Do not apply pixel equivalence across different viewports. Check text baselines, hit targets, press state, keyboard focus, image crop, scroll anchors and end states. Fix the largest deviation, recapture and iterate. A screenshot cannot prove touch quality or playback.
4. Human walkthrough with one hand on both sides, TalkBack, reduced motion, high contrast, large text, small phone, landscape, tablet, web at 360/768/1280/1920, Windows keyboard and pointer. Ask a tester to find a familiar song, correct a typo, play, switch apps and return, then change mood by voice. Record first wrong tap, repeated typing, hesitation, accidental playback and lost context. Separate observation from hypothesis. No hidden tester recording.

## Three independent cycles

**Cycle 1 · Contract and parity.** Inventory all legacy entry points and supported combinations, not only screen count. Test local/remote owner, auth, provider adapters, sync, queue, search, widgets, sharing, settings, lyrics, recovery, storage and migration fixtures including malformed data. Verify session restore across rotation, process kill, reinstallation assumptions and no network. Run Kotlin unit, lint, build and connected checks for new module using its actual wrapper. For applicable repo changes run root npm run typecheck, npm run lint, npm test and npm run mobile:check for legacy changes. Sync shared sources and run relevant Convex tests per repo rules. Avoid overlapping heavy suites. Do not deploy as a side effect.

**Cycle 2 · Integrated stress and UX.** Repeat core journeys on a fresh candidate. Run the network matrix, fast A/B/A taps, pause during resolution, skip/seek during switch, queue reorder, failed Connect acknowledgement, Back mid-animation, partial transcript cancel, wrong model availability, deleted account, two offline devices, reimport and replayed events. Validate five language modes including mixed code, local-only network audit, panic-free failures and all motion sheets. Repeat failed fixes plus neighboring actions. Record unresolved regressions.

**Cycle 3 · Signed upgrade rehearsal.** Use approved disposable same-signature installs with representative legacy state. Compare before/after counts, hashes and order of playlists, likes, downloads, queue, listening history, learning settings, library IDs, user identity and legacy permissions. Interrupt migration at every checkpoint, repeat safely, test export/import onto a second phone, restore after loss and rollback via a forward recovery path. Run sustained listening, lock screen, calls, Bluetooth, background, power saver, low space, app updates, remote handoff and physical-device benchmarks again. Rerun gates after final changes. A changed binary needs affected evidence refreshed.

**Release stop conditions.** No lost data, privacy leak, unmatched core behavior, wrong recording, duplicate playback, unresolved critical regression or unsupported silent substitution. Missing signing, untested hardware or incomplete flows stay visible as blockers. Publish only after explicit owner authorization, project release gates, evidence review and recovery rehearsal. Do not delete the reference implementation.

Evidence row template

| Outcome and Q IDs | Revision and device | Fixture and action | Expected | Observed | Metrics and sample count | Pass/fail/blocked | Evidence path | Owner and next action |
|---|---|---|---|---|---|---|---|---|
| N1 Q1–2 | pending | Cold open with saved query and paused queue | Correct route and interactive field | untested | — | untested | — | Opus to establish baseline |
