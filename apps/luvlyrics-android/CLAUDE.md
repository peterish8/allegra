# LuvLyrics for Android (Kotlin): rules

The reasons are in `.planning/LEARNING-LOG.md` (2027-01-01) and `docs/decisions.md`.

- **Release:** add the version to `update-history.json`, then run `luvlyrics-android-release.yml` with
  that version and a higher versionCode. Leave `mobile-apk.yml` alone: it would put the old app back.
- **Changing a source reader (`yt/YTMusic.kt`):** add a case from a real response to
  `YTMusicTest`, and check results through the app's parser.
- **Endless animation:** `delay()` between `withInfiniteAnimationFrameNanos` calls, or `TroubleTest`
  never goes idle.
- **New visual or shader:** show rendered frames to the owner before wiring it in.
- **After a merge to main:** read the Vercel commit statuses, and check which project holds the domain.
