# What was measured, and where

Emulator results are not phone results. "Needs owner" means it was not done here. Nothing below was run on a phone.
Device: AVD Luv_Room, Android 15 (API 35), 1080 × 2400, on the build computer. Songs are invented and come from `tools/mock-api.mjs`.

| Outcome and question | Revision and device | What was done | Expected | Observed | Runs | Result | Evidence | Next |
|---|---|---|---|---|---|---|---|---|
| Rules behind queue, search, restore, import, sync, player shapes, swipes, records | 2a203bd5, computer | `:app:testDebugUnitTest` | no failures | no failures | 1 | Pass | GitHub check of the pull request | run again after each change |
| Player opens smoothly (Q12) | 8d77081b, emulator | cold start, wait 5 s, swipe the mini player up, frame times | no frame over 32 ms | first opening: one frame of 69 to 108 ms (before the fix also 66 to 82 ms of drawing); later openings none | 2 first, 2 later | Partly | `dumpsys gfxinfo framestats` | measure on a phone (needs owner) |
| Records room | 2a203bd5, emulator | open the shelf, flick, take one out, drag the arm onto the record | the song starts where the needle lands | it does; back returns the sleeve to the shelf | 2 | Pass | tour recording | |
| Messages | 2a203bd5, emulator | pull Stream down twice | ring, then a tick, then it leaves | as expected | 1 | Pass | tour recording | |
| New look, wheel, carousel, fan (rules) | 91f1af6c, computer | `:app:testDebugUnitTest :app:lintDebug` | no failures | 167 tests, 0 failed; lint without errors | 1 | Pass | local run | GitHub run after the push |
| New look on the main pages | 91f1af6c, emulator | opened Stream, song menu, message, Settings, player, lyrics, queue, wheel, sideways | clean, no line behind the wheel | as expected; large words show behind the bottom menu | 1 | Partly | `now/7` to `now/10` | plan, Stage 2 |
| Emulator scripts | with this commit, emulator | `drive.py`, `sheet.sh`, `tour.py` with two steps, `cut.py` | picture, film with caption | as expected | 1 | Pass | local run | the chapters themselves were not recorded again |

## 30 December, from the cloud

"GitHub emulator" is Android 14 (720 x 1600) without a graphics chip, with invented songs unless it says otherwise. Runs are at `https://github.com/peterish8/allegra/actions/runs/<number>`; their files go after some days, the log stays longer.

| Outcome and question | Revision and device | What was done | Expected | Observed | Runs | Result | Evidence | Next |
|---|---|---|---|---|---|---|---|---|
| Rules, pages, start, restore, import, accessibility | e780354e, cloud computer | `:app:testDebugUnitTest` | no failures | no failures, 26 known accessibility lines allowed | 1 | Pass | local run | mend the 26 (`DEFECTS.md`) |
| Lint and the app to hand out | e780354e, cloud computer | `:app:lintDebug :app:assembleRelease`, real server address | builds | builds, 4.9 MB | 1 | Pass | local run | install on a phone (needs owner) |
| The same on GitHub | e780354e | workflow "LuvLyrics for Android (Kotlin)" | pass | the download of the tests' Android hung, nothing was tested | 1 | Not proven | run 52770806966 | see the newest run on the pull request |
| Every chapter of the app | 69df345, 6437585, GitHub emulator | label `walk`, 22 chapters | no step without its target | 21 as expected; in `wheel` the walk closed the player itself | 1 | Partly | run of 6437585 | again, `wheel` was mended in 9b761f7 |
| Every button does something | 53aaf79, GitHub emulator | label `walk-press`, 527 controls | no crash, no dead button | 7 of 9 groups ended well; `parts` and `parts2` ended as failed, reason not read | 1 | Partly | run 52749680421 | again on newest code |
| Can it be broken | 6437585, GitHub emulator | label `bench-rough`: killed while playing, paused, searching, downloading; turned on 16 pages; back in the middle; offline; 200 % text; no animations | nothing lost | 47 of 48; Back 60 ms into opening Search ends on "Back to these" | 1 | Partly | run 52761330112 | defect 3 |
| Random touches | 6437585, GitHub emulator | 3 x 2000 events, seeds 11, 22, 33 | no crash | no crash | 3 | Pass | same run | |
| Real catalogue as a guest | 53aaf79, GitHub emulator | label `walk-live` | real songs sound | songs found, position moves, real lyrics | 1 | Pass | run 52749652978, files until 31 Dec 12:38 UTC | film with every button |
| Cold start (Q: under 1 s for 95 %) | 1046da1 quick, GitHub emulator | 30 cold starts | p95 under 1000 ms | first picture 593 median, 693 p95, 1078 worst; fully drawn 1019, 1241, 1426 | 30 | Not proven | label `bench` | on a phone (needs owner) |
| Opening the player | 1046da1 quick, GitHub emulator | frame times | no frame over 32 ms | first 304 median (n 5), later 122 (n 87): this emulator is too slow to tell | 5 | Not proven | label `bench` | on a phone |
| Touch to sound | 1046da1 quick, GitHub emulator | 5 each at strong, 256, 128, 64 kbps | sound every time | 877, 1087, 1892, 2734 ms median; the 256 kbps test songs wait on slower lines | 20 | Partly | label `bench` | real files at 64 and 128 |
| 30 s without a network | 1046da1 quick, GitHub emulator | cut while playing | goes on | went on for the whole 30 s | 1 | Pass | label `bench` | |
| Late answers in search | 1046da1 quick, GitHub emulator | answers for ani, anir, anirud held back | newest wins | never replaced; 946 ms median, 1750 p95 | 15 | Pass | label `bench` | |
| Quick build against the shrunk one | c8caba6, GitHub emulator | two builds in turn on one machine | about the same | shrunk starts about 60 ms sooner, 4.9 against 14.6 MB | 4 turns | Pass | run 52750675915 | |
| Old library comes along | 9daa52d, cloud computer | unit tests with invented databases, 1,200 songs, stopped at 8 tables | nothing lost, nothing twice | as expected | 1 | Pass | `OldAppTest` | real library (needs owner) |

Check cycles: none of the three is finished. The handoff, section 3, says how far each one is.

## 31 December, on the PC

The emulator is Android on x86_64 with the PC's graphics card. Songs come from the live catalogue; the library holds invented ones.

| Outcome and question | What was done | Observed | Result |
|---|---|---|---|
| Pause and Play answer at once | `Pause` and `Play` touched 5 times each on a real song, until Android says so | Pause 77 to 160 ms, Play 75 to 281 ms | Pass on the emulator |
| Scan a cover: three made-up photos of a phone showing a player | Heat Waves, Blinding Lights, Hukum chosen from the photos | the right song on the last code; about 4 s, but the first scan after a start took more than 9 s | Pass on the emulator |
| Scan a cover: fancy lettering | photos of Rumours and Play | "ETWOOD MAC" and "AY" were read, nothing was found, and the page says so | Known limit |
| Scan a cover: nothing in it | an empty photo | says there were no words | Pass |
| Scan a cover: the camera button, real light, a real phone | | | Not tried |
| Cover likeness | 84 real covers against 6 photos | right ones .79 to .87; others below .61, except two nearly empty covers (.77) which also need their words | Pass, on the computer |
| Cards of a playlist | swiped both ways | the card lies in the middle (it lay at the edge before, `HandTest`) | Pass |
| Stream pulled down and touched on its way back | | goes back up, asks once (`PullTest`) | Pass |
| First song in Luvs | opened after a fresh start | within 5 s; before, about 25 s, because it waited for the slowest source | Pass on the emulator |
| Release build, shrunk | scanned two covers, played, opened stats and Luvs | as expected, no crash | Pass on the emulator, through arm translation |

With software graphics the emulator itself crashed four times on the scan page. With `-gpu host` it did not.

## Smoothness, 31 December, on the PC

The slowest single frame on the main thread at a change of tab, in ms. Shrunk build with all chips, straight after installing it, so Android had prepared nothing. Emulator on a fast PC: read these as before against after, not as a phone's numbers.

| Change of tab | Before (a473af61) | Pages kept, colours split | Sleeping pages keep their drawing |
|---|---|---|---|
| Search, first | 70 | 16 | 4 |
| Library, first | 26 | 9 | 4 |
| Stream, first back | 33 | 17 | 8 |
| More, first | 19 | 20 | 17 |
| Search, again | 26 | 13 | 3 |
| Library, again | 37 | 11 | 3 |
| Stream, again | 26 | 24 | 5 |
| More, again | 14 | 22 | 10 |

One run each, so a few ms either way mean nothing. For the last column the emulator had been restarted with less memory. Still not smooth there: scrolling Stream while a song plays had one frame of 34 ms, a swipe in Luvs one of 39 ms (22 before, so it did not get better). The lyrics were not measured. The numbers are from before friends and the swipes on rows were joined in.

Found causes:

- Every page read one shared object of edges that was made anew at each change of tab, song or player, so all of them were built again each time.
- One table held the colour of every cover, so each newly learned colour redrew every page that shows one.
- A tab's page was thrown away when it was left and built whole in one frame on return.
- The app had no speed profile of its own. It has one now (`app/src/main/baseline-prof.txt`). A phone uses it after its next night on the charger.

Not tried: a real phone.

## Friends, 31 December

132 database tests and 5 more pass, among them that strangers, former friends and blocked people see nothing. The phone's part is tested with an invented server. Not tried: the real server (it has no friends functions yet), two phones, Bluetooth, TalkBack, large text.

## Taking a song out of a playlist, 31 December

The three dots of a row forgot which playlist they were in whenever the list was in the listener's own order, so "Remove from this playlist" was not offered. Mended, and a row can be drawn aside: left puts it in the queue, right shows a Remove button that has to be touched (`SwipeTest`). On playlists, Liked songs, albums and mixes; albums and mixes have only the queue. Tried by hand on the emulator with the release build and live songs: left, right, Remove, Undo, the line in the three dots, and a scroll that starts on a row. No crash. Not on a phone.

## Small things that were missing, 31 December

Every list, page and menu was read with one question: what would a listener look for here and not find? Built: three dots on albums, mixes and Liked songs, and the same menu on a long press on an album, an artist or Liked songs; several songs at once; a queued song moved or taken out from its own menu ("Play next" used to add it a second time); the queue saved as a playlist; a song taken out of "recently played"; "Show again" on every hidden song; all downloads removed at once, or one by a swipe; a playlist copied or added to another one. Each removal has Undo. Tests: `SmallThingsTest`, `LibraryTest`. By hand on the emulator with the release build: selecting two songs, removing them, Undo, the menus of a playlist, of Liked songs, of a queued song and of "recently played". No crash. Not by hand: the menus of an album and an artist (the live server was switched off by its host at that moment: 402), removing downloads, hidden songs.

## What went wrong on the owner's phone, 31 December

The site was switched off by its host that day (every address answered 402: more data had left the server than the free plan allows in a month, and songs were nearly all of it). The app met that badly. What was wrong in the app, and what is there now:

| Seen | Why | Now |
|---|---|---|
| "No connection" with Wi-Fi and mobile data on | Every request without an answer was called offline, and a connection that Android had taken from a sleeping app was never read again | Only the phone's own network makes it offline (`data/Net`). It is read again when the app comes to the front, and a change from Wi-Fi to mobile data waits a second and a half |
| `{"code":"402"...}` as a message | The host's own answer was shown | `told` in `data/Api.kt`: our own sentence, or one that says what still works (`ToldTest`) |
| Each song blamed in turn | 402 was read as "this song is gone" | `Trouble.Away`: said once, the queue stays where it is (`MendTest`) |
| Search found nothing and said little | The full search was not asked for once the quick one had failed | Each question has a limit, is asked a second time by itself, and a failure has a page with "Try again" (`SearchSessionTest`) |
| The needle lifted off the record did not stop the song | A quick flick was judged by where the finger was after its first movement | Where the finger came down decides; silence as soon as the needle is in the air (`NeedleTest`) |
| A jump inside a song that was still loading was lost | The player refuses it until the song is known | The jump names its song (`Player.seek`, `NeedleTest`) |
| Two titles over each other | The old and the new faded at the same time | The old one is gone first (`Moves.leave`, `Moves.arrive`) |
| The song's name on the lettering of a poster, over the wheel | A phone that is not tall has no room between them | The foot of the cover goes out of focus and dark, only where the name lies on it. Looked at in drawings at 360 by 700 |

The search field stays at the top while the page scrolls, opens to its full width, and has a back arrow where "Cancel" was.

A song loads at most two and a half minutes ahead (ten before) and the next one ten seconds (thirty before). Tests no longer reach the live server: everything but this computer goes to a shut door (`app/build.gradle.kts`).

Not tried: any of this against the live server, which is still off, or on a phone.

## Tablet and the six bugs, 31 December, evening

- Six rows of `DEFECTS.md` were mended. The four that need the screen (back to the lyrics, back to the library, a message over a sheet, an emptied queue) were run against the old code too: there the tests fail, with the fix they pass (`ReturnTest`, `SmallThingsTest`). Asking again on an empty Stream and the name without brackets are tested on their own functions only.
- `TabletTest`: the window decides, song left and words or queue right, one Back leaves, the four places at the left edge or along the bottom, 48 dp, the largest words, a phone unchanged.
- Looked at in drawings on this computer only. No tablet, no phone, no emulator for this part.

## Online songs, 31 December

- Online search and songs are off: there is no working music source behind the API. The app plays what is on the device.
- The whole suite ran on this computer: 427 tests, none failed, lint without errors, release build 14.4 MB.
