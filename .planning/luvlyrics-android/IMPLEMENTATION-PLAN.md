# Plan: finish the Kotlin LuvLyrics

Written 2026-12-30 for the agent that continues. Work from top to bottom. Tick a box only when you have seen it, and write the proof in `EVIDENCE.md`.
Style and rules of feel: `DESIGN.md`. Which file does what: `CODEMAP.md`. Every action of the old app: `FEATURE-LEDGER.md`. The owner's 28 answers: `brief/02-DECISIONS.md`.

## How each piece of work goes

1. Pick one listener journey. Read its row in the ledger and its files in the code map.
2. Say in one sentence what should happen: "When I touch X, Y becomes Z, and I can …".
3. Look at the matching reference and the matching page in `apps/mobile`. Read the skills listed in `skills/README.md`.
4. Bug: write a test that fails first. Logic: write a small test. Then the change.
5. Build, open it on an emulator, take a picture, look at it. Then check it a second and a third time as described under "Check three times".
6. Commit that one thing, push, look at the GitHub checks.

## Stage 1: set up and see it running

- [ ] Branch `feat/luvlyrics-android`, up to date. JDK 17 and Android SDK 36.
- [ ] `./gradlew :app:testDebugUnitTest :app:lintDebug` passes before you change anything. It passed on 2026-12-30.
- [ ] An emulator is running (see "Emulator" in the handoff). If the machine has no KVM, do Stage 1b first.
- [ ] `tools/emulator/README.md` followed until `drive.py` has taken a picture of Stream.
- [ ] Every picture in `now/` compared with your own.

**1b, only without a local emulator.** GitHub's runners have one: the job "Launch on an emulator" in `.github/workflows/luvlyrics-android.yml`.
Add a second, hand-started workflow (`workflow_dispatch`, read-only permissions, actions pinned by commit as in that file) that builds with
`-Pquick -PapiUrl=http://10.0.2.2:9099`, starts `tools/mock-api.mjs`, runs chosen chapters at 1080 × 2400 and uploads the films and pictures.
A new workflow file can only be started by hand once it is on `main`, so until then add the job to the existing file and let it run only when asked, for example by a pull request label.
Software-drawn emulators are slow: use them for how things look and work, never for smoothness or speed.

## Stage 2: look at every page in the new style

The new look was applied on 2026-12-30 and most pages were looked at once. Known to be left:

- [ ] **Words behind the bottom menu.** Large text such as "Put on a record" shows through behind the menu labels (`now/8-stream-newest.jpg`, first picture). Strengthen the fade in `ui/Bar.kt:56` under the labels only.
- [ ] **Corners from before the change**: `BlendPages.kt:66`, `EchoPage.kt:120,131`, `LuvLinkPage.kt:66`, `LuvsPage.kt:260`, `PlayerSheet.kt:266,339`, `ScanPage.kt:93,100`, `SettingsRoom.kt:144`, `ShareSheet.kt:59`, `UpNext.kt:80,82`, `WorldCupPage.kt:127`. Use `Bend` and `rim`, or keep one on purpose where a corner sits inside another.
- [ ] Not looked at since the last change: lit pages with their bigger titles, stats without the 0-minute line, artist and album pages, records room, Luvs, share, scan, import, updates, about, version picker, playlist tools, lyrics editor, voice, side bar.
- [ ] Wheel: up for the queue, down for the words, left and right to skip, and how the wheel leaves when each opens.
- [ ] "Popular now" shows the same songs in the carousel and in the rows under it. Give the rows the songs the carousel does not have in front, or drop them.
- [ ] Settings says "Listens in English and mixed". Write it so a person understands it.
- [ ] A long title runs into the buttons in the lyrics view ("Dil Ka Darwaz"). Fade it out or let it move slowly once.
- [ ] Bright covers: white, yellow and lime behind title, buttons, wheel and mini player. Measure contrast.

## Stage 3: check every component

For each one: rest, pressed, disabled, loading, empty, error, offline, long title, Tamil title, 200 % text, TalkBack, less motion, bright cover, black cover.

| Component | Files | Watch for |
|---|---|---|
| Bottom menu and More | `Bar.kt` | Old places kept; second tap scrolls up; More turns into a close button |
| Stream header, filters | `Pages.kt`, `Recent.kt` | Songs / Playlists by tap and by swipe |
| Jump back in | `Recent.kt` | Two columns, one with large text |
| Mosaic, burning card | `Ember.kt` | Android 12 and older; stops when off screen |
| Carousel | `CoverFlow.kt`, `Fan.kt` | Flick speed, ends, a vertical scroll that starts on it, spoken "Next cover" |
| Rows, cards, song menu | `Rows.kt`, `Sheets.kt` | Hold never plays; removed row can come back |
| Search field, results | `SearchPage.kt`, `search/` | Field stays the same field; exact backspace; late answers never move a touched row |
| Library grid and list | `LibraryPage.kt` | Swipe between shelves (ledger LIB-03 still says it is missing) |
| Hand of covers, page head | `Hand.kt`, `Hero.kt` | One song, two songs, no cover |
| Button strip | `Look.kt` `Strip`, `Pages.kt` | Narrow phones, large text |
| Mini player | `PlayerSheet.kt` | Swipe up, swipe sideways, add |
| Now Playing | `PlayerSheet.kt`, `Stage.kt` | Cover, card, moving cover, sideways, tablet |
| Lyrics | `Words.kt`, `Flow.kt` | Word timing, no lyrics, full screen, Tamil and Hindi |
| Up next | `UpNext.kt`, `Drag.kt` | Long drags with scrolling, undo |
| Click wheel | `Wheel.kt` | Slow and fast turns, letting go outside, spoken actions |
| Records room | `RecordsPage.kt`, `Rack.kt` | Plain play button works; fewer than 14 covers |
| Stats | `StatsPages.kt`, `Figures.kt` | No listening yet, very large numbers |
| Side bar | `SideBar.kt` | Half-way swipe back, TalkBack stays inside |
| Settings | `SettingsRoom.kt`, `SettingsPages.kt` | Search finds the real control |
| Messages | `Toast.kt` | Swipe away, several at once, spoken |
| Luvs, World Cup, Blend, LuvLink, Echo, Devices | their pages | Signed out, network lost, no double sound |
| Voice "Allegra" | `VoiceSheet.kt`, `voice/` | Five languages, cancel, no permission |
| Widget, notification, shortcuts | `widget/`, `play/` | Start from the background (never tried) |

## Stage 4: accessibility and ease

- [ ] The 13 points of `DESIGN.md`, page by page, in a table in `EVIDENCE.md`.
- [ ] A full journey with TalkBack only: find a song, play it, open lyrics, add it to a playlist, undo.
- [ ] A full journey with a keyboard only.
- [ ] 200 % text, 360 dp wide phone, sideways, tablet, split screen.
- [ ] Right thumb, then left thumb: which main actions need a stretch? Fix the common ones.
- [ ] Count the touches for: play the last song, play a playlist, find a known song, like it, queue it. The old app's count is the limit.
- [ ] Automated Compose checks for missing names and small touch areas on the main pages.

## Stage 5: make it better

The owner asked for improvement and a creative app, so this is part of the job. Finish Stages 2 to 4 first. Take these in order. For each one, film it before and after.
Drop an idea if it makes a common task slower.

1. **One light through the app.** When the song changes, the light on the page, the chosen filter and the mini player change together, as one breath.
2. **Better answers to a touch.** Liking a song sends a short light from the heart to the mini player. Adding to a playlist: the cover flies to where it went, and the message shows that playlist's cover.
3. **Features that know each other.** A song page knows your Luvs, stats and playlists: "You played this 12 times", "In night drive". A mood knows the hour. The records room starts with what you played last.
4. **Empty pages with something to do.** An empty Library offers the first three songs worth keeping, not a sentence.
5. **Waiting that looks like the result.** The page appears with its cover and title at once, and rows arrive in place, without grey blocks.
6. **Lyrics as a picture.** Share a line of lyrics on the song's light, as a still picture.
7. **A calm night.** With a sleep timer on, the room light goes down with the music.
8. **Stats that say something.** One sentence of the week, made only from real numbers.

Ask before anything that costs money, sends data to a new service, changes the bottom menu or the Now Playing layout.

## Stage 6: what is unfinished

33 ledger rows say "partly written" and 12 "left out", each with its reason in `FEATURE-LEDGER.md`. Finish these, because a listener would notice:

| Rows | What is missing |
|---|---|
| PLY-41, PLY-04 | Resume after the network returns, details when a song fails |
| LCH-03 | One broken page should offer "Try again" instead of closing the app |
| LCH-06 | Second tap on Library returns to Playlists |
| PLY-08 | Seek from the mini player |
| PLY-11, 19, 20 | Lyrics sources by holding, editing title and artist before a lyrics search, rest of the lyrics editor |
| PLY-28, 38, LIB-11 | Change a song's cover, LuvLink from the player |
| SRCH-12, 13, 14 | Own artists and albums in results, hold to talk, a card with the voice result |
| DL-01, 10, 12 | Pause a download, "Download all" in the Luvs vault, missing covers in the background |
| STR-11, 13, 19 | Refresh a mix, album or single filter, continue a World Cup |
| LIB-16, 18, 46 | Sort in "Saved in", grid when adding songs, swipeable insights |
| NAT-11, 13, 17, 19, 21 | Links that open a player sheet, invites that survive a closed app, remaining settings |
| SOC-18 | Echo room sends our song id, so other Echo apps cannot play it |

LIB-03 (swipe between shelves), LCH-23 (swipe a message away) and LCH-24 were written after their rows. Check them and correct the ledger.
Leave the 12 "left out" rows alone unless the owner asks.

## Stage 7: speed and bad networks

| Measure | Goal | How |
|---|---|---|
| Cold start to usable | under 1 s for 95 of 100, better under 500 ms | `tools/launch-bench.ps1` (needs PowerShell) or `am start -W`; 30 runs |
| Coming back | under 500 ms | same |
| Known search, and backspace | under 100 ms | trace |
| New search at 256 kbps | under 1.5 s | mock server `/__net` |
| Touch to sound | 0.5 s strong, 1 s usual, 2 s at 256, 4 s at 128 kbps | mock server |
| Scrolling, opening the player | no frame over 32 ms | `dumpsys gfxinfo … framestats` |

- [ ] The first opening of the player after a cold start has one frame of 69 to 108 ms. Find it.
- [ ] Moving covers rest while the phone saves battery or data (`data/Settings.kt` `canvas`, `play/Link.kt`). Today only the setting turns them off.
- [ ] Networks: 50 M, 5 M, 750 k, 256 k, 128 k, 64 kbps, 30 s offline and back. The mock server shapes speed and delay, not real packet loss.
- [ ] Ani, Anir, Aniru, Anirud, Anirudh, Anirudhh, then backspace, with late answers (`hold=`).
- [ ] Android closes the app while playing, paused, searching, downloading. Nothing is lost.
- [ ] Old data: only an export file and invented databases (`data/`, `OldAppTest`). The real app's files need the signing key.
- [ ] The full release build with shrinking, not only `-Pquick`.

Emulator numbers are emulator numbers. Say so every time.

## Stage 8: check three times

Do the whole of 1, fix what it finds, then the whole of 2, and so on. After each fix, check it again **and** the neighbours it touches.

**First cycle, does it do the job?** All unit tests, lint, both builds, every ledger row by hand or by a chapter, all 28 decisions with proof, root `npm run typecheck`, `npm run lint`, `npm test`, `cargo test` in `apps/desktop`.

**Second cycle, can it be broken?** Fresh install. Touch A, B, A fast. Pause while loading. Turn back in the middle of every opening. Turn the phone. Cancel voice half-way. Lose the network. Lock the screen. The bad networks above. Every movement with less motion on. Large text again.

**Third cycle, can it replace the old app?** Rehearse with a throwaway key and invented data: install, import, stop it at each step, import again, count songs, likes, order and playlists. Then compare every page once more with the references. The real key, a real phone, Bluetooth, calls and Google sign-in are for the owner: write "needs owner", never "passed".

Write each cycle in `EVIDENCE.md`: date, commit, device, what was done, what was seen, result.

## Stage 9: film, clean, hand over

- [ ] Film the whole app: `chapters.sh c1 c5 c2 c3 c4 c7`, then `cut.py`. Earlier films show the old colours. Calm captions, one thing at a time. Look at one frame per second before showing it. Films stay out of git; upload them where the owner can open them and say where.
- [ ] Remove what is unused. Add the Kotlin gates (`./gradlew :app:testDebugUnitTest :app:lintDebug`) to the owner's cleanup skill if it is in the repo.
- [ ] Update `CODEMAP.md`, `NEXT.md`, `EVIDENCE.md` and the ledger.
- [ ] Pull request 185: what changed, where the test build is (artifact `luvlyrics-android-builds`), what the owner must try on a phone.
- [ ] Then Convex tests: read `convex/_generated/ai/guidelines.md` first, tests before changes, no deploy.
