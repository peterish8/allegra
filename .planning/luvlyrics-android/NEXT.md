# Where the Kotlin LuvLyrics build stands

Saved 2026-12-30. Phase 1 (writing the code) is nearly finished. Phase 2 (testing) has not started.

**The app builds (`:app:assembleDebug`, exit 0) but has never been opened on a phone or an emulator.** No Kotlin unit test, lint
or release build has been run. Treat every feature as "code written", not "works".

## Written

Foundation, launch and restore, Search, playback, queue, players, lyrics, adaptive quality, library, playlists, downloads, Stream,
Luvs, artist and album pages, suggestions, stats, encrypted backup, voice Allegra, sign-in, sync and the first-sync choice, Connect,
LuvLink, Echo rooms, ListenBrainz, Blend, sharing, scanner, World Cup, widget, updates, imports from Spotify, a file and the old app,
About and feedback, crash rescue screen, player and lyrics tools.

Website: lighter song files on slow links, `?quality=` in the API, search that resumes, recent searches, a held choice.
Windows: opens where it was closed (version 0.5.0, 14 Rust tests pass; the window itself was not tried by hand).

## Left in Phase 1

1. Two helpers were auditing for gaps and were stopped part-way: LIB, DL and STR rows (library), LCH, SRCH, PLY and NAT rows (player).
   Their notes are in LEDGER-NOTES.md. Finish the rows they did not reach and read their code once: it compiles but was not reviewed closely.
2. Music World Cup has pages but no way in. Add an `Act` in the Create sheet (`ui/Sheets.kt`), a row in Profile (`ui/SettingsPages.kt`)
   and a shelf in Stream (`ui/Pages.kt`, songs from `WorldCups.mix()`). They open `Place(Kind.WorldCup)`.
3. Check that `EchoPage(key)` reads the room code from its place's `arg` when opened from a link.
4. Unit tests still to write: QueueMath, Typeahead, Prediction, SearchSession (reordered answers, touch hold, backspace), Snapshot, SyncPlan
   (`removeOps`), Ears in five languages, Seal and Crate, Book, Session, `plan`/`between`/`edited` in live/Wire.kt, LinkRoom, WorldCups, Quality.
   `app/src/test/resources/typeahead-cases.json` holds expected search answers from the shared TypeScript rules.
5. FEATURE-LEDGER.md rows still say "not ported", and CODEMAP.md stops at slice 4. Bring both up to date.

## Phase 2

Unit tests, lint, release build, emulator journeys (launch time against the old app and prototype, process kill, slow and offline network,
old-data import), root `npm run typecheck`, `lint` and `test`, design polish, the three cycles in the plan, then the ponytail cleanup and its
Kotlin update.

## Known gaps

- Echo host sends our song id, not a YouTube Music id, so other Echo apps probably cannot play it. No field for the room server.
- Old native queue file and stream-cache limit are not imported.
- Spotify sign-in returns only to `lyricflow://`, so it cannot finish in the side-by-side build.
- Widget start from the background is untried.
- `Feedback.URL` uses the old app's feedback server, a different Convex deployment from the one the app syncs with. This matches the old app.
- Left out on purpose: tour, rollback to an older version, debug overlay, listener provider keys, YouTube preview, extra cover styles.

## Needs the owner

Real signing key, Google sign-in, a real phone, the new certificate in `apps/web/public/.well-known/assetlinks.json`, merge, release, deploy.

## Build

```powershell
cd apps\luvlyrics-android
.\gradlew.bat :app:assembleDebug
```

Debug APK: `apps/luvlyrics-android/app/build/outputs/apk/debug/app-debug.apk`. It installs beside the current LuvLyrics as `com.peterish8.luvlyrics.next`.
