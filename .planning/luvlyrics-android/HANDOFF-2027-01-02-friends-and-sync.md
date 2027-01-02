# Handoff, 2027-01-02: friends, LuvLink and sync (LuvLyrics 2.3.0)

The code is written. Testing, pictures, docs, the PR, review comments, the merge and the release are left.

## Where it is

- Worktree `C:\dev\allegra-w-tab2`, branch `feat/luvlyrics-friends`, based on `96d184db`. **Nothing is committed or pushed.** Every change in `git status` there belongs to this work.
- PR 194 (docs and two check fixes) merged on 2027-01-02 as `dc6708bf`, with all checks green. Merge `origin/main` into the branch first.
- LuvLyrics 2.2.0 is the released version, versionCode `1067001`.
- Leave uncommitted work in `C:\dev\allegra`, `C:\dev\allegra-android` and `C:\dev\allegra-w-spotify` alone.
- `C:\dev\allegra-w-tab2\node_modules` is a junction. Remove it with `rmdir` and check it is gone before any `git worktree remove`.

## What the owner asked for, and where it was done

| # | Asked | Done in |
|---|---|---|
| 1 | No asking or waiting card once inside a room | `ui/KnockCard.kt` (`FriendsOverlay`, `stopAsking`), `convex/luvLink.ts` `joinRoom` clears knocks between people in the room |
| 2 | Ask to join whether or not the friend listens or shares | `convex/knocks.ts` `knock`, `App.kt` `watchFriends` (incoming asks are always heard) |
| 3 | Tapping a face in the pull-down opens that friend only | `ui/PalCard.kt` `PalHost`, `Sheet.Pal` in `ui/Nav.kt`, `FriendRecords` in `ui/FriendsPage.kt` |
| 4 | A dot for a note; tap or long press reads it in place | `FriendFace`, `Note` in `ui/PalCard.kt` |
| 5 | Play the note's song, then react, with better motion | `Stickers`, `Toss` in `ui/PalCard.kt`; `ReplyCard` in `ui/MomentCard.kt` uses the same |
| 6 | Better Friends page | `ui/FriendsPage.kt`: one list, whoever has news first |
| 7 | "Remote only" can be switched | `LinkRoom.quiet`, `partOf`, `listenHere`; `Player.mute` |
| 8, 9 | LuvLink redesign, End always at the top | `ui/LuvLinkPage.kt` |
| 10 | Friends see the colours you chose | `convex/schema.ts` `profileFlow`, `convex/friends.ts` `setFlow`/`flowOf`, `App.shareColours`, `Initial` |
| 11 | Motion and the FBX / unified UI approach | the files above; all of it stands still with reduced motion |
| 12 | The gap of about 0.4 s | next section |

Also fixed on the way: `convex/moments.ts` refused its own answer as soon as a friend who reacted had a picture.

## The 0.4 s gap

Causes found by reading the code. Nobody has measured the gap on real devices, before or after.

1. `Live.ask` returns only once every watched query has caught up. That wait was counted as network distance, so each device had a different idea of the server's time. Now the moment the answer itself arrived is used (`timed`). An ask that was sent twice is not timed, because the server repeats its first answer.
2. The position came from the media controller, which guesses. Now `PlayService.spot` gives the real player's position (`Player.heardPosition`).
3. Small gaps were left open for too long. `core/Together.kt`: closes from 15 ms (was 30), jumps from 0.35 s (was 0.6), and catches up faster.
4. A speaker's own delay, above all Bluetooth, cannot be read. "Still hear an echo?" (`LateRow`, `play/Late.kt`) moves this device in 20 ms steps and remembers it for each output. It is in the Play on both sheet and in LuvLink's Room settings.

**Both devices need the new version** before the gap can be judged.

## What has been checked

- Convex: 140 tests passed and types are clean. This was after the last change under `convex/`.
- `TogetherTest`, `LateTest`, `WireTest`, `SessionTest` and `RoomDecodeTest` passed once, **before** later changes to `Live.kt`, `Session.kt`, `LinkRoom.kt` and `Player.kt`. Run them again.
- The app and all its tests compile (`:app:compileDebugUnitTestKotlin`) with every change in place.
- **Not done:** every other Android test, the new tests (`PartTest`, three in `MomentTest`, one in `FriendsTest`), lint, and looking at any of the new screens.

## To do, in order

1. Merge `origin/main`. Run `npm.cmd run convex:test`, then the Android tests and lint with JDK 17, one Gradle run at a time. New tests first: `./gradlew :app:testDebugUnitTest --tests '*MomentTest' --tests '*PartTest' --tests '*FriendsTest'`.
   - Expect the wording and contrast checks (`NoWordsTest`, `EasyBrightTest`, `EasyLarge…`) to have something to say about the new screens. Mend the screen, not the check.
2. Take pictures and look at them. Start `node tools/mock-api.mjs`, then in `apps/luvlyrics-android`:
   `tools/booth.sh <folder> "app:in;app:friends=dev;wait:1;shot:dev"`, and the same with `=lin`, `=noor`, `=page`, and `app:link=host`, `=guest`, `=alone`, `=speaker`. Repeat with `BOOTH_TEXT=2`, a narrow phone (`BOOTH_PHONE=w360dp-h740dp-xhdpi`) and a tablet. Show the owner the pictures before the release: new looks are theirs to approve.
   Look closely at:
   - the friend's card: the face travelling from the row, a tall card on a short screen, the glass while it grows;
   - a long friend name beside Share and End in the LuvLink header with large text;
   - the letter on light colours (Gold, Silver).
3. Docs:
   - `docs/api-contract.md`, Friends: `picture?` is joined by `flow?` for friends and yourself, never for strangers; add `friends:setFlow { flow }`, 60 an hour; `knocks:knock` takes any friend, and `token` is ignored and kept for phones up to 2.2.0.
   - `docs/luvlink-contract.md`: `getMembers` rows may carry `flow`; `joinRoom` ends knocks between the people in the room; "remote only" in listen mode is the phone's own choice and the server is not told, but the phone still calls `reportReady`.
   - `docs/decisions.md` and `.planning/LEARNING-LOG.md` (next item is 39), `CODEMAP.md`.
4. `apps/luvlyrics-android/update-history.json`: add 2.3.0 on top, at most four entries, plain words for listeners. Say that both devices need this version.
5. Run the session cleanup (`/ponytail-session-allegra level=full`, or the same by hand).
6. Commit, push, open a PR to `main`. Resolve the cubic comments. Merge with a regular merge commit once every required check passes **and the owner says so**.
7. Release, on the owner's word: workflow `luvlyrics-android-release.yml` with version `2.3.0` and a versionCode above `1067001`. The server goes live with the merge to `main`, so merge before releasing.

## Worth a second look in review

- `LinkRoom.quiet`: the leader keeps playing unheard so the queue moves on when a song ends. Leaving a room while "Remote only" is on pauses this phone.
- `App.shareColours`: a server without `setFlow` refuses, and the phone asks again at the next start.
- Playing a note's song while in a room plays it for the whole room, as any song does.
- An ask lasts a minute and is only seen while LuvLyrics is open on the friend's phone. There are no push messages, and the card says so.
- The first sync edits were made with a script instead of the editor. They were read through line by line afterwards.

## Rules that hold

- The owner's yes is needed for: merge, release, deploy, force-push, the signing key, changes to the old app, and anything paid.
- No Claude, AI or co-author lines in commits, PRs or docs. Conventional commits. No squash.
- Never run `mobile-apk.yml`. Never edit `convex/_generated` by hand. Tests never use the live server. Every bug fix ships a test.
- The repo is public: no secrets, personal data, home-folder names, APKs or real covers.
- Edit source with the editor, not with scripts.
- Still waiting for the owner: profile pictures on Cloudflare, and the line about them on the privacy page.

## Update

See [the saved rooms handoff](HANDOFF-2027-01-02-saved-rooms.md) for the redesign, new limits, and current verification status.
