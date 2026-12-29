# Where the Kotlin LuvLyrics build stands

Phase 1: writing the code. Only compiling is checked in this phase; tests and emulator runs come in Phase 2.

## Written and compiling

Foundation, launch and restore, Search, playback, queue, mini and full player, lyrics, adaptive quality, library, playlists,
downloads, Stream, artist and album pages, share links, lyrics editor, music on the phone.

**None of it has been run yet.** Treat every row of the feature ledger as "code written", not "works".

## Next, in order

1. Luvs feed. Scan a code, code picture in the share sheet, Blends.
2. Suggestions and learning controls, stats, settings and profile, encrypted backup, voice.
3. Consent before sign-in, Connect, LuvLink.
4. Widgets, notification extras, updates, import from a file and Spotify, data from the old app.
5. The API ignores `?quality=` today: add it to `apps/api/src/lib/streamResolver.ts` and the contract. Matching web and Windows changes.
6. Phase 2: unit tests, lint, release build, emulator journeys, launch timing, three cycles.

## Build

```powershell
cd apps\luvlyrics-android
.\gradlew.bat :app:assembleDebug
```

Debug APK: `apps/luvlyrics-android/app/build/outputs/apk/debug/app-debug.apk`. It installs beside the current LuvLyrics as `com.peterish8.luvlyrics.next`.
