# Handoff, 2026-12-31: songs straight from the source, new address, release not started

Work in `C:\dev\allegra-android`, branch `feat/luvlyrics-android`, draft PR 185.
`C:\dev\allegra` holds the owner's own unfinished work: do not edit it.

## State in one line

The code below is saved as a checkpoint. **None of it has been tested, nothing was merged, built or released.**

## What the owner asked for

- Everything goes in PR 185, as one update. No separate PR.
- `allegramusic.vercel.app` is the main address. `allegravibe.vercel.app` stays alive and redirects people to it.
- Songs go straight from the music source to listeners, not through Vercel. Cache the rest, so the new account stays light.
- Finish tablet, friends, privacy policy and terms, and Connect across web, phones and Windows.
- Test, then push and release the website, phone app and Windows app.
- Newest request on the release: add nothing new, polish what is there, no serious errors, then build and publish it with
  release tags as an update to the **normal LuvLyrics app** (`apps/mobile`), not the Kotlin app.
- The owner then said to stop and write this handoff, because credits ran out.

## Done in this checkpoint (untested)

| File | Change |
|---|---|
| `apps/api/src/lib/streamResolver.ts` | New `locate()` finds the song's file and checks one byte. `pipe()` kept. Shared part moved to `fetchLive()`. `resolveSourceUrl()` removed (unused) |
| `apps/api/src/routes/stream.ts` | `/api/stream/:id` answers `302` to the file. It still sends the bytes itself when the file host blocks browsers and the request is a web page's (`Sec-Fetch-Mode: cors`) |
| `apps/api/src/routes/common.ts` | `sendShared()`, `sharedCache()`, `FRESH_SECONDS` (10 min), `STEADY_SECONDS` (6 h) |
| `apps/api/src/routes/catalog.ts`, `artwork.ts` | Public answers shared at the edge. Home varies by country and state |
| `apps/api/src/routes/lyrics.ts` | Only `/lyrics/search` is shared. The others include listeners' own synced words, which must show at once |
| `apps/web/src/lib/api.ts` | `isShared()`: public requests go out without a token, so the edge can share them |
| `apps/web/src/lib/liveKaraoke/streamFetch.ts` | No longer sends the token, because the request ends at the music host |
| `vercel.json` | Redirects `allegravibe` pages to `allegramusic`. `/api`, `/.well-known` and `/_next` are left alone for installed apps |
| `packages/shared/shareLinks.ts` and its test | New links use `allegramusic`; old `allegravibe` links still open |
| `apps/api/src/app.direct.test.ts` | New tests for direct songs and sharing |
| `apps/api/src/app.routes.test.ts`, `app.radio.test.ts` | Old expectations removed |

Checked by hand: the music host answers `Access-Control-Allow-Origin: *`, on error pages only. No real song was tried.

## Do these first

1. `npm run sync:shared` (shared link code changed), then `npm run typecheck`, `npm run lint`, `npm test`.
   `npm install` has finished in this folder.
2. Add the missing tests: `isShared` in `apps/web/src/lib/api.ts` (public paths true; `/api/me`, libraries, radio, lyrics and
   any POST false), and the redirect in `tests/infra/infra-files.test.mjs`.
3. Update the documents that now say the opposite: `docs/api-contract.md` line 33, the stream section near line 367 and the
   cache notes; `docs/architecture.md` lines 51 and 232; `README.md` line 99; `CLAUDE.md` hard rule 2 and the byte-range rule;
   and add a decision to `docs/decisions.md`.

## The normal LuvLyrics app: edits still to make

Version is `1.82.2` here and in the released app, so it needs a higher one. These edits were **not** applied:

- `apps/mobile/app.json`: raise `expo.version` (1.82.3 was the plan); add `allegramusic` intent filters beside the `allegravibe` ones.
- `apps/mobile/android/app/src/main/AndroidManifest.xml` line 66: add `<data android:host="allegramusic.vercel.app"/>`.
- `apps/mobile/src/hooks/useDeepLinks.ts` lines 44 and 51: `(?:allegra(?:music|vibe)\.vercel\.app|allegra\.music)`; line 18 comment.
- `apps/mobile/src/services/account/config.ts` lines 3 and 17: `allegramusic`.
- `apps/mobile/update-history.json`: new top entry in plain listener words, at most four entries. Older entries carry
  `sourceCommit` and `rollbackAsset`; read `scripts/mobile-release-notes.mjs` first.
- Tests with the old address: `useDeepLinks`, `allegraApi`, `EchoLyricsCascade`, `playerMenuActions`, `share`, `tempo`.

Then `npm run mobile:check`, not at the same time as `convex:test`.

## How the release works

Merging to `main` publishes the phone app: `.github/workflows/mobile-apk.yml` runs when `apps/mobile` or `packages` change and
updates the `apk-latest` release, which installed phones update from. The same merge deploys the website, API and Convex, and
the Windows app if `apps/desktop` changed. Merge with a regular merge commit, only when every required check is green. No
force-push.

## Known problems

- **Search, home and playback fail on the live site (502).** The two music data services (JioSaavn and Gaana) were on the old
  account and are off. They need a new home, or `apps/api` must talk to the source itself. A new phone release will not play
  online songs until this is fixed.
- The old account passed its monthly data limit because every song went through the server. That is what the direct-song
  change removes. Vercel's rules, as recorded in the earlier notes, do not allow a second free account to get round a block;
  a paid plan is the way.
- After the redirect, web and Windows listeners sign in again, and a guest's library saved under the old address does not move.

## Not finished

- **Address:** `README.md:20`, `docs/auth-convex-google.md:126`, `docs/workflows.md:236`, `infra/README.md:82`,
  `docs/assets/allegra-social.svg`, `apps/desktop/README.md:4`, `apps/web/.env.example:8`, `apps/api/src/config.ts:162`,
  `apps/api/src/services.ts:201`, `apps/api/src/providers/lyricsSites/lyricSites.ts:15`, `scripts/sync-vercel-env.mjs:19`,
  `apps/desktop/src/main.rs:39` and `:667`, `apps/desktop/src/place.rs:94`, and in the Kotlin app `app/build.gradle.kts:11`,
  `AndroidManifest.xml:61` and `share/Links.kt:26`.
- **Tablet:** branch `feat/luvlyrics-android-tablet` in `C:\dev\allegra-w-tablet`, not merged. Pictures ran in five sizes;
  only the 1280 player and Stream were looked at, and both looked right. Still to do: more columns in Recent and Search,
  narrower sheets, and the tests.
- **Friends:** the server is written and hidden until deployed. Friends says 16 or over, accounts say 18: make them agree.
- **Privacy and terms:** `packages/shared/legal.ts` needs the owner's name, address, grievance officer and email. Do not invent
  them. The friends features are not described there yet.
- **Connect** across web, phones and Windows: not checked.
- **Six noticeable bugs:** `DEFECTS.md` numbers 1, 2, 4, 5, 9 and 10, none fixed.
- **Kotlin tests:** no full run since the last fix.
- `/ponytail-session-allegra level=full` has not been run.

## Live services

- The live Vercel project is `allegra`; it serves both addresses. A second, empty project named `allegramusic` is also joined to
  GitHub, so its builds will fail. The owner can delete it.
- Convex production now has `allegramusic` as its site and API address.
- `C:\dev\allegra\.vercel\paste-into-vercel.env` holds real secrets and is ignored by git. The owner should delete it.
- Working: home page, health, guest sign-in, likes and library. Google reaches its sign-in page; a full sign-in and Spotify
  were not tried.
