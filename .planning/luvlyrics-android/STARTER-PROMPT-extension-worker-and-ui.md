# Starter prompt — LuvLyrics Next: extension Worker playback, downloads, UI

Copy everything below the line into a new agent session.

---

You are continuing work on **LuvLyrics Next** (Kotlin Android app) at `C:\dev\allegra-w-spotify`, branch `feat/luvlyrics-android-spotify-test` (working tree uncommitted). Do not rely on earlier conversations.

Read first, in order:
1. `C:\dev\allegra-w-spotify\.planning\luvlyrics-android\HANDOFF-2027-01-01-extension-worker-and-ui.md`
2. `C:\dev\allegra-w-spotify\CLAUDE.md` and `C:\dev\allegra-w-spotify\AGENTS.md`
3. `apps\luvlyrics-android\app\src\main\java\com\peterish8\luvlyrics\data\Extension.kt`
4. `apps\luvlyrics-android\app\src\main\java\com\peterish8\luvlyrics\play\StreamResolver.kt`
5. `apps\luvlyrics-android\app\src\main\java\com\peterish8\luvlyrics\data\Api.kt`, `data\Downloads.kt`, `yt\YTMusic.kt`, `core\Song.kt`, `ui\Hero.kt`, `ui\LibraryPage.kt`, `ui\Sheets.kt`

Goal: make the app play real songs reliably — JioSaavn through the user's Cloudflare Worker (`https://song-320-get.fitsync-ojt.workers.dev`) with YouTube Music fallback — and finish the downloads, cache TTL, pinned playlists and Liked-songs UI work.

The user has approved: Worker as the music source (custom Worker URL = strict, only that server), YouTube Music fallback when the default Worker fails, removing "Play with Spotify", smoother Spotify import, Library three-dot menu for Downloads/On this phone/Hidden, pinning up to 4 playlists next to Liked songs with Liked always first, the Liked-songs shader header, 2-day recent-song cache TTL, downloads queueing in order, and removing docs that say JioSaavn failed/off. Do not commit, push or merge unless the user asks.

Do this in order:
1. Rebuild the APK (the last build failed on `ui/Hero.kt`; the fix is applied): from `C:\dev\allegra-w-spotify\apps\luvlyrics-android` run `cmd /c ".\gradlew.bat :app:assembleRelease -Pquick --console=plain > build-release.log 2>&1"` detached and poll the log. Confirm BUILD SUCCESSFUL and note `app\build\outputs\apk\release\app-release.apk` timestamp.
2. Install it (`adb install -r`, SDK at `C:\Users\nithy\AppData\Local\Android\Sdk`) on a device or fresh emulator (`Luv_Room` hung earlier; kill qemu first). Verify: search → play → seek; old Library/Liked songs play via the Worker; `adb logcat -s LuvMusic` shows no resolver errors.
3. Fix the open bug: "Idea 10" by Gibran Alcocer does not appear/play because JioSaavn only has covers; YouTube Music has the original (`videoId NfOg7uNLolA`, VISIONOS player returns OK). Merge YouTube Music search results into `Api.search`/`Api.suggest` (append after Worker results, dedupe; `yt:` songs already resolve), keep custom-Worker strict mode, and verify the original plays.
4. Verify downloads: download one song and a whole playlist; queue order, percentage progress, failure retry, and offline playback. The `resume()` requeue fix is unbuilt until step 1.
5. Verify UI on the emulator: Library pinned row (Liked #1, pinned next, "· Pinned"), PlaylistMenu Pin/Unpin (max 4), Liked aurora header, Library three-dot sheet, Import flow, Settings → Music server Test/default.
6. Run `.\gradlew.bat :app:testDebugUnitTest --console=plain` and report failures honestly.
7. Report what was verified with evidence (commands + output), what remains, and ask before committing.

Open questions default: append YT results only when the Worker lacks an exact title+artist match (or always append top YT results); strict custom-Worker mode disables YT fallback; do not commit until asked.
