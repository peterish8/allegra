# LuvLyrics 2.3.0 friends, saved rooms and playback

## Read first

1. This file.
2. [The original friends and sync handoff](HANDOFF-2027-01-02-friends-and-sync.md).
3. Root AGENTS.md and CLAUDE.md, apps/luvlyrics-android/CLAUDE.md, [CODEMAP](CODEMAP.md), and [DESIGN](DESIGN.md).
4. docs/current-codebase.md, docs/api-contract.md and docs/luvlink-contract.md.

## Project and goal

Work in the designated feature worktree on feat/luvlyrics-friends. The original branch was fast-forwarded to dc6708bf. The worktree contains only this task's changes. Android is Kotlin and Compose, with Media3 for playback and Convex for shared rooms. The current live release is 2.2.0 (1067001) per the previous release handoff. The 2.3.0 entry is ready in apps/luvlyrics-android/update-history.json.

Deliver redesigned Friends and LuvLink, reusable rooms, the new heart logo and the playback sync changes. The original handoff describes the timing fixes. Keep the shipped version and local verification evidence separate.

## Decisions and authority

| User direction | Implementation and status |
| --- | --- |
| “brand new layout and design for those three pages” and “as frictionless as possible” | Friends separates activity, finding friends, and privacy. LuvLink opens on rooms. Friends can start a room with a contact selected. |
| “they can only able to create 6 rooms” and “20 max” | Save up to six owned rooms with 19 linked friends each. One-time code rooms retain eight slots. Six icons and five colours give 30 combinations. |
| “if i swipe in the friends area vertically” | Stream's Friends pull-down switches to Rooms. Empty rooms open directly, occupied rooms open a preview. The occupied-icon badge is a white circle with a black number. |
| “gradient to come all over” and “queue should not always show” | Preview and playback use a full-page gradient. The queue starts collapsed. Playback reuses the same cover stack and dimensions as playlists with its shadows disabled. |
| “keep this as logo” | The supplied generated heart is the launcher art and the base image inside the app. Animated light is restricted to supported hardware. |
| “Ask me before merging and before releasing” | Commit, push, open a PR and address Cubic. Ask for explicit merge approval after checks and comments. Ask separately before dispatching a release. |

The owner saw several screenshots and requested revisions. Ask the owner to approve the final visuals before release. No visual approval, merge approval, or release approval has been given.

## Implementation and how to find it

Paths below for the phone are relative to `apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics`.

- `ui/FriendsPage.kt`, `ui/FriendsDrop.kt`, `ui/PalCard.kt` and `social/Friends.kt` own Friends, the motion on the pull-down, and the friend card.
- `ui/RoomShelf.kt` owns creation, previews, room icon badges and the Stream strip. `ui/RoomArt.kt` draws the themed glass icons. `ui/RoomLight.kt` paints behind the header and scroll content.
- `ui/LuvLinkPage.kt` owns the playback experience and queue dropdown. `ui/Hand.kt` and `ui/Hero.kt` share the swipe interaction and cover geometry with playlists.
- `live/SavedRooms.kt` talks to `convex/savedRooms.ts`, which owns saved room metadata and membership. `live/LinkRoom.kt` and `convex/luvLink.ts` own the temporary listening session. Convex tests cover the limits, concurrent entry, and access.
- `ui/AppMark.kt` renders the static heart on a software canvas and adds light on hardware. Android adaptive launcher assets are under `app/src/main/res`.
- `play/Late.kt`, `core/Together.kt`, `live/Live.kt`, `live/Session.kt`, and the player code cover playback offset, drift correction, and real arrival timestamps.

## Artifacts and commands

- Screenshots are local under `apps/luvlyrics-android/build/rooms230`. The `phone` subdirectory has `rooms.png`, `preview.png`, `create.png`, `friends.png`, `dev.png`, `host.png`, `queue.png`, `closed.png`, and `playlist.png`. The large, narrow, and tablet directories contain captures before the latest cover and gradient changes.
- `phone-overview.jpg` is the latest cover comparison and queue contact sheet. `final-phone/overview.jpg` shows the cover changing after a swipe and the queue opening.
- From the repository root run `npm.cmd run typecheck`, `npm.cmd run lint`, and `npm.cmd test`. Run `npm.cmd run convex:test -- --testTimeout=30000` if the default time budget flakes on this host.
- Inside `apps/luvlyrics-android`, set `JAVA_HOME` to the installed Gradle Temurin 17 and `ANDROID_HOME` to the local Android SDK. Run `gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleRelease`. Run Gradle one invocation at a time. Use `-Pforks=1 --max-workers=2` if Robolectric runs short of memory.
- For screenshots run `node tools/mock-api.mjs` from the Android project. Set `BOOTH_OUT` to an absolute output folder and `BOOTH` to the steps. Run `gradlew.bat :app:testDebugUnitTest --tests '*Booth' -PapiUrl=http://127.0.0.1:9099 --console=plain`. Use colon syntax in fixture commands. Examples include `app:in;app:friends:rooms;shot:rooms;app:friends:preview;shot:preview;app:friends:make;shot:create` and `app:in;app:go:LuvLink;app:link:host;shot:host;tap:Up next;shot:queue`. Allow a wait after navigation and clear BOOTH for regular tests. Use `BOOTH_TEXT=2` and `BOOTH_PHONE=w360dp-h740dp-xhdpi` for large and narrow checks.

## Evidence and known gaps

- 142 Convex tests passed, including capacity, shared session creation and unauthorized reopening. Convex typecheck passed.
- Root typecheck and lint passed. The root benchmark test expected TypeScript inside this checkout, but node_modules is a junction to the main checkout. Learning Log item 36 documents this. Verify with a real root dependency install or CI. Do not change that benchmark assertion to make the junction pass.
- An earlier Android run passed 506 tests before the latest visuals. A later run found a software-canvas shader crash, Robolectric bitmap memory failures, and a test timeout. The shader now has a software-canvas guard. Check the latest focused and full Android logs in the temporary directory before claiming either passed.
- Regular release signing and an upgrade install are unverified. Nobody measured synchronization or Bluetooth delay on two physical devices. The room shader's graphics path and the pull-down gesture need device verification.
- Room preview occupancy is based on Convex presence and may briefly lag after a disconnect. The active host can end the session, while the saved room remains accessible to its members.

## Remaining work and acceptance

1. Use [PR #195](https://github.com/peterish8/allegra/pull/195) to check the latest CI and review. Rerun the Android suite, lint and release assembly after changes. Check room preview, empty entry, occupied join, sheet navigation, both Stream swipe directions, cover swipe and track selection. Refresh the phone, large-text, narrow, and tablet captures where needed.
2. Finish the session cleanup, contracts and code map. Check the staged diff and exclude local images, logs and APKs.
3. Commit with the configured author and a conventional subject. Push feat/luvlyrics-friends, open a PR to main and resolve each Cubic comment. Record the PR and required CI status.
4. With required checks green, ask the owner before a regular merge commit. Ask separately before releasing with luvlyrics-android-release.yml, version 2.3.0 and a versionCode above 1067001. Verify the resulting deployment and the release artifact.

## Open choices and guardrails

Keep profile pictures off until the owner authorizes the Cloudflare deployment. Leave the old Expo app and other worktrees untouched. Use the existing signing setup. Do not run mobile-apk.yml, force-push, deploy, merge, release, or take paid actions without the required permission. Keep AI and co-author lines out of commits, docs, and the PR. Use local fixtures, preserve user edits, and never hand-edit generated Convex files.

Start by checking this worktree's branch, status, test logs and PR status. Continue from the first unmet acceptance check without replaying the original handoff's completed work.
