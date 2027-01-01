# Handoff: LuvLyrics for Android in Kotlin, from the cloud to the owner's PC

30 December 2026. This is the one handoff for the whole day. It replaces `HANDOFF-2026-12-30-cloud.md` for the state of the work; sections 4, 8, 11 and 12 of that file (decisions, facts, answers, rules) still hold.
All paths start at the repository root. K = `apps/luvlyrics-android`, P = `.planning/luvlyrics-android`, U = `K/app/src/main/java/com/peterish8/luvlyrics`.
Branch `feat/luvlyrics-android`, draft pull request 185. The last commit that changes the app is **`e780354e`**; after it come only notes and one line in a GitHub check. Everything from the cloud is on the branch. No half-done work was left out and there are no patches to apply.

## 1. In short

- Every one of the 211 actions of the old app is either written (200) or left out with a reason (11, section 6).
- At `e780354e` the unit tests, lint and the full shrunk release build pass on the cloud computer. Section 3 says what else was seen and where.
- It has **never run on a real phone**. Speed there is not known. Google sign-in, a second device, TalkBack by ear, calls and Bluetooth are untried.
- Not finished: 11 open defects and 26 small accessibility lines (`P/DEFECTS.md`), the three check cycles, the film with real music, and everything that replaces the old app.

## 2. Start on Windows, in PowerShell

Needs: Git, JDK 17, Android SDK with platform 36, Node 20 or newer. For films also Python 3 and ffmpeg 7. The `.sh` scripts need bash (Git Bash comes with Git).

```powershell
cd <your allegra folder>
git status                                  # commit or stash your own work first
git fetch origin
git switch feat/luvlyrics-android
git pull --ff-only
cd apps\luvlyrics-android
# once, if Gradle does not find the SDK (the file is ignored by git):
"sdk.dir=" + ($env:LOCALAPPDATA -replace '\\','/') + "/Android/Sdk" | Set-Content local.properties -Encoding ascii
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:assembleRelease          # real catalogue, signed with this PC's debug key, installs beside the old app
adb install -r app\build\outputs\apk\release\app-release.apk
```

`INSTALL_FAILED_UPDATE_INCOMPATIBLE` means a copy signed on another computer is on the phone (for example the test APK from the cloud). Uninstall "LuvLyrics Next" and install again. The old LuvLyrics is not touched.

With invented songs, on an emulator:

```powershell
node tools\mock-api.mjs                     # its own window, port 9099
.\gradlew.bat :app:assembleRelease -Pquick "-PapiUrl=http://10.0.2.2:9099"
adb install -r app\build\outputs\apk\release\app-release.apk
```

A real phone on a cable reaches the same server with `adb reverse tcp:9099 tcp:9099` and `"-PapiUrl=http://127.0.0.1:9099"`. `-Pquick` builds in a third of the time and is not the one to hand out.
None of these commands were run on Windows today. The Gradle ones are the same that ran on Linux. If a test only fails on Windows, look first at line ends, fonts and paths.

## 3. What was seen, on what, at which commit

| What | Commit | Where | Result |
|---|---|---|---|
| Unit tests, all | `e780354e` | cloud computer | pass |
| Lint and the full shrunk release build (4.9 MB, real server address) | `e780354e` | cloud computer | pass |
| Typecheck, lint and tests of website and API; Windows app; old app's checks; CodeQL | `e780354e` | GitHub | pass |
| "LuvLyrics for Android (Kotlin)" | `e780354e` | GitHub run 52770806966 | **not finished**: the download of the tests' Android hung for over 20 minutes (section 8). The commit after it sets a time limit; its result stands on the pull request |
| Walk through 22 chapters with invented songs | `69df345`, `6437585` | GitHub emulator | 21 pass. `wheel` failed because the walk itself closed the player; mended in `9b761f7`, not run again |
| Every button pressed once: 527 controls in 9 groups | `53aaf79` | GitHub emulator, run 52749680421 | 7 groups pass. `parts` and `parts2` ended as failed; the reason was not read. `5d3635a` changed the browser step afterwards; not run again |
| Rough: killed, turned, back in the middle, offline, large text, no animations | `6437585` | GitHub emulator, run 52761330112 | 47 of 48 fine, one is defect 3 |
| 3 x 2000 random touches (seeds 11, 22, 33) | `6437585` | same run | no crash |
| Real catalogue as a guest | `53aaf79` | GitHub emulator, run 52749652978 | songs were found, played and showed real lyrics; Android reported playing with the position moving |
| Names, headings, touch areas, cut words on 54 pages; contrast on white, yellow, lime | `e780354e` | unit tests | pass, except 26 known lines |

**Real catalogue.** The cloud computer was not allowed to reach `allegravibe.vercel.app`, so real songs were only seen on GitHub's emulator, as a guest. No listener account was used. The film (about 144 s, about 8 pictures a second) and the pictures are artifacts
`film` and `walk-live` of https://github.com/peterish8/allegra/actions/runs/52749652978 and **expire on 31 December at 18:08 Indian time**. They show real covers, so never put them in git. That film does not press every button.

**Speed.** GitHub's emulator only, Android 14, 720 x 1600, no graphics chip, quick build `1046da1`. These are not phone numbers.

| | Median | p95 | Worst | n |
|---|---|---|---|---|
| Cold start, first picture | 593 ms | 693 ms | 1078 ms | 30 |
| Cold start, fully drawn | 1019 ms | 1241 ms | 1426 ms | 30 |
| Back from home | 162 ms | 201 ms | 201 ms | 10 |
| Opening the player, first / later (frame time) | 304 / 122 ms | 467 / 160 ms | 467 / 185 ms | 5 / 87 |
| Touch to sound, strong line / 256 / 128 / 64 kbps | 877 / 1087 / 1892 / 2734 ms | | | 5 each |
| Letter to matching answer | 946 ms | 1750 ms | 1750 ms | 15 |

30 s without a network while playing: the song went on. Late answers never replaced newer ones. The full shrunk build starts about 60 ms sooner than the quick one and is a third of the size (run 52750675915).
"Under a second for 95 of 100 starts" is **not proven**. Songs of the invented server are 256 kbps, so the slower lines start and then wait. `f533e6f` moved start-up reading off the main thread; before and after were not compared.

**The three check cycles (plan, Stage 8): none is finished.** First: tests, lint, builds and walks are done; going through every ledger row and all 28 decisions with proof is not. Second: most of it was run by the rough check; locking the screen, cancelling the voice half-way and the bad networks on the newest build are not. Third: only rehearsed in unit tests with invented databases (1,200 songs, import stopped at 8 tables, started over whole). Do them again on one commit and write each in `P/EVIDENCE.md`.

## 4. What was done today, by area

About 130 commits, `53f8c7f` to `e780354e`. `git log --oneline 2f917e0..e780354e` tells the whole story.

**Stream, menu, light, side bar** (last `0a0bca1`). One light for the whole app that comes from the song (`U/ui/Light.kt`) and covers that fly to the mini player (`U/ui/Flight.kt`). Titles fade or roll instead of cutting. Messages carry a cover and open what they name. Updates hang from the app's mark. The side bar shows this week's listening. Stream has moods that know the hour, a World Cup to go on with, a first-visit page and an end. Waiting pages show where things will lie. Pulling down brings the light along.
Not seen: Android's real back gesture, the very first second of a start, the burning edge on phones below Android 13.

**Library, search, downloads, Allegra** (last `f906b24`). Undo puts things back exactly. Search finds your own artists, albums and playlists, works offline and lights the typed letters; one touch likes or adds with Undo. Shelves follow the finger. Downloads pause and go on. Missing covers are found in the background. Sheets grow under the finger; the song menu knows its song. Covers can be picked, songs added from a grid, rows carried. Allegra listens while held and shows the next best.
Touches, old app / this one: find a known song 2 / 3 (2 by holding the Search tab), like 2 / 1, queue 2 / 2, play a playlist 4 / 3. `search.summon()` would bring the keyboard up on opening if the third touch is unwanted.
Not seen: a real microphone, real music files, a real half-finished download.

**Player, lyrics, queue, wheel** (last `57b8d99`; this part is written from the commits, its author left no report). Sound that stalls is loaded again and comes back with the network (`9f75dd7`). The time swells under the finger and shows the words sung there; it can be moved from the mini player's edge. A loved song lights the room. The first drawing happens before the player opens (`8597bfc`). Moving covers rest on battery or data saver. The wheel throws and speeds up. Queue rows step aside. Lyrics have their own light, count breaks out, can be shared as a picture, found under a corrected name, timed by hand and read in Latin letters. Sleep timer darkens the room. Sideways and tablet pages.
Not seen: sound heard by a person, headphones, a call coming in, Latin letters below Android 10 (they are left out there on purpose).

**Social, stats, Luvs** (last `fc7f750`). World Cup from your own songs without an account. Blend as two lights with a story. LuvLink shows everyone round the song and leaves at once without a network. Echo rooms show who listens. The devices sheet shows the song it would move. Stats say one true sentence, with cards and a picture to send. Luvs melt into each other and work from downloads.
Not seen: a second person or device, a signed-in account, a live LuvLink or Echo room, how two sounds overlap in Luvs. Songs without a YouTube Music id cannot play in the Echo Music app; no route of our API gives that id.

**Settings, start, widget, links, moving in** (last `51f8cdc`). A broken page offers Try again while the music plays on. Settings can be searched and show what they change. Share sheet and scanner. Widget in five sizes that starts music with the app closed. Links open the player on its words, queue or timer (`luvnext://` in the test app). A closed app comes back where it was; open sheets do not. The old app's library, queue, choices and cache size come along, and an import stopped anywhere starts over whole. Installed over the old app it keeps icon and widgets. Harmful import files are refused. Import, ListenBrainz, updates and about pages.
Not seen: import of a real old library, updates from a real release, the widget on a real home screen.

**Checks and tools** (last `e780354e`; also written from commits and notes, its author was stopped in the middle). The booth, films, walks, crawl, rough and speed checks of section 7, and `EasyTest`, `EasyBrightTest`, `StartTest`.

**Outside the app**, already on this branch: the API's stream route takes an optional `?quality=64|128|160|320` (`apps/api`, `docs/api-contract.md`); the website uses it and remembers searches; the Windows app remembers its window and is version 0.5.0. **Nothing in `convex/` changed.**

## 5. What is left, in this order

1. **Install it on a phone** and use it for ten minutes. Nothing else tells as much. Write what stutters or confuses in `P/DEFECTS.md`.
2. **The 11 defects** in `P/DEFECTS.md`, from the top: first start stuck on "You're offline" (`U/data/Discover.kt:62`), then Back from Library search, then Back from lyrics Edit.
3. **The 26 accessibility lines** in the same file. The sign-in text at 200 % and the menu read out behind the player matter most. Then one journey with TalkBack only.
4. **Rows only partly served.** STR-13: artist releases have no Albums or Singles filter, because `getArtist` in `apps/api/src/catalog/catalog.ts` joins both lists; it needs a small API change first. NAT-21: everything but the video preview.
5. **Run again on the newest code:** walk (for `wheel`), every button (for `parts`, `parts2`), rough.
6. **Speed on a phone:** 30 cold starts, scrolling, opening the player, touch to sound; `f533e6f` before and after.
7. **The three check cycles**, each on one commit, written in `P/EVIDENCE.md`.
8. **Photos of every page and the film with real music**, every button pressed (section 8).
9. **Signed test app, then, only on the owner's word, the update of the real one** (section 9).
10. Cleanup, pull request text, Convex tests (plan, Stage 9).

## 6. Left out on purpose

LCH-02 no separate start step that can fail. LCH-11 old native menu, replaced. LCH-18 Android refuses an older version over a newer one. LCH-20 info tour. LCH-26 and SRCH-19 debug displays. LIB-30 a hidden double tap that turns a cover over; a playlist opens as a hand of covers. PLY-39 YouTube video. SOC-16 LuvLink has no approval on the server. NAT-14 diagnostic links. NAT-18 listener's own keys, no secrets in the app.

## 7. The tools

From `apps/luvlyrics-android`. "bash" means Git Bash on Windows. All of them were only run on Linux.

| Tool | For | Command | Shell |
|---|---|---|---|
| Invented server | songs, tones, bad networks | `node tools/mock-api.mjs`, then `curl "localhost:9099/__net?kbps=256&rtt=350"`, `?offline=1`, `?offline=0` | any (`curl.exe` in PowerShell) |
| Booth | pictures of any state, no emulator | `tools/booth.sh /tmp/a "shot:stream;tap:Search;shot:search;list:"`; `BOOTH_TEXT=2` for large text | bash |
| Booth without bash | the same | `$env:BOOTH="shot:stream;tap:Search;shot:search"; $env:BOOTH_OUT="C:/temp/booth"; .\gradlew.bat :app:testDebugUnitTest --tests "*Booth" "-PapiUrl=http://127.0.0.1:9099"; Remove-Item Env:BOOTH` | PowerShell |
| Reel | smooth 60 picture film, drawn one by one | `tools/reel.sh /tmp/films open player words`; `BOOTH_EVERY=2` halves the work. A minute of film takes about six | bash, ffmpeg |
| Drive | touch and photograph the emulator | in `tools/emulator`: `python drive.py open: wait:1 "tap:Search" shot:search crash:` | any |
| Walks | film chapters on an emulator | in `tools/emulator`: `python walks.py --names`, `python walks.py open`, `python cut.py open.mp4 open` | any, ffmpeg |
| Crawl | press every button once | in `tools/emulator`: `python crawl.py home` | any |
| Eye | lets the scripts see at once instead of waiting | `tools/emulator/eye/build.sh build/eye.apk`, install, `adb shell am instrument -w walk.eye/.Eye` | bash |
| Bench | numbers | `tools/bench.sh app.apk build/eye.apk launch frames sound offline search` | bash |
| Rough | killed, turned, hammered | in `tools/emulator`: `python rough.py` | any |
| Cold starts of two apps in turn | old against new | `.\tools\launch-bench.ps1 -Serial emulator-5554 -Apps "com.lyricflow.app/.MainActivity","com.peterish8.luvlyrics.next/com.peterish8.luvlyrics.MainActivity" -Runs 10` | PowerShell |

Set `ANDROID_SERIAL` when more than one device is connected. `K/tools/emulator/README.md` says more.
Without an emulator, a label on pull request 185 starts the same on GitHub: `walk`, `walk-live`, `walk-press`, `walk-try`, `bench`, `bench-full`, `bench-rough`. A label only starts something when it is put on, so take it off and put it on again. Results are artifacts of the run.

## 8. Checks on GitHub that failed, and why

| Runs | Cause | State |
|---|---|---|
| 52745978564, 52760920882, 52762367440 (stopped after about 35 s) | The step "Android for the unit tests" downloads Robolectric's Android. Maven answered with a redirect that `curl` did not follow, so the checksum did not match | mended in `d7c94d2` |
| 52766398188, 52769050316 (2 of 311 tests) | `StartTest` tripped over a WorkManager another test had woken. `EasyBrightTest` measured a hair's breadth less contrast on GitHub's computer | mended in `992afe0` and `e780354e`; passes on the cloud computer. Whether GitHub agrees shows on the newest run |
| 52770806966 (`e780354e`) | The same download went quiet and `curl` waited for ever | the workflow now gives up a quiet line after 20 s and tries again |
| CodeQL, cross-site scripting in `tools/mock-api.mjs` | The invented server repeated its input without saying it was data | mended in `be27c0d`, `2d566f7`; CodeQL passes since |
| Test process ends with "Class not found: java/nio/IntBuffer", exit 134 | The drawing library in the test process | `5a5fff3`, then 18 runs in a row passed. Run again if it shows up |

Clean pictures and films from today (invented songs) are not in git; the owner has them in the project's files as `luvlyrics-android`: a sheet of every page, 98 single pages, a film of the whole app (10.5 minutes, 20 chapters) and the test APK. The film was made about two hours before the last commits, so it still shows some of the defects in `P/DEFECTS.md`.
What the owner asked for and does not have yet: **a film that presses every button with real music**. To make it: a phone or an emulator with a graphics chip, the real-catalogue build, the chapters `live-home live-search` of `walks.py` or a new one, recorded as a guest. Never in git, because of the covers.

## 9. Test app, then the real update

**Side by side, ready now.** `assembleRelease` makes "LuvLyrics Next", package `com.peterish8.luvlyrics.next`, signed with the PC's debug key, beside the old app. It uses the real API (`allegravibe.vercel.app`) and the same Convex deployment as the old app (`neighborly-ocelot-786`), so a signed-in account is a **real** one. What it does there is real.
For a test key of its own: `keytool -genkeypair -v -keystore luv-test.jks -alias luvtest -keyalg RSA -keysize 4096 -validity 9125`, kept outside the repository, and a signing entry read from Gradle properties in `K/app/build.gradle.kts:40`. Today that line always takes the debug key.

- Google sign-in returns to `http://127.0.0.1:<port>/allegra-auth`, which `convex/authRedirect.ts` already allows. By reading, it should work in the side-by-side app. Nobody tried it.
- Spotify sign-in returns only to `lyricflow://open/import` (`apps/api/src/routes/spotify.ts`), so it cannot finish in the side-by-side app. It should in the in-place one.
- No change to the Convex schema or data is needed. The app works with today's API; the quality choice starts to count once the website and API of this branch are deployed.

**In place of the old app, only when the owner says merge.** Nothing of this was done.

1. Merging this branch to `main` by itself gives phone listeners nothing. It **does** deploy the website and API on Vercel, and `desktop.yml` publishes Allegra for Windows 0.5.0. Say so before merging.
2. Build with `-PappId=com.lyricflow.app` and `-PappVersionCode=` at least `1065000` (see `apps/mobile/rollback-version-code.json`), and a real `versionName` in place of `2.0.0-dev` (`K/app/build.gradle.kts:23`).
3. Sign with the owner's real key: the four `ANDROID_RELEASE_*` secrets, in a release workflow that does not exist yet. The certificate has to match the installed app and `apps/web/public/.well-known/assetlinks.json`, or Android refuses the update.
4. Listeners' phones look at the release `apk-latest`, file `LuvLyrics.apk`. The first Kotlin build goes there. From then on the new app reads the release `luvlyrics-android-latest` with `luvlyrics.apk` and `luvlyrics.json`; no workflow makes that yet. `mobile-apk.yml` has to stop publishing the old app, or it would overwrite the new one.
5. At its first start the new app brings the old library along (`U/data/OldApp.kt`: `lyricflow.db`, choices, queue, downloaded files). Sign-in does not come along, so listeners sign in once more.
6. Rehearse first on the owner's phone or a spare one: old app with a real library, a backup from its settings, update over it, count songs, likes and playlists. Android does not allow going back to an older version without uninstalling.

## 10. Limits still in force, in the owner's words

"Do not merge, release, deploy, force-push, use my real signing key, change the old app, touch real listener data or use anything paid without my yes. Never claim something passed unless you saw it pass. Anything that needs my phone, sign-in or key is 'needs owner'."

- Work only on `feat/luvlyrics-android`. Small commits, `feat(android): …`, pushed after each finished piece. No tool names, co-author or "generated by" lines anywhere.
- The repository is public: no keys, private data, folder names from a home folder, films or APKs. No pictures of real covers.
- Look: true black, greys without blue, colour only from the song, pages grow out of what was touched. `P/DESIGN.md` has all of it. Easy and accessible counts as much as beautiful.
- Do not ask between stages; pick the sensible answer and say which.
- Merge only when the owner says so after trying the test app.

## 11. Needs the owner

A phone. Google sign-in. A second person for LuvLink, Blend and Echo. The real signing key and the certificate file. Listening with TalkBack, Bluetooth and during a call. The words "merge", "release" and "deploy".

## Update, 31 December 2026

The newest state, the tablet layout and the order of what is left are in `HANDOFF-2026-12-31-tablet-and-fixes.md`. Its starter prompt is `STARTER-PROMPT-tablet-and-fixes.md`. This file still holds for the tools, the steps to replace the old app and the limits.
