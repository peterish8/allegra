# Handoff — Publish LuvLyrics Next to `apk-latest` so old React Native users update

Date: 2027-01-01. Repo: `C:\dev\allegra-w-spotify`, branch `feat/luvlyrics-android-spotify-test` (**local only — not pushed, nothing committed**).
Companion: `HANDOFF-2027-01-01-extension-worker-and-ui.md` (app work) and its starter prompt.

## Goal

Ship the Kotlin app (`apps/luvlyrics-android`) as the next release of the public repo so that phones running the old
React Native LuvLyrics (`apps/mobile`, applicationId `com.lyricflow.app`, versionCode pinned `1065000`, versionName
`1.82.3`) get it as an in-app update.

Old RN updater facts (from `apps/mobile/src/services/appUpdate.ts` and `.github/workflows/mobile-apk.yml`):
- Reads release tag `apk-latest`: `https://api.github.com/repos/peterish8/allegra/releases/tags/apk-latest`.
- Downloads `https://github.com/peterish8/allegra/releases/download/apk-latest/LuvLyrics.apk`.
- Reads `changelog.json` and `update-history.json` assets; release title is `LuvLyrics <version> — latest build`.
- Release must be a pre-release, target the new commit, and be re-drafted/re-published so GitHub bumps `published_at`
  (old app compares `published_at` with its own build time).
- Install over the old app needs: same applicationId `com.lyricflow.app`, same signing key as the old release
  (GitHub secrets `ANDROID_RELEASE_KEYSTORE_BASE64`, `ANDROID_RELEASE_STORE_PASSWORD`, `ANDROID_RELEASE_KEY_ALIAS`,
  `ANDROID_RELEASE_KEY_PASSWORD`; public fingerprint in variable `ANDROID_RELEASE_CERT_SHA256`), and
  versionCode >= 1065000 (use 1065001).
- Kotlin app's own channel (`update/Updates.kt`): tag `luvlyrics-android-latest`, assets `luvlyrics.apk` and
  `luvlyrics.json` (`{version, versionCode, sha256, notes:[{version,date,items}]}`); only updates when `versionCode > installed`.

## Done this session (uncommitted)

1. `apps/luvlyrics-android/app/build.gradle.kts`
   - `appVersionName` gradle property (default `2.0.0-dev`); `versionName = appVersionName`.
   - Release signing: if env `ANDROID_RELEASE_KEYSTORE_PATH` is set, creates a `release` signing config from
     `ANDROID_RELEASE_KEYSTORE_PATH`, `ANDROID_RELEASE_STORE_PASSWORD`, `ANDROID_RELEASE_KEY_ALIAS`,
     `ANDROID_RELEASE_KEY_PASSWORD`; otherwise falls back to debug signing (local test builds unchanged).
2. `apps/mobile/update-history.json`
   - New top entry `2.0.0` (plain-language listener notes: faster playback, downloads, pinned playlists, Liked look,
     Spotify import, 2-day cache, Library three-dot menu, artist pages). Entries now: 2.0.0, 1.82.3, 1.82.2, 1.82.1
     (max 4 enforced by `scripts/mobile-release-notes.mjs`).
3. `.github/workflows/luvlyrics-android-release.yml` (new, `workflow_dispatch` with inputs `version` default `2.0.0`,
   `versionCode` default `1065001`)
   - Decodes and verifies the release keystore against `vars.ANDROID_RELEASE_CERT_SHA256`.
   - Builds `./gradlew :app:assembleRelease -PappId=com.lyricflow.app -PappVersionCode=<input> -PappVersionName=<input>`
     (full R8 build, no `-Pquick`), verifies APK cert with `apksigner`.
   - Publishes: `apk-latest` (LuvLyrics.apk + changelog.json + update-history.json, re-draft to bump date, force tag
     `apk-latest`), `luvlyrics-android-latest` (luvlyrics.apk + luvlyrics.json, force tag), and tagged release
     `v<version>` marked latest (LuvLyrics.apk + changelog.json).
   - Permissions: `contents: write`, uses `github.token`.
4. Local full-release build started (`assembleRelease --console=plain -PappId=com.lyricflow.app -PappVersionCode=1065001
   -PappVersionName=2.0.0`, log `apps/luvlyrics-android/build-release-full.log`) but was **interrupted** at
   `processReleaseResources` — full R8 build **not verified**. `app-release.apk` on disk (4:16:17 AM, 33,961,825 bytes)
   is from an uncertain/partial build — do not publish it.

## Also present but not mine / not wired

- `apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics/data/SearchMerge.kt` (untracked) — helper
  `mergeSearch(query, server, youtube, extra)` for the Idea 10 / YT search merge; **not referenced** by `Api.kt` yet.
  Verify before committing.

## What is left (in order)

1. Finish/verify the full R8 release build locally (or let CI do it): from
   `C:\dev\allegra-w-spotify\apps\luvlyrics-android`:
   `cmd /c ".\gradlew.bat :app:assembleRelease --console=plain -PappId=com.lyricflow.app -PappVersionCode=1065001 -PappVersionName=2.0.0 > build-release-full.log 2>&1"`
   and confirm BUILD SUCCESSFUL. (Earlier `Hero.kt` compile errors were fixed; `-Pquick` build succeeded at 3:56 AM.)
2. Check `data/SearchMerge.kt` — either wire it into `Api.search`/`suggest` (Idea 10 fix) or leave it out of the commit.
3. Commit the working tree on `feat/luvlyrics-android-spotify-test` and push it to `origin`
   (branch does not exist on origin yet). The workflow must be on the pushed ref.
4. Trigger the publish workflow:
   `gh workflow run luvlyrics-android-release.yml -R peterish8/allegra --ref feat/luvlyrics-android-spotify-test -f version=2.0.0 -f versionCode=1065001`
   then watch with `gh run watch` / `gh run view --log`.
5. Verify releases: `gh release view apk-latest`, `gh release view luvlyrics-android-latest`, `gh release view v2.0.0`;
   confirm assets (`LuvLyrics.apk`, `changelog.json`, `update-history.json`, `luvlyrics.apk`, `luvlyrics.json`), titles,
   pre-release/latest flags, and that `apk-latest` tag points to the new commit.
6. Confirm old-RN upgrade path on a device that has the old app installed (or check signature/cert match and
   versionCode 1065001 > 1065000): install the published `LuvLyrics.apk` over the old app, open it, check Library and
   playback; then check the Kotlin app's own updater sees `luvlyrics-android-latest`.
7. If the workflow fails on signing/secrets, report the exact error; do not publish an unsigned/debug APK to `apk-latest`.

## Risks / notes

- Do not upload a debug-signed APK to `apk-latest`: old phones will refuse it (signature mismatch).
- `update-history.json` top entry version must equal the workflow `version` input or `mobile-release-notes.mjs` throws.
- Keep `LuvLyrics-rollback-*.apk` assets on `apk-latest` (existing ones stay; the workflow does not delete them).
- The RN app's versionCode is pinned at 1065000 (`apps/mobile/rollback-version-code.json`); the Kotlin release uses 1065001.
- Pushing/committing was explicitly requested by the user for this publish task ("put that apk into next releases and
  tags in allegra"), but nothing has been committed or pushed yet.
