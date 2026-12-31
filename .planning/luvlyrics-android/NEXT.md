# Where the Kotlin LuvLyrics build stands

Continuing? Start with `HANDOFF-2026-12-30-cloud.md`, then `DESIGN.md` and `IMPLEMENTATION-PLAN.md`. The plan replaces the short list below.

Saved 2026-12-30. Phase 1 (writing the code) is done except the rows listed below. Phase 2 (testing and polish) is under way.
Branch `feat/luvlyrics-android`, draft PR 185. The old app is untouched. EVIDENCE.md holds what was measured and where.

## Works on the emulator (Android 15 image, invented songs from `tools/mock-api.mjs`)

Every page has been opened by hand or by the recorded tour. Unit tests pass. Pages grow out of what was touched; the player pushes
the page up; Stream has the old header and "Jump back in"; Library is a cover grid; the profile is a side bar;
the app mark at the top right opens updates; messages are frosted and can be swiped away.

The records room (`Place(Kind.Records)`) is new: sleeves on a shelf, a record on a table, and the needle starts the song.
The owner once removed a spinning-record look from Now Playing. This is a separate room and Now Playing keeps its Apple Music layout.

Look, from the owner's five pictures (2026-12-30): true black, greys without blue, a thin light edge, very round covers, the chosen
filter lit in the song's colour. This replaces the older instruction to copy the old app's greys. A playlist or mix opens as a hand
of covers, Popular now is a cover carousel, listening stats use large numbers with light from below. Settings has an optional click
wheel for Now Playing (off by default), and the player on a phone held sideways is a window of covers.

## Next, in this order

1. Lint, the shrunk release build and launch times against the old app and the prototype (`tools/launch-bench.ps1`).
2. Journeys: 256k / 128k / 64k and offline, process kill, import of an old library, large text, landscape and tablet.
3. Partial rows in FEATURE-LEDGER.md that are worth it.
4. Root `npm run typecheck`, `lint` and `test`. Three cycles in the plan, recorded in EVIDENCE.md.
5. Ponytail cleanup, with the Kotlin app added to that skill. Then Convex tests.

## Known gaps

- The first opening of the player after a launch has one slow frame (about 70 ms on the emulator). Later openings have none.
- Echo host sends our song id, not a YouTube Music id, so other Echo apps probably cannot play it. No field for the room server.
- Old native queue file and stream-cache limit are not imported.
- Spotify sign-in returns only to `lyricflow://`, so it cannot finish in the side-by-side build.
- Widget start from the background is untried. The updater has no `luvlyrics-android-latest` release to read yet.
- `Feedback.URL` uses the old app's feedback server, a different Convex deployment from the one the app syncs with. This matches the old app.
- Left out on purpose: tour, rollback to an older version, debug overlay, listener provider keys, YouTube preview, extra cover styles.

## Needs the owner

Real signing key, Google sign-in, a real phone, the new certificate in `apps/web/public/.well-known/assetlinks.json`, merge, release, deploy.

## Build

```powershell
cd apps\luvlyrics-android
.\gradlew.bat :app:assembleDebug
```

Debug APK: `apps/luvlyrics-android/app/build/outputs/apk/debug/app-debug.apk`. It installs beside the current LuvLyrics as
`com.peterish8.luvlyrics.next`. To look at motion, `:app:assembleRelease -Pquick` is release speed without the slow shrinking.
