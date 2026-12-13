# LuvLyrics phone playback and reliability • 12 December 2026

## 1. Read first

1. This file in the linked checkout, then docs/current-codebase.md, AGENTS.md and CLAUDE.md.
2. audit/CODEBASE-KNOWLEDGE.md core brief, docs/README.md, audit/FIX-BACKLOG.md. The old audit is historical.
3. apps/mobile/AGENTS.md, apps/mobile/CLAUDE.md, apps/mobile/DESIGN.md and apps/mobile/src/ui/AGENTS.md.
4. [Previous playback audit](HANDOFF-2026-11-11-mobile-audit-continuation.md), [UI review](2026-12-12-UI-REVIEW.md), .github/workflows/mobile-apk.yml and scripts/mobile-release-notes.mjs.
5. Re-read the live diff. No earlier chat is needed.

## 2. Project context

Work only in C:\Users\nithy\.codex\worktrees\luv-reliability\allegra on fix/mobile-playback-reliability. This linked checkout was created from origin/main at 4eebdd7b687eae30e05f538b11e95074aa7e5550, PR #158. The original C:\dev\allegra checkout is on fix/web-karaoke-always-ai at adfc81cc, with existing .gitignore changes, two untracked ponytail skill directories and a cleanup handoff. Leave those alone. Remote origin is https://github.com/peterish8/allegra. Never target upstream.

Phone stack is Expo ~54.0.33, React Native 0.81.5, React 19.1, TypeScript, Zustand, Kotlin Media3, SQLite. In paths below JS means apps/mobile/src and KT means apps/mobile/android/app/src/main/java/com/lyricflow/app. Media3 owns the Android queue. The JS store mirrors it. iOS uses expo-audio.

## 3. Goal and current status

Finish a playback reliability patch and the scoped UI follow-up, then ship through the normal Android update channel. The user explicitly requested an immediate handoff mid-task. Work is uncommitted in the linked checkout. At capture, 22 mobile files changed, +322 / −221, before planning docs. No push, PR, merge, build publication or phone verification. Version 1.73.2 and notes are prepared locally. The latest public apk-latest was 1.73.1 from 4eebdd7b. Recheck before shipping.

## 4. Decisions and approvals

All quotes are from 2026-12-12.

| Status | User words | Scope |
|---|---|---|
| Approved | “playbak management and reliabilty of the app in general” and “P1 P2 P3” | Focus on the phone and record incidental issues. |
| Approved | “v bump as next v and launc the update end to end everything tests” | Implement, test, version, commit, push, open PR, merge after green checks and verify the update. No bypass of checks. |
| Approved | “prev next and pause play and closing app opening again same song shows continuing same position” | Exercise all of these. |
| Approved | “give read only another task to review frontends animations of btns” and “launch a luna max agent” | Read-only review completed. Luna Max stopped at handoff before any UI edits. Resume the UI implementation using gpt-6-luna with max reasoning. |
| Latest instruction | “now handof!!” | Stop here and leave an actionable continuation. |
| Proposed, no separate decision | 1.73.2, 20 s crash checkpoint, paused cold reopen | Defaults chosen for this patch. No rejected proposals. |

## 5. Work in the checkout

- JS/services/stream/StreamService.ts:160–173 now keeps remote routing first and calls JS/services/player/queueNext.ts for streams and downloads. Play next used to replace a paused or active Library queue. Fallback starts music only when idle. Tests cover both play states.
- JS/components/MiniPlayer.tsx:367 now uses JS/playback/nowPlayingLoad.ts alongside Now Playing. JS/services/NativeAudioPlayer.ts and JS/playback/nativeQueue.ts propagate failure or supersession from KT/modules/MainPlayerModule.kt. Loaders must never mark failed replacement loaded or play old audio.
- JS/playback/recovery.ts:97 replaces global blocking and polling with a song, selection and transport scoped attempt. Recovery uses the shared seek-before-play loader. Fallback song matching rejects partial artist names. JS/store/playerStore.ts:155–189,485–487 tracks pause during a load. This last correction needs a rerun.
- JS/store/playerStore.ts:631 checks for newer selections while restoring. It seeds positionStore from positionSec. JS/contexts/PlayerContext.tsx seeds the playhead before requesting a fresh status at line 217 and rejects errors from another media ID. The empty-player pause is cancellable.
- KT/services/PlaybackService.kt:124 ignores errors from paused prepares. Delayed retries check play intent and error identity. Old network callbacks are ignored. KT/modules/PlayerBridge.kt forwards media ID on errors and emits position on seeks.
- KT/playback/QueueEngine.kt:24,69,435 checkpoints while playing every 20 seconds, saves paused seeks and sets pause before restore prepare. KT/playback/QueueStore.kt:21 encodes snapshots on the writer. Normal swipe-away already calls saveNow. Do not promise exact crash persistence.
- KT/modules/PlayerBridge.kt:112 centralizes native skips. KT/views/NativeSwipeSkipView.kt:126 and NativeTransportBarView.kt:137 use it. A missing engine signals JS through onRemoteCommand. KT/modules/MainPlayerModule.kt:438 withQueue restarts and restores the queue before skip commands. NativeSkipView.kt still needs the same path.
- apps/mobile/app.json and update-history.json contain 1.73.2 and four entries. The old 1.73.1 rollback source is the verified published commit. Keep the rollback-compatible installer versionCode unchanged.

## 6. Artifacts

| Location | Purpose |
|---|---|
| This checkout and git diff HEAD -- apps/mobile | Complete working patch. No commit yet. |
| .planning/playback-glitches/STARTER-PROMPT-phone-playback.md | Restart instructions |
| .planning/playback-glitches/2026-12-12-UI-REVIEW.md | Read-only UI findings, recommended changes and acceptance |
| %TEMP%\luv-red.log and luv-focused.log | Before and first focused run |
| %TEMP%\luv-typecheck.log, luv-lint.log, luv-test.log, luv-mob-ts.log | Root gates and mobile typecheck |
| %TEMP%\luv-gradle.log and luv-mobile-ci.log | In-flight Gradle and phone CI output. Verify current tails and exit results. |
| [Public update](https://github.com/peterish8/allegra/releases/tag/apk-latest) | Latest listener release. Inspect the target commit and assets. |

## 7. Run and verify

PowerShell, starting at the linked checkout. Node v24.18.0 and npm 11.16.0 were available. Root and mobile npm ci already succeeded. Only reinstall if needed, with npm ci at root and npm ci --prefix apps/mobile. Disk free fell to about 6 GB during Gradle dependency resolution. Check Get-PSDrive C. Do not delete unrelated caches or stop unrelated builds.

~~~powershell
Set-Location C:\Users\nithy\.codex\worktrees\luv-reliability\allegra
git status --short --branch
git diff --stat
git diff --check
Get-Content "$env:TEMP/luv-gradle.log","$env:TEMP/luv-mobile-ci.log" -Tail 24
git fetch origin
gh release view apk-latest --repo peterish8/allegra --json name,targetCommitish,assets
Push-Location apps/mobile
.\node_modules\.bin\jest.cmd --runInBand --runTestsByPath src/playback/nowPlayingLoad.test.ts src/store/playerStore.native.test.ts src/services/stream/StreamService.test.ts src/playback/recovery.test.ts src/playback/nativeQueue.test.ts src/nativeRegressions.test.ts src/services/player/queueNext.test.ts
Pop-Location
npm run typecheck
npm run lint
npm test
npm run mobile:check
$env:JAVA_HOME='C:/Program Files/Eclipse Adoptium/jdk-21.0.9.10-hotspot'
$env:ANDROID_HOME="$env:LOCALAPPDATA/Android/Sdk"
$env:NODE_ENV='test'
Push-Location apps/mobile/android
.\gradlew.bat :app:testDebugUnitTest --max-workers=2 --console=plain
Pop-Location
~~~

Check each exit code. Do not overlap npm test (Convex) and mobile:check. The default Java on PATH was 8. Use the explicit JDK above or project-recommended JDK 17. Check local CI logs before starting duplicate jobs. GitHub Actions owns signed builds. For emulator transport checks use .github/scripts/mobile-player-probe.sh with an installed app or an APK and an output directory under Bash. Its assertions alone do not prove audible music.

## 8. Verified facts

- Root typecheck, lint and tests exited 0, including 109 Convex tests, before the final phone revisions. Mobile typecheck passed before the latest load guard change. Root gates exclude the separate phone package.
- Initial regression run failed four tests and passed 103. Two replaced Library with Stream, one late restore won, and one command log was Pause then Play.
- First wider run passed 154 of 155. The remaining test in JS/playback/nowPlayingLoad.test.ts:153–164 expected Play on the second load after a cold restore and got Pause. The subsequent change moved pause onto the in-flight load. The latest full mobile CI log now shows PASS for src/playback/nowPlayingLoad.test.ts after the correction. Check the full run separately.
- adb devices returned no phone. The emulator profile rosit_compact_review belongs to other work. No device, audio, screenshot, TalkBack, upgrade, signed build or release verification captured.
- At handoff the mobile secret scan, lint and typecheck advanced to Jest coverage. Gradle reached debug AAR metadata checks. Both runs were in progress. Monitor logs. No gate result can be inferred from a process starting. No HTML architecture report was generated before the handoff.

## 9. Findings and risks

| Priority | Evidence and remaining risk | Proof needed |
|---|---|---|
| P1 | Pause during recovery, late link responses, unsolicited playback on paused prepare. JS requests and native direct buttons use different paths. | Delay search, pause via notification and sleep timer, switch A→B→A, reconnect offline, release during load. Verify silence until explicitly requested. |
| P1 | NativeSkipView.kt:61 still drops taps without an engine. JS next, previous and queue index still predict success if native restore fails. | Remove service while paused, try each control, assert one move and correct actual sound or honest error. Check missing or corrupt snapshots. |
| P1 | Play next after service loss can hit an empty native queue. Native playNextItems calls awaitEngine without restoring first. | Paused Library → destroy service → queue a stream. Preserve list and silence. |
| P1 | Native loader returns false, but retry may call play on stale media. Selection can change after the command was sent. | Reject URI, timeout and replace while skipping. Verify no old audio under new title. |
| P2 | Immediate reopen may race an asynchronous snapshot write. Every 20 s a full queue is still collected on the main thread. | Measure large shuffled queues, check rapid clear, teardown and reopen. Prefer ordered writes across engine instances and a cheap cursor update if needed. |
| P2 | Song radio offered for a noncurrent track even though StreamService.startRadio rejects it. | Verify menu and stale selection semantics. Keep unrelated redesign out. |
| P2/P3 | Loading, targets, reduced motion and retry copy. | See the UI review. |

## 10. Remaining work in priority order

1. Read current logs, fix failures and prove the restored pause applies exactly once. Verify Gradle compiles Kotlin. Add native behavior coverage for save, restore, paused seek, failure and skip fallback. Existing QueueStore tests use its string overload, so exercise the snapshot overload directly.
2. Complete all P1 transport work and the UI review plan. Preserve the current MiniPlayer load changes when editing the button row.
3. Verify on emulator and phone if available, then finish scoped cleanup, architecture report, tests and release. Never treat missing evidence as success.

## 11. Acceptance and release plan

- Restore a shuffled queue [A,B,C] paused at B 42 s. Verify B, lyrics, progress, order and silence. Play resumes at 42 s. Previous after 3 s restarts B, a second Previous goes to A. Check exact threshold, first/last, repeat off/one/all, rapid double Next, mixed skips, single track, paused seek, active background and returning with a live service. Compare native position, notification, title and audible song. Test swipe close separately from process death.
- Exercise network loss, TTL expiry, link refresh and audio focus with play, pause, seek and simultaneous selection. Verify downloaded, streamed and mixed queues. Check Connect and LuvLink routing. Measure long queue saves and reduced motion.
- Run all commands above, plus npm run infra:test after version changes. Inspect all diffs, keep under 1,000 lines per changed module where practical. Use ponytail-session-allegra level=full against 4eebdd7b, produce the architecture skill’s temporary HTML report, and record actual tests. Graft/codebase graph in C:\dev\allegra predates the linked branch. Verify against live files.
- Recheck origin/main and apk-latest. If still 1.73.1, retain 1.73.2. Otherwise use the next patch and correct rollback source. Keep up to four listener-facing entries. Commit only intended files, push fix/mobile-playback-reliability to origin, open draft PR against peterish8/allegra main, attach it, inspect checks and emulator launch. Mark ready and use regular merge only after required CI passes. Monitor the main Mobile APK run through publication. Verify release metadata, checksum, package version, certificate continuity and in-place update from 1.73.1 on a disposable device. Never replace the release manually to bypass failed checks.

## 12. Open questions

Default to reopening paused with the same song and position after a deliberate close. Background playback should continue when the listener merely changes apps. Default to the existing skip semantics. Ask only if a user-facing decision actually blocks progress.

## 13. Guardrails

Follow AGENTS.md, CLAUDE.md and apps/mobile/CLAUDE.md. Keep Android Media3 authoritative, use requestPlayback for UI commands, never put isPlaying in the load dependencies, preserve seek ordering, current-song guards and routing. Use seconds in JS and milliseconds in Kotlin. No unrelated web, backend, auth or design changes. Use conventional commits with the configured author and no attribution or co-author lines. No staging unrelated work. No direct pushes to main, squash merges or unverified release claims.

## 14. Continue

Start from the linked checkout above. Inspect both logs and the working diff before editing, and finish the paused-restore regression first. Continue through the release gates unless the user changes direction.

## 15. Update — 13 December 2026

Done on fix/mobile-playback-reliability on top of the handoff commit, which was kept as it was:

- P1 skip fallback: NativeSkipView no longer drops a tap with no engine (PlayerBridge.skip returns null and the JS store handles it). JS next, previous and Up Next taps now wait for the engine's answer; a refused skip clears loadedAudioId so the shared loader reloads the song on screen with the JS queue, unless a newer pick replaced it.
- P1 Play next / Add to queue after service loss: MainPlayerModule restores the saved queue before inserting when the engine is empty.
- P1 stale media: a play tap on a song the player never loaded (failed load) goes through loadForNowPlaying (playUnloadedSong) instead of starting what the player still holds.
- P2 ordered writes: one process-wide QueueStore writer; restore reads through QueueStore.read(), which waits (bounded, 1 s) for saves and erases queued before it.
- P2 song radio: offered only for the current song on this phone.
- UI review: loading face (static ring) in the native play button, press feedback (scale, or opacity with reduced motion), NativeSkip 48 dp targets and TalkBack names, nudge icon fades under reduced motion, pill error copy no longer promises a tap retry from the text.
- Tests: playerStore.native (refused skips), nowPlayingLoad (retry tap), QueueStoreTest (snapshot overload, ordered read, bounded wait), TransportFaceTest, surface and naming tests updated.

Local results: npm run mobile:check exit 0 (237 suites, 1,916 tests; lint 0 errors), root typecheck, lint and npm test exit 0 (includes infra and 109 Convex tests). Kotlin compile and unit tests run only in CI here (no Android SDK in this environment).

Not verified: no emulator or phone was available, so audible playback, TalkBack reading, the restore/skip scenarios in section 11 and an in-place upgrade from 1.73.1 were not checked on a device. The ponytail cleanup skill and the architecture HTML report were not available in this environment.
