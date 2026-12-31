# Handoff: tablet layout, today's fixes and what is left, 31 December 2026

`K` = `apps/luvlyrics-android`. `U` = `K/app/src/main/java/com/peterish8/luvlyrics`. `T` = `K/app/src/test/java/com/peterish8/luvlyrics`. `P` = `.planning/luvlyrics-android`.

This repository is public. Account names, team ids and folders of the owner's PC are not in this file; they are in the agent's private memory note `luvlyrics-android-cloud-handoff`.

## 1. Read first, in this order

1. This file.
2. `CLAUDE.md` and `AGENTS.md` at the root.
3. `P/HANDOFF-2026-12-30-pc.md`: the full background, the tools (section 7), the steps to replace the old app (section 9), the limits (section 10).
4. `P/DEFECTS.md`: 11 defects, 26 accessibility lines.
5. `P/DESIGN.md`: the owner's look.
6. `P/CODEMAP.md` when you look for a file. `P/EVIDENCE.md` for what was really seen.

## 2. Project context

LuvLyrics for Android, rebuilt in Kotlin and Jetpack Compose (Media3, Room, Robolectric 4.16, Gradle 8.14.3, JDK 17). It installs beside the old React Native app as "LuvLyrics Next" (`com.peterish8.luvlyrics.next`). It uses the Allegra website's API and the same Convex deployment as the old app, so a signed-in account is real.

| Folder | Branch | For |
|---|---|---|
| `C:\dev\allegra-android` | `feat/luvlyrics-android` | the main work, draft PR 185 |
| `C:\dev\allegra-w-tablet` | `feat/luvlyrics-android-tablet` | the tablet layout, starts from `834ef6dc` |
| `C:\dev\allegra-w-friends` | `feat/luvlyrics-android-friends` | already merged, clean, can go. Its `node_modules` is a junction: `cmd /c rmdir node_modules` first, then `git worktree remove`. Removing the worktree with the junction inside once emptied the real folder |
| `C:\dev\allegra` | `codex/monochrome-allegra` | the owner's own unfinished work. **Never edit or commit there.** Its copy of `apps/luvlyrics-android` is old |

Build and test, from `K`, in PowerShell:

```powershell
$env:JAVA_HOME = (Get-ChildItem "$env:LOCALAPPDATA\Programs\Eclipse Adoptium\jdk-17*").FullName
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug --continue "-Pforks=2"
.\gradlew.bat :app:assembleRelease
```

The APK lands in `K/app/build/outputs/apk/release/app-release.apk` (about 14 MB, signed with the PC's debug key).

**One Gradle run at a time, and at most two test programs (`-Pforks=2`).** With six the PC ran out of memory and the run died with "The paging file is too small". That was not a test failure. A finished Gradle and Kotlin daemon keep 3 to 6 GB: `.\gradlew.bat --stop` gives it back.

## 3. Goal and where it stands

Finish the Kotlin app so that it can replace the old one. Everything the owner asked for is written except the tablet layout, which is half written. Today's fixes are committed on this PC and **not pushed**. The newest code has not had a complete green test run, and no APK with today's work has been given to the owner. The live site is switched off by its host, so nothing online works in any app until the owner has sorted out the hosting.

## 4. Decisions and approvals

| Date | Decision | The owner's words | Status |
|---|---|---|---|
| 30 Dec | Commit, push to `feat/luvlyrics-android`, update PR 185, use helpers with separate worktrees | "YOU MAY commit and push to this branch, update pull request 185, and use several helpers at once" | approved |
| 30 Dec | No merge, release, deploy, force-push, real signing key, change to the old app, real listener data or anything paid without a yes | "YOU MAY NOT, without my yes: …" | in force |
| 31 Dec | Tablet layout by a Sonnet 5.6 agent at medium effort, checked afterwards | "split screen, kind of like lyrics on the right and music player and controls on the left"; "Mostly overall the same, but then main areas … different"; later "continue the tablet version and send me the apk" | approved, half written |
| 31 Dec | Lossless sound | "ok then no need! leave it" (after: Groovix takes it from Qobuz and TIDAL without a licence; listeners' own accounts need those companies' approval) | dropped. `NEXT-FEATURE-lossless.md` stays as a note |
| 31 Dec | The owner puts the server live | "those server going live i will take care of" | the owner's |
| 31 Dec | Old hosting project disconnected from the GitHub repository | "Disconnect it" | done and checked |
| 31 Dec | Remove the old `.json` dumps | asked to remove the old hosting project and its `.json` files from the repository | PR 187, not merged |
| 31 Dec | Songs straight from the music source instead of through our server | asked twice, no answer | open, see section 12 |
| 31 Dec | Fix the six bugs a listener would notice before the APK | asked, no answer | open, see section 12 |
| 31 Dec | Lines about friends, Bluetooth and cover scanning on the privacy page | the edit was stopped by the owner | **stopped. Nothing was changed. Ask before doing it** |

## 5. What was done on 31 December

Commits on `feat/luvlyrics-android`, oldest first, none pushed:

| Commit | What and why |
|---|---|
| `18303b6c` | An old name leaves before the new one shows (`Moves.leave`/`arrive` in `U/ui/Look.kt`). The song's name over a poster stays readable with the click wheel (`named`, `overlaid` in `U/ui/PlayerSheet.kt:168`) |
| `f3dcdcd0` | Menus on albums, mixes, artists and Liked songs, several songs at once, undo, queue items moved or removed (`U/ui/ListMenu.kt`, `T/ui/SmallThingsTest.kt`) |
| `f43899fe` | Plain error texts; "offline" only when the phone itself is (`U/data/Api.kt:31` `Net`, `ApiProblem`, `told`); the host's 402 pauses once instead of blaming each song (`Trouble.Away`, `U/play/Mend.kt`) |
| `2b81dee5` | Search asks a second time by itself, has a ten second limit and a page with "Try again"; the field stays at the top while scrolling and has a back arrow (`U/search/SearchSession.kt`, `U/ui/SearchPage.kt`) |
| `41d826c5` | Lifting the needle off the record pauses, also with a quick flick; a jump in a song that is still loading is no longer lost (`U/ui/RecordsPage.kt:130`, `U/play/Player.kt` `seek`, `T/ui/NeedleTest.kt`) |
| `d143a222` | At most two and a half minutes loaded ahead, ten before (`U/play/PlayService.kt:62`) |
| `58c32461` | Tests cannot reach the live server: a shut proxy in `K/app/build.gradle.kts:60` |
| `834ef6dc` | The network is looked at only after the first picture (`U/App.kt:332`), which mends `StartTest`; the last "Check your connection" texts are gone |

Also: pull request 187 (four old dumps, no app code). The old Vercel program was removed from the PC because it could not read the new sign-in; the newer one works.

The tablet layout: section 9.

## 6. Where everything lives

| What | Where |
|---|---|
| Kotlin app | PR 185, draft. GitHub has it up to `f7613bf3`; its checks passed there |
| Official covers in search (API) | PR 186, draft, branch `fix/official-covers` |
| Old dumps out of the repository | PR 187, branch `chore/remove-old-session-dumps` |
| Friends, server part | `convex/{friends,moments,knocks,nearby}.ts`, in PR 185. Merging deploys it |
| Friends, phone part | `U/social/`, `U/ui/{FriendsPage,NearPage,MomentCard,KnockCard}.kt`. Hidden until the server has it |
| Smaller song files, server part | `apps/api/src/lib/streamResolver.ts:43` (`?quality=64\|128\|160\|320`), in PR 185, not live |
| Newest APK given to the owner | `LuvLyrics-Next-31-dec-3.apk` in Downloads. **Older than all commits in section 5** |
| Text for PR 185 | the PR body needs today's points and the real test count. Write it from sections 5 and 8 |

## 7. How to work with it

- Pictures without an emulator: `tools/booth.sh` (section 7 of the older handoff). New tricks in `T/booth/Tricks.kt`: `app:full:0|1` (cover edge to edge), `app:poster` (a cover with large lettering). Example:
  `BOOTH_PHONE=w1280dp-h800dp-land-xhdpi tools/booth.sh C:/temp/tab "app:seed;app:play:0;wait:1;app:pause;app:deck:Player;wait:2;shot:player"`
- The invented server: `node tools/mock-api.mjs` on 9099 (`MOCK_PORT` for another). `curl "http://127.0.0.1:9099/__net?offline=1"` and `?offline=0`.
- In Git Bash put `MSYS_NO_PATHCONV=1` before commands with paths that start with `/`.
- An emulator needs `-gpu host` on this PC, otherwise it crashes. The owner wants it off when nothing needs it.
- Never let walks, crawls or tests use the live server. On 30 and 31 December they helped to use up the month's data.
- After a merge to `main` a new hosting project of the owner's builds by itself. Merging stays the owner's word.

## 8. What is verified, and what is not

- Full run on `58c32461`: 411 tests, 1 failed (`StartTest`, the network was read before the first picture). The cause is mended in `834ef6dc`.
- Full run on `834ef6dc`'s code: **no result**. One run died from lack of memory, the next was stopped on the owner's request. The release build itself was made in the first of them.
- Seen in drawings, not on a device: the title over a poster at 360 by 700, every state of search, the wheel.
- On an emulator earlier: opening Search for the first time 70 ms before, 4 ms after. No phone was measured.
- Never run on a real phone or tablet. Not tried with the live server since it went off.

## 9. The tablet layout, as it stands

Three commits on `feat/luvlyrics-android-tablet`, not pushed. **They compile. Nobody has seen them in a picture, and no test has run on them.**

| Commit | Written |
|---|---|
| `453ae703` | `Space` and `LocalSpace` in `U/ui/Room.kt`: the one place that decides by the window. Compact below 600 dp wide or 480 dp high (a phone, unchanged), Medium below 840 dp, Expanded from there. `rail` (four places at the left edge) on Expanded, `split` on Expanded when wider than tall. The rail itself is in `U/ui/Bar.kt`. The mini player and messages keep to the middle of the page |
| `4036018d` | `U/ui/PlayerSheet.kt`: with `split` the song, its controls or the click wheel stand in the left half, and `Beside` in the right half shows the lyrics or Up next with a switch. An upright tablet frames the cover and holds the controls to 560 dp. `U/ui/Nav.kt` `beside`: back closes the player in one step there |
| `5ff92631` | `U/ui/Pages.kt`, `Hero.kt`, `LibraryPage.kt`: more covers across, and a playlist or album page with its cover and buttons in a column of their own. **Half done** |

Still to write:
1. `U/ui/Recent.kt` `Tiles` and `RecentPlaces` still show two across; meant: page width / 300, between 2 and 4. `U/ui/SearchPage.kt`: more columns in the grid of the open search page.
2. Sheets and menus: look at their width. Meant: centred, at most about 560 dp. Settings pages are already held to 640 dp by `widest` in `Room.kt`. Other places that read the screen's width themselves: `U/ui/Ember.kt` `Mosaic`, `U/ui/Insights.kt`, `U/ui/SideBar.kt`.
3. Tests. None exist. At least: words and controls both on screen at 1280 by 800; the rail works and the bottom bar is gone; turning the tablet keeps the song and the open player; a phone of 411 dp still has the bottom bar; no control under 48 dp or cut off at 200 % text; a song without lyrics shows Up next.
4. A row for the layout in `CODEMAP.md`.

Look at these sizes with the booth, and mend what is wrong: `w1280dp-h800dp-land-xhdpi`, `w800dp-h1280dp-port-xhdpi`, `w840dp-h600dp-land-xhdpi`, `w600dp-h960dp-port-xhdpi`, and the phone without `BOOTH_PHONE`. Once at `BOOTH_TEXT=2` in landscape. For each: Stream, Search with results, Library, a playlist, the player with and without lyrics, Up next, the wheel, Settings, the More card and one song menu. Compare the phone with pictures of `834ef6dc`: they must be the same.

Watch for, from reading the changes: dragging the open player down in the split layout, a swipe on the cover staying in its own half, Back from the player, the More card beside the rail, and the smoothness of the first opening (the player is built before it is needed, see `PlayerSheet.kt`).

Doubts of the agent who wrote it, all from reading and none seen:
- The cover's place hangs on the measured height of the controls. At 480 to 600 dp of height it shrinks to 96 dp and may lie over the title.
- Most likely to be wrong in the left half: the click wheel, the cover row landing, and the moving cover video.
- On pages held to a width, the empty margins do not scroll, the page's glow may be cut, and an artist's picture gets hard edges.
- Not tried on the two column album page: the cover growing out of its tile, the hand of covers in 340 dp, and the scroll place after turning.
- Rail buttons beside the mini player.

Existing tests to run with the new ones: `EasyTest`, `PageBackTest`, `KeptPagesTest`, `RiseTest`, `LandingTest`, `SwipeTest`, `NeedleTest`, `InfoBubbleTest`.

Sources used: [Android window size classes](https://developer.android.com/develop/ui/compose/layouts/adaptive/use-window-size-classes), [Spotify's tablet app of 2026](https://newsroom.spotify.com/2026-04-16/new-tablet-app-experience), [YouTube Music on tablets](https://9to5google.com/2022/08/14/youtube-music-now-playing-ipad).

## 10. Known problems

1. **The live site answers 402 on every address.** The free hosting plan allows 10 GB of data from the server a month; about 10.7 GB were used, nearly all of it songs, because every song passes through our server (`streamResolver.ts` `pipe`), always in the biggest size, with nothing shared between listeners (`private` caching). Today's app cannot change that; see section 12.
2. Installed apps use `allegravibe.vercel.app` (`K/app/build.gradle.kts:11`, `AndroidManifest.xml:61`, `apps/desktop/src/main.rs:39`, `apps/mobile/app.json:64`, `packages/shared/shareLinks.ts:15`, `apps/api/src/config.ts:162`). A new address does not reach them without an update of each app.
3. The defects in `DEFECTS.md`. A listener would notice these first: 1 (home stays empty when the server is late at the first start), 2 (Back from "Search your library" lands on Search), 4 (Back from Edit lyrics closes the player), 5 ("What plays next" can empty the queue), 9 ("Find another version" fails for names with brackets), 10 (a message covers a sheet's buttons). Check each on today's code first: defect 1 may have changed with `f43899fe`.
4. `Couldn’t` texts in `U/live` are worded calmly now, but `LinkRoom` still cannot tell a slow server from a lost network.
5. Friends: tried only with an invented server. Nearby needs two phones. The privacy page says nothing yet about friends, Bluetooth or ML Kit.
6. Spotify sign-in cannot finish in the side-by-side app; it returns to the old app's address.

## 11. What is left, in order

1. **Tablet layout finished** and looked at in all five sizes of section 9, phones unchanged.
2. **All tests, lint and the release build green** on the joined code, with `-Pforks=2`.
3. **APK to the owner**, new name, for example `LuvLyrics-Next-31-dec-4.apk` in Downloads.
4. **Push**, PR 185's text brought up to date, GitHub's checks read.
5. The six defects of section 10.3, each with a test that fails first. Then the other five, then the 26 accessibility lines.
6. Clean-up check on the change set (`/ponytail-session-allegra level=full`), the friends worktree removed.
7. The rest of the older handoff's section 5: walks on the newest code, speed on a phone, the three check cycles.

## 12. Open questions, and what to do without an answer

| Question | Do this if there is no answer |
|---|---|
| Songs straight from the music source? It ends the data problem, but shows the source's address to the app, against hard rule 2 and line 33 of `docs/api-contract.md` | Do not build it. Say once that any hosting account will fill up again without it |
| The six defects before or after the tablet APK? | After. The owner is waiting for the tablet APK |
| Privacy page lines? | Do not write them. Remind the owner once, before friends goes live. The facts are in `convex/{friends,moments,knocks,nearby}.ts`: a moment is shown for 24 hours, a knock lasts a minute, a nearby code three minutes, the photo of a cover stays on the phone and ML Kit sends Google usage figures |
| Merge 186 and 187? | Leave them open |

## 13. Rules

- Never without the owner's yes: merge, release, deploy, `vercel --prod`, force-push, real signing key, the old app, real listener data, anything paid.
- Do not put Allegra on a second free hosting account to get around the block, and do not help with it: the host's rules forbid it. A paid plan is the way.
- Commits like `fix(android): …`, small, one change each. No tool names, co-author or "generated by" lines anywhere (root `CLAUDE.md`). Regular merges, no squash.
- Public repository: no keys, private data, folder names from a home folder, APKs, films or real covers.
- Say "passed" only for what you saw pass. "Emulator" and "drawing" are not "phone".
- A test that fails first for every bug.
- Look: true black, greys without blue, thin light edges, clear frosted glass, one glow whose colour comes from the song, icon-only buttons, no clutter. Do not switch glow off as a quick cure for slowness.
- Load the `convex:design` skill before changing `convex/`. Never edit `convex/_generated` by hand.
- Tell the owner things in short plain words, without jargon.

## 14. How to start

Run `git status` in `C:\dev\allegra-android` and `C:\dev\allegra-w-tablet` and compare with sections 5 and 9. Then finish the tablet layout in its own worktree, merge it into `feat/luvlyrics-android` on this PC, run everything once, and give the owner the APK before you begin anything else.
