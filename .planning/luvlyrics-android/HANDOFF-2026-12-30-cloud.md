# Handoff: LuvLyrics for Android in Kotlin, to a cloud agent

> Replaced for the state of the work by `HANDOFF-2026-12-30-pc.md`. Sections 4, 8, 11 and 12 (decisions, facts, answers, rules) still hold.

2026-12-30. All paths start at the repository root. Everything named here is on the branch `feat/luvlyrics-android`.
K = `apps/luvlyrics-android`, P = `.planning/luvlyrics-android`, U = `K/app/src/main/java/com/peterish8/luvlyrics`.

## 1. Read first, in this order

1. This file.
2. `CLAUDE.md` and `AGENTS.md` (project rules).
3. `P/DESIGN.md`: style, theme, texture, movement, accessibility, and what the owner chose or rejected.
4. The pictures in `P/references/` with their README, then `P/now/` with its README. Open the pictures. Do not work from the descriptions only.
5. `P/IMPLEMENTATION-PLAN.md`: what to do, stage by stage.
6. `P/CODEMAP.md`: feature, files, who owns the state.
7. `P/skills/README.md`, then the skills in its first table.
8. When needed: `P/FEATURE-LEDGER.md` (211 actions of the old app), `P/EVIDENCE.md`, `P/NEXT.md`, `P/brief/` (the original order: 02 decisions, 04 plan, 05 checks, 03 research), `P/measurement/`.

`P/brief/` is a copy without private folder names. Its parts about one local folder, worktrees and local tools do not apply in the cloud.

## 2. The project

Allegra is a free music-streaming service: website, Windows app and LuvLyrics for Android. The LuvLyrics that people use today is React Native, in `apps/mobile`.
This work rebuilds it as a separate app in pure Kotlin and Jetpack Compose. It installs beside the old one as `com.peterish8.luvlyrics.next`.

- Kotlin 2.2.20, Android Gradle plugin 8.11.0, Gradle 8.14.3, Compose BOM 2025.10.01 (foundation only, no Material), Room 2.8.3, Media3 1.8.0, Coil 3.3.0, OkHttp 4.12.0,
  WorkManager, CameraX, Robolectric 4.16. minSdk 26, target 36, Java 17.
- State lives in plain holders with Compose snapshot state, created once in `U/App.kt`. No view models, no dependency injection library.
- Dense Kotlin, short plain-English comments that say why. Listener text in sentence case with curly apostrophes.

```bash
git fetch origin && git switch feat/luvlyrics-android
cd apps/luvlyrics-android
./gradlew :app:testDebugUnitTest :app:lintDebug          # tests and lint
./gradlew :app:assembleDebug                             # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease -Pquick -PapiUrl=http://10.0.2.2:9099   # release speed without slow shrinking, against the invented server
```

`npm install` at the root is needed only for the website, API and root checks.

## 3. Goal and where it stands

**Goal:** the complete app in Kotlin, everything the old one can do, opening in under a second, easy for everyone, and with its own creative character.

**Now:** all features are written, except the ledger rows marked "partly written" (33) and "left out" (12). The new look from the owner's five pictures is on every main page.
167 unit tests and lint pass on the owner's computer for commit `91f1af6c`. Pages were looked at on an Android 15 emulator, with invented songs.
Not done: the careful check of every page in the new look, accessibility walk, speed numbers, bad networks, the shrunk release build with the newest code, the film, the three cycles, cleanup, Convex tests.
Nothing has run on a real phone. Do not call it finished.

## 4. Decisions and what you may do

The style decisions with the owner's words are in `P/DESIGN.md`. The 28 product answers are in `P/brief/02-DECISIONS.md`. Later words win: Q5 is replaced by the old bottom menu.

| You may | You may not, without asking the owner |
|---|---|
| Commit and push to `feat/luvlyrics-android` | Merge, release, deploy (Vercel or Convex), turn on auto-merge |
| Update pull request 185 (one pull request for all of this) | Force-push, open more pull requests for the same work, touch pull request 164 |
| Change the Kotlin app, its workflow and its notes | Delete or change the old app, sign with the real key |
| Make the matching website and Windows changes that already belong to this branch | Touch real listener data, use paid services or paid AI |
| Use five or six helper agents at once, each with its own files (the owner, 2026-12-30; it replaces "two") | Add session replay, or log what people say or listen to |

Order from the owner: "Kotlin first, then both": the Kotlin app, then Convex tests.

## 5. What the last session did

- **New look.** Greys without blue on true black, thin edge light, round covers, a chosen filter that glows, outlined header buttons, one strip of buttons on playlists (`U/ui/Look.kt`, `Bar.kt`, `Pages.kt`).
- **Hand of covers** for playlists and mixes (`Hand.kt`), **cover carousel** for Popular now (`CoverFlow.kt`, `Fan.kt`), **click wheel** as an option in Now Playing and a **cover window sideways** (`Wheel.kt`, `PlayerSheet.kt`), **soft melt** under the title (`Stage.kt`).
- **Stats** as large numbers with light from below (`Figures.kt`, `StatsPages.kt`). **Lit sign-in pages** for World Cup, Blend and LuvLink.
- **Fixed:** a line across the player behind the wheel (a shade moved up with the title and showed its end; it is longer now, `PlayerSheet.kt:196`); captions cut at the bottom left (`Bend.tile`); a carousel that began with an empty side.
- Earlier the same day: old bottom menu and Stream header, Apple Music-like player with moving covers, records room, burning card, side bar, frosted messages, cover grid, instant launch, GitHub checks.
- **For you:** design guide, plan, references, skills, and the emulator scripts in `K/tools/emulator/`.

## 6. Where everything is

| Thing | Where |
|---|---|
| Kotlin app | `K/app/src/main`, tests in `K/app/src/test` |
| Invented server: songs, tones, search, bad networks | `K/tools/mock-api.mjs` (port 9099, `/__net?kbps=&rtt=&loss=&offline=&hold=`, `/__log`) |
| Drive, photograph, film the app | `K/tools/emulator/` and its README |
| Launch check and timing | `K/tools/launch-check.sh`, `K/tools/launch-bench.ps1` |
| GitHub checks | `.github/workflows/luvlyrics-android.yml`: tests, lint, two builds, then three launches without internet on an emulator |
| Test builds from GitHub | artifact `luvlyrics-android-builds`, kept 7 days |
| Pull request | https://github.com/peterish8/allegra/pull/185 (draft) |
| The old app, for comparison | `apps/mobile`, its look in `apps/mobile/DESIGN.md`, drafts in `.planning/mobile-ui-review/` |
| API contract | `docs/api-contract.md`. A changed answer changes this file first |

Only on the owner's computer: their emulator, the old films, the launch prototype (`luvlyrics-native`), their signing key, and other unfinished work on another branch. You do not need them.

## 7. Emulator

The tests used Android 15 (API 35), 1080 × 2400, x86_64. In a cloud machine:

```bash
ls -l /dev/kvm            # must exist, or an emulator is too slow to use
sdkmanager "platform-tools" "emulator" "platforms;android-36" "system-images;android-35;google_apis;x86_64"
avdmanager create avd -n luv -k "system-images;android-35;google_apis;x86_64" -d pixel_6
emulator -avd luv -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -skin 1080x2400 &
adb wait-for-device
```

These setup lines were not run in a cloud machine. The scripts were. Without KVM use Stage 1b of the plan: GitHub's runners have an emulator.

Learned the hard way:

- The mini player opens with `xy:350,2065` on this screen size. The middle of the wheel is 540,1937.
- `uiautomator` sees text and spoken names, so a control the script cannot find often has no name. That is an accessibility bug.
- A software-drawn emulator shows how things look and work. It says nothing about smoothness.
- The mock server is reached as `10.0.2.2:9099` from the emulator.
- Pinch the scope: one build with `-Pquick`, several pages, one picture sheet.

## 8. Facts to rely on

- Reduced motion is read from the phone's animation setting and from the app's own setting: `U/ui/Room.kt:70`.
- The app has its own text size on top of the phone's: `U/ui/Room.kt:74`.
- `IconKey` is 48 dp and `press` draws a 2 dp white focus ring: `U/ui/Look.kt`.
- Swiped things already have spoken actions in the carousel, records room, queue, Luvs, player and Stream refresh. Not yet confirmed with TalkBack itself.
- The burning edge needs Android 13. Blur behind messages needs Android 12.
- Moving covers are looked up by song title, artist and album in public libraries, like the old app. Settings can turn it off.
- `/api/stream/:songId` must keep a 206 answer as 206, or seeking breaks silently (`CLAUDE.md`).
- Songs switch quality at the start of a song. Never claim a seamless switch in the middle.

## 9. Known problems

| Problem | Evidence | Next |
|---|---|---|
| Large words show behind the bottom menu | `P/now/8-stream-newest.jpg` | `U/ui/Bar.kt:56` |
| First opening of the player has one frame of 69 to 108 ms | `P/EVIDENCE.md`, emulator | Trace it |
| Echo rooms send our song id, so other Echo apps cannot play it | code | Ledger SOC-18 |
| Spotify sign-in returns only to `lyricflow://`, so it cannot finish in the side-by-side app | code | Needs the owner (Spotify settings) |
| Updates page has no `luvlyrics-android-latest` release to read | GitHub | Needs the owner's release decision |
| Feedback goes to the old app's server, a different one from the app's own | `Feedback.URL` | Same as the old app; keep |
| Old queue file and stream-cache limit | done | Both come along (data/OldApp.kt), rehearsed in OldAppTest with 1,200 invented songs, stopped at every table |
| Starting from the widget in the background is untried | none | Stage 3 |
| Maven Central sometimes answers 429 to GitHub runners | run on `2a203bd5` | The workflow waits and tries once more |
| `apps/mobile/src/database/db.ts`, about lines 64 to 82, may recreate the library when opening fails | read only, not confirmed | Old app. Report, do not change |

## 10. What is left, by importance

1. Every page looked at and fixed in the new look (Stages 2 and 3).
2. Accessibility and ease (Stage 4). The owner named this as very important.
3. Improvements that give the app its own character (Stage 5).
4. Unfinished rows (Stage 6), speed and bad networks (Stage 7).
5. Three cycles (Stage 8), film, cleanup, pull request text (Stage 9).
6. Convex tests.

Details, files and done-when lines are in `P/IMPLEMENTATION-PLAN.md`.

## 11. Questions, with the answer to use

| Question | Use this unless the owner says otherwise |
|---|---|
| Is the click wheel on at first? | No. It is an option in Settings and in "Sound and player" |
| Light theme? | No. Dark only |
| Records inside Now Playing? | No. They stay in their own room |
| Moving covers on at first? | Yes. They should rest when the phone saves data or battery, which is not built yet (plan, Stage 7) |
| A new idea and an easy task get in each other's way | The easy task wins |
| Something needs the key, a phone or a sign-in | Write "needs owner" and go on |

## 12. Rules that matter here

- `CLAUDE.md` rules apply: durations in seconds, animate only what does not change layout, movement from `Moves`, no secrets in clients, API changes through the contract.
- Commit messages: `feat(android):`, `fix(android):`, `docs(android):`, short. **No tool names, co-author lines or "generated by" notes** in commits, pull requests or files. This is the owner's project rule.
- Small commits, one change each, pushed after each finished piece, so nothing is lost.
- The repository is public. No keys, tokens, home folders, private data, transcripts, films or APKs in git. `.planning/**/*.png` is ignored on purpose; small `.jpg` sheets are fine.
- Invented songs only in tests and pictures. Never the owner's library.
- No button that does nothing. What cannot be finished is written in `NEXT.md` with the reason.
- Say what you saw. "Built" is not "tested", and "emulator" is not "phone".

## 13. How to talk to the owner

Short, plain sentences. Show pictures and film rather than descriptions. A line of progress from time to time. Do not stop between stages to ask.
Ask only for the things in the right column of section 4.

## 14. Start

Follow `P/STARTER-PROMPT-cloud.md`. Begin with Stage 1 of the plan, compare your first pictures with `P/now/`, then take Stage 2.
Save the state in `P/NEXT.md` after every finished piece, so another agent can continue at any time.
