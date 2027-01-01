# Handoff — LuvLyrics Next: extension Worker playback, downloads, Library/UI

Date: 2027-01-01. Repo: `C:\dev\allegra-w-spotify` (branch `feat/luvlyrics-android-spotify-test`, all work **uncommitted**).
App: `apps/luvlyrics-android` (Kotlin + Compose, appId `com.peterish8.luvlyrics.next`, label "LuvLyrics Next").

## 1. Read first

1. This file.
2. `C:\dev\allegra-w-spotify\CLAUDE.md` and `C:\dev\allegra-w-spotify\AGENTS.md` (project rules; hard rules).
3. `C:\dev\allegra-w-spotify\apps\luvlyrics-android\app\src\main\java\com\peterish8\luvlyrics\data\Extension.kt`
4. `...\play\StreamResolver.kt`, `...\play\PlayService.kt`, `...\data\Downloads.kt`, `...\data\Api.kt`
5. `...\yt\YTMusic.kt`, `...\core\Song.kt`, `...\data\Settings.kt`
6. Older handoffs (history): `.planning\luvlyrics-android\HANDOFF-2026-12-31-direct-songs-and-release.md`, `HANDOFF-2026-12-31-tablet-and-fixes.md`.

## 2. Project context

- Stack: Android app `apps/luvlyrics-android` — Kotlin 2.2.20, Compose, Room, Media3 1.8.0, OkHttp 4.12, WorkManager.
- Build (incremental, ~1–2 min): from `C:\dev\allegra-w-spotify\apps\luvlyrics-android`:
  - `cmd /c ".\gradlew.bat :app:assembleRelease -Pquick --console=plain > build-release.log 2>&1"` (quick = release without R8 minify; debug-signed, installs over the app)
  - Debug compile only: `.\gradlew.bat :app:compileDebugKotlin --console=plain`
  - APK: `app\build\outputs\apk\release\app-release.apk`
- SDK: `C:\Users\nithy\AppData\Local\Android\Sdk` (`platform-tools\adb.exe`, `emulator\emulator.exe`). AVDs exist: `Luv_Room`, `Rosit_201_Pixel7`, etc. Note: `Luv_Room` was booted earlier and its `adb shell` hung ("device offline"); kill qemu and start a fresh emulator before use: `emulator.exe -avd Luv_Room -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect`.
- Logs: resolver logs under tag `LuvMusic` (`adb logcat -s LuvMusic`).

## 3. Goal and current status

Goal: LuvLyrics Next should play real songs reliably on the phone. Audio/catalog now come from a **JioSaavn extension Worker** (Echo Music's `320kbs-extension`, deployed by the user at `https://song-320-get.fitsync-ojt.workers.dev`), with **YouTube Music (InnerTube, VISIONOS client)** as fallback; plus downloads, cache TTL, Library pinning, Liked-songs UI, import improvements, Spotify remote removal, docs cleanup.

Status: all code edits are in the working tree and `compileDebugKotlin` passed at one point; the **last `assembleRelease` failed on `Hero.kt` (Brush.radialGradient single-colour overload does not exist in this Compose version)**. That was fixed (list-of-colours gradient + explicit `Modifier` in `Icon`) but **not rebuilt yet**. The APK on disk (`app-release.apk`, 3:56:42 AM, 33,954,065 bytes) predates the latest edits (pins, Liked shader, downloads requeue fix, docs cleanup).

## 4. Decisions and approvals (user's words, 2026-12-31 → 2027-01-01)

| Decision | User's words | Status |
|---|---|---|
| Use the JioSaavn extension Worker | "host that JioSaavn on Netlify and try to call. If you can possibly host on Cloudflare also" → "https://song-320-get.fitsync-ojt.workers.dev this one!" | Approved; in app |
| Worker as only source when custom URL set | "neatly integrate all those extensions … put their cloudflare worker and it shld take from them only all those logic and edge cases" | Approved; implemented (`ExtensionServer.custom`) |
| Remove "Play with Spotify" | "that thing no need remove it!" | Approved; removed (SideBar entry, SpotifyPage, SpotifyRemote, Match, manifest service, test entries) |
| Better Spotify import | "make it better infact smooth frictionless import" | Approved; implemented (Spotify tile first, all ticked, one-tap "Bring everything over") |
| Library options as overflow | "downloads and on this phone section … not good make it as options icons near top right … neat three dots" | Approved; implemented (`Sheet.LibraryMore`) |
| Pin playlists (max 4) next to Liked, Liked always #1 | "we can pin playlists max 4 … shows next to the liked song and always liked song shld be no1" | Approved; implemented (Library ordering + PlaylistMenu pin/unpin) |
| Liked songs page creative shader UI | "liked song inside playlist ui is not good make it smooth blend and neat creative ui shader like!" | Approved; implemented (AURORA RuntimeShader on API 33+, animated pools fallback); compile fix pending rebuild |
| 2-day TTL cache of recent songs | "cache their recent songs in their phone itself with a ttl … 2 day" | Approved; implemented (`CacheKeeper`); needs device check |
| Remove docs saying JioSaavn failed/off | "remove the docs where its liek jiosaavn failed and cound not and shld not all those stuffs remove now!" | Done for the found statements (see §5) |
| Downloads must work, queue in order | "if i click download or entire playlist download the download queue and stuffs all shld properly queue and download and in order it shld show in download neatly" | Partly done; stuck-at-0% fix in 3:56 APK, requeue fix unbuilt |
| Original "Idea 10" by Gibran Alcocer must play | "try to get songs from gibran alcocer artist … Idea 10 bcs that song is not loading here but other mainstream songs are loading" | **Open** — see §9/§10 |

Authority: no commits requested — do not commit, push or merge without asking. Building/installing APKs locally is fine.

## 5. What was done this session

- `data/Extension.kt` (new): Worker client (`DEFAULT = https://song-320-get.fitsync-ojt.workers.dev`): `/search?q=` → songs (`stream = "js:<id>?q=<title artist>"`), `/stream/<id>` with 1 retry, `/api/songs?ids=`, `/api/search/albums`, `/api/albums?id=`, artist page built from `/api/search/artists` + `/api/artists?id=` + `/api/search/songs` (filtered) + `/api/search/albums` (filtered). `normalize()` cleans pasted URLs (scheme, trailing slash, `/search`/`/stream` suffix); `custom` flag; `test()` for Settings.
- `yt/YTMusic.kt` (new): WEB_REMIX search/next/radio; VISIONOS then ANDROID_VR 1.65.10 player clients; visitor data from `music.youtube.com/sw.js_data`; stream cache with expiry; blocking variants for Media3 resolver.
- `play/StreamResolver.kt` (new): `MusicResolver` resolves `js:`/`yt:` and legacy `/api/stream/` Saavn links; on Worker stream failure falls back to YT Music using `?q=` (only when default server, not custom); `keyOf()`; `resolveForDownload()`; `PlaybackResolver(context)` checks the phone cache first (whole file → plays from cache without calling Worker) and touches `CacheKeeper`.
- `play/CacheKeeper.kt` (new): TTL 2 days; touch on play; `evict()` called on `PlayService.onCreate` thread `cache-ttl`; `whole(cache, key)`.
- `core/Song.kt`: `workerStream()` rewrites Saavn `/api/stream/...` (in `of`, `restore`, `fromSnapshot`) to `js:<id>?q=<title artist>`.
- `data/Api.kt`: `suggest/search/searchAlbums/songs/home/radio/similar/artist/album/faces` prefer the Worker; `radio` uses Worker search; `custom` server is strict (no YT/old-API fallback, errors propagate); `songs(refs)` via Worker for saavn ids; `faces` returns empty when custom.
- `data/Downloads.kt`: `DownloadWorker.bytes()` resolves via `MusicResolver.resolveForDownload()` (+headers, no `?quality=` for Worker/YT, keeps `?quality=` for legacy `/api/stream/`); `fetch()` catches `Exception` (not only `IOException`) and marks failed; `resume()` now calls `requeueCutOff()` before starting work (fixes rows stuck `running` at 0% after a crash/update).
- `data/Settings.kt`: `serverUrl` normalized, `serverUrl(v): Boolean`.
- `ui/SettingsRoom.kt`: "Music server" entry with Test server / Use the default + status line; "Keep recent songs" copy mentions 2 days.
- `play/PlayService.kt`: `Versions` delegates to `PlaybackResolver`; evicts cache on create.
- `luvs/LuvsPlayer.kt`: uses `PlaybackResolver`; `media()` handles `js:`/`yt:` URIs directly.
- `App.kt`: wires `ExtensionServer.base = { settings.serverUrl }`; removed `remote` (Spotify trial).
- Spotify remote removed: deleted `ui/SpotifyPage.kt`, `spotify/SpotifyRemote.kt`, `spotify/Match.kt`, `test/.../spotify/MatchTest.kt`; removed manifest `SpotifyAccess` service + `com.spotify.music` query; `Kind.Spotify` removed from `Nav.kt`, `MorePages.kt`; `SideBar.kt` entry removed; `EasyTest.kt` entries removed.
- `ui/ImportPage.kt`, `data/SpotifyLink.kt`: Spotify tile first; all available playlists selected by default; `transfer()` auto-selects all if none; primary button "Bring everything over"; current playlist name in progress text.
- `ui/LibraryPage.kt`, `ui/Sheets.kt`, `ui/Nav.kt`, `ui/Look.kt`: Downloads / On this phone / Hidden moved to `Sheet.LibraryMore` behind `Glyph.more` in Library header; Playlists shelf = Liked songs first, then pinned (up to 4, in `settings.pinned` order, "· Pinned"), then rest by `updatedAt`; PlaylistMenu has Pin/Unpin (max 4) using new `Glyph.pin`.
- `ui/Hero.kt`: Liked songs header uses animated AURORA `RuntimeShader` (API 33+) or animated radial pools; `LikedHeart` glow. **Compile errors from `Brush.radialGradient(Color, …)` fixed (use `listOf(color, Color.Transparent)`).**
- Docs: removed JioSaavn/Gaana "off/fail" statements from `.planning/luvlyrics-android/HANDOFF-2026-12-31-direct-songs-and-release.md`, `HANDOFF-2026-12-31-tablet-and-fixes.md`, `EVIDENCE.md`; removed Step 0 ("services switched off… playback fail") from `C:\dev\allegra\.planning\vercel-usage\OPTIMIZATION-PLAN.md`.

## 6. Where everything lives

| Artifact | Path / URL | Purpose |
|---|---|---|
| App checkout | `C:\dev\allegra-w-spotify` (branch `feat/luvlyrics-android-spotify-test`) | all work, uncommitted |
| Worker (user's) | `https://song-320-get.fitsync-ojt.workers.dev` | `/search?q=`, `/stream/<id>`, plus inherited JioSaavn API `/api/...` |
| Earlier Worker (mine) | `https://jiosaavn-api.fitsync-ojt.workers.dev` | same base API, no Echo routes |
| Extension repo clone | `C:\dev\jiosaavn-extension` | Echo `320kbs-extension`; `wrangler deploy` works with logged-in wrangler |
| Old fork clone | `C:\dev\jiosaavn-api-byprats` | jiosaavn-api fork |
| APK (current on disk) | `C:\dev\allegra-w-spotify\apps\luvlyrics-android\app\build\outputs\apk\release\app-release.apk` (3:56:42 AM) | install with `adb install -r` |
| Cloudflare account | wrangler logged in as selftrust.6886@gmail.com (account `7b9a2102f629c7f8c9e93b19089c98bf`) | Worker deploys |

## 7. How to work with the artifacts

- Rebuild after edits (detached so long tool calls don't get cut):
  `Start-Process cmd.exe -ArgumentList '/c ".\gradlew.bat :app:assembleRelease -Pquick --console=plain > build-release.log 2>&1"' -WorkingDirectory C:\dev\allegra-w-spotify\apps\luvlyrics-android -WindowStyle Hidden`; then tail `build-release.log`.
- Check dex for new code: unzip APK, ASCII-search `classes*.dex` for strings like `song-320-get`, `resolveForDownload`, `worker stream`.
- Worker smoke tests (PC): `curl https://song-320-get.fitsync-ojt.workers.dev/search?q=believer`, `/stream/_N6U0zWr`, then `curl -H "Range: bytes=0-2047" <audio url>` → expect 206 `audio/mp4`.
- Device: install APK; `adb logcat -s LuvMusic` shows Worker/YT resolver failures.
- Emulator note: `Luv_Room` was killed after `adb shell` hung; start fresh and wait for `sys.boot_completed`.

## 8. Verified facts (via curl on this PC, 2027-01-01)

- Worker `/search?q=believer` → 20 tracks; `/stream/_N6U0zWr` → 320 kbps m4a; CDN `Range` → 206 at 0 and 1 MiB; full Rathamaarey download 10,159,774 bytes, ffprobe 252.15 s, 322 kbps.
- Worker artist data: `/api/search/artists?query=Anirudh` works; `/api/artists?id=455663` returns name/followers/image (topSongs/topAlbums/similar empty — JioSaavn artist endpoints WAF-blocked on Cloudflare); `/api/search/songs?query=<artist>` and `/api/search/albums?query=<artist>` work; `/api/albums?id=23241654` returns full album + 13 songs.
- JioSaavn `search.getResults` needs `X-Real-IP`/`X-Forwarded-For` header from cloud IPs; from residential IP plain works. `search.getResults` was transiently returning `total:0` earlier, later recovered.
- YT Music: WEB_REMIX search works; VISIONOS player with visitorData returns direct audio URLs (`dQw4w9WgXcQ` → 5 audio formats; `206` on ranges). For **`NfOg7uNLolA`** (original "Idea 10" by Gibran Alcocer on YT Music) VISIONOS returns `playabilityStatus.status = OK` with adaptiveFormats (confirmed in the last check; one earlier attempt returned `ERROR "This video is unavailable"` — likely missing/mismatched visitorData).
- **Idea 10 on JioSaavn:** search "Idea 10" returns 2,072 results, but the entries credited to Gibran Alcocer are covers by other performers (`/api/songs/nXtifNzC` = Gabriel Ozelame, `AIevuqYc` = Simone Anichini, etc.). The original recording is not on JioSaavn India; the Worker `/search?q=Gibran Alcocer Idea 10` returns only covers (7 tracks). `U5WrxnM5` (Brothers On Piano) etc. do stream fine from the Worker.

## 9. Known problems and findings

1. **Idea 10 (Gibran Alcocer original) cannot be found/played through the Worker** — not in JioSaavn; YT Music has it (`NfOg7uNLolA`). App search only queries the Worker, so the original never appears and YT fallback never runs. Fix: merge YouTube Music search results (at least when the Worker results lack an exact title/artist match, or always append top YT results); `yt:` songs already play via `YTMusic.resolveBlocking`. Verify `NfOg7uNLolA` plays in ExoPlayer (VISIONOS status OK, check stream URL 206).
2. **Latest APK is stale** — last `assembleRelease` failed on `Hero.kt`; fix applied but not rebuilt. Rebuild before testing UI/pins/cache/downloads requeue.
3. **Emulator `Luv_Room` hung** (`adb shell` timed out, device offline) — killed qemu. Use a fresh emulator or the user's phone for verification. No device verification was completed this session.
4. **Downloads**: 3:56 AM APK contains `resolveForDownload` + `catch (Exception)` fix; user still reported 0% on an earlier APK. Also added `resume()` → `requeueCutOff()` (unbuilt) for rows stuck `running` from the crashed worker. Verify queue order/progress on device.
5. **Worker WAF/instability**: JioSaavn intermittently blocks Cloudflare IPs for some endpoints (artist songs/albums, suggestions, occasionally search). Worker search missing some JioSaavn results; YT fallback in `MusicResolver` covers stream failures when `?q=` is present.
6. **`api.lyrics` still uses the old Allegra API** (allegravibe.vercel.app) — works, not migrated.
7. **Full release build (R8 minify) not tested** — only `-Pquick`.
8. Old `C:\dev\allegra` checkout still has `.planning/vercel-usage/` docs (only Step 0 removed); user may want more docs deleted.

## 10. Remaining work (prioritised)

1. Rebuild `app-release.apk` (`assembleRelease -Pquick`); confirm BUILD SUCCESSFUL and APK timestamp; install on device/emulator.
2. Verify on device: search → play → seek; old Library/Liked songs; downloads (single + playlist queue order, % progress, offline playback); cache TTL (2 days; cached song plays with Worker URL pointed at an invalid host or airplane mode).
3. Fix Idea 10 / missing JioSaavn tracks: add YouTube Music search results to `Api.search`/`suggest` (merge, dedupe; YT songs `ref = yt:<videoId>`, `stream = yt:<videoId>`), make sure `yt:` playback works (test `NfOg7uNLolA`), and ensure custom Worker mode still stays strict (no YT) if that is the desired rule — confirm with user.
4. Visually check Library pinned row (Liked #1, pinned next, "· Pinned"), PlaylistMenu Pin/Unpin (max 4 message), Liked songs aurora header (API 33+ shader and fallback), Library three-dot sheet, Import flow, Settings → Music server Test/default.
5. Run Kotlin unit tests (`.\gradlew.bat :app:testDebugUnitTest --console=plain`) — some EasyTest entries changed; ensure green.
6. Ask user whether to commit/push the working tree (currently all uncommitted on `feat/luvlyrics-android-spotify-test`).

## 11. Plan for the next agent

1. Build and install the APK; read `adb logcat -s LuvMusic` while playing a song.
2. Implement YT search merge for missing tracks (start with `Api.search`/`suggest`); test "Idea 10 Gibran Alcocer" shows and plays (`yt:NfOg7uNLolA`), then test a Worker song still uses `js:`.
3. Test downloads: queue 2 songs + a playlist, watch `DownloadsPage`; confirm requeued stuck rows resume; confirm files land and play offline.
4. Screenshot/verify Library pins and Liked header on emulator.
5. Report evidence; ask before committing.

## 12. Open questions (defaults if user doesn't answer)

- Should YouTube Music results appear in search always (recommended: yes, appended after Worker results, deduped), or only when the Worker has no exact match? Default: append top YT results when the Worker returns no match for the exact title+artist, and always allow `yt:` playback.
- In custom-Worker mode should YT fallback stay disabled? Default: yes (strict — only the configured server), as implemented.
- Commit and push? Default: do not commit until the user says so.

## 13. Rules and guardrails

- Follow `C:\dev\allegra-w-spotify\CLAUDE.md` and `AGENTS.md`: one thing at a time, vertical slices, verify with typecheck/lint/tests, never report done without evidence, prefer deleting.
- Do not commit/push/merge without explicit user request. Branch: `feat/luvlyrics-android-spotify-test`.
- Do not touch the user's unrelated work unless needed; note that the old Spotify remote was removed on purpose.
- No secrets in logs/messages; the Worker URL is public.
- Long tool calls get interrupted — run Gradle detached to a log file and poll the log.

## 14. Continuation instruction

Start by rebuilding the release APK (the Hero.kt compile fix is in place) and installing it. Then fix the Idea 10 gap by adding YouTube Music search results for tracks the Worker does not have, and verify playback, downloads and the new Library/Liked UI on a device or fresh emulator with `adb logcat -s LuvMusic`.
