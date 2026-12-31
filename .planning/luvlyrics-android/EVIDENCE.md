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
