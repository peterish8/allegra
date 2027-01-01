# LuvLyrics for Android (Kotlin): rules

The reasons are in `.planning/LEARNING-LOG.md` (2027-01-01 and 2027-01-02) and `docs/decisions.md`.
Where each feature lives: [`CODEMAP.md`](../../.planning/luvlyrics-android/CODEMAP.md). Look and feel:
[`DESIGN.md`](../../.planning/luvlyrics-android/DESIGN.md).

- **Checks:** `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease` with JDK 17. Run a new
  test alone first (`--tests '*Name'`); the whole run takes about eight minutes.
- **Playing on several devices (`live/Session.kt`):** `hush()` only around loading, playing and pausing, and
  `ensureActive()` after a load. Then run `SessionTest` (items 32, 33).
- **Opening a tab from code:** `nav.open`. `nav.tap` is only for a finger on the bar (item 34).
- **New page:** give its `Kind` a `Stay` in `ui/Nav.kt`.
- **Width of a page:** read `LocalSpace.current.page`, not the screen: the rail and side player take room.
- **Release:** add the version to `update-history.json`, then run `luvlyrics-android-release.yml` with
  that version and a higher versionCode. Leave `mobile-apk.yml` alone: it would put the old app back.
- **Changing a source reader (`yt/YTMusic.kt`):** add a case from a real response to
  `YTMusicTest`, and check results through the app's parser.
- **Endless animation:** `delay()` between `withInfiniteAnimationFrameNanos` calls, or `TroubleTest`
  never goes idle.
- **New visual or shader:** show rendered frames to the owner before wiring it in.
- **After a merge to main:** read the Vercel commit statuses, and check which project holds the domain.
