# LuvLyrics legacy feature ledger (N0, source inventory)

Source-level inventory of `apps/mobile` (app id `com.lyricflow.app`, version 1.75.2 in `app.json`), used to prove the native replacement loses no action.
Paths are relative to `apps/mobile/` unless they start with `../`. `J/` = `android/app/src/main/java/com/lyricflow/app/`.
Snapshot includes uncommitted work in the checkout (marked `WIP`). Nothing was built or run; "unknown" means not confirmed in source.
Offline/denied cells record only behaviour visible in source or stated in `CLAUDE.md`; every row started as `not ported`. `written` means the Kotlin code exists and compiles. It does not mean the action was tried; EVIDENCE.md says what was.

## 1. Entry points

### 1.1 Routes

| Route(s) | Where | Note |
|---|---|---|
| Main, NowPlaying (transparent modal), LuvLink, ScanCode, EditLyrics, CreatePlaylist, AddToPlaylist | `src/navigation/RootNavigator.tsx:85-122` | root stack |
| Stream, Luvs, Library, Search, You, Settings, ListeningStats, StatsTop, StatsInsights, Browse | `src/navigation/TabNavigator.tsx:201-211` | visible tabs: Stream, Search, Library, Create (sheet) |
| LibraryHome, Playlists, PlaylistDetail, Blends, WorldCup (WIP), Blend, BlendJoin, Import, SharedPlaylist | `src/navigation/TabNavigator.tsx:83-93` | Library stack |
| QuickPicks, Mix, Artist, CatalogAlbum, ArtistReleases, Collection | `src/navigation/TabNavigator.tsx:138-143` | hidden Browse stack |
| LuvsVault | `src/types/navigation.ts:25` | declared, not registered |
| Overlays: MiniPlayer, ConnectMiniPlayer, MoreMenuHost, LuvLinkHost, ConnectDeviceSheet, ConnectNoticeHost, BackgroundDownloader, VoiceSearchCard, SavedInSheet, PerformanceHUD | `src/navigation/RootNavigator.tsx:126-141` | |
| Create sheet items: Luvs, Playlist, Blend, LuvLink | `src/navigation/createMenu.ts:18-23` | |
| Profile menu: stats, downloads, import, settings, About | `src/navigation/profileMenu.ts:22-32`, `src/components/nav/ProfileMenu.tsx:134` | |

### 1.2 Android manifest (`android/app/src/main/AndroidManifest.xml`; debug variants not read)

| Item | Line | Detail |
|---|---|---|
| Permissions | 2-31 | ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE, CAMERA, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, INTERNET, REQUEST_INSTALL_PACKAGES, MODIFY_AUDIO_SETTINGS, READ_EXTERNAL_STORAGE, READ_MEDIA_AUDIO, RECORD_AUDIO, VIBRATE, WAKE_LOCK, WRITE_EXTERNAL_STORAGE (maxSdk 32), WRITE_SETTINGS. READ_MEDIA_IMAGES/VIDEO/VISUAL and SYSTEM_ALERT_WINDOW are removed |
| Application | 39 | `allowBackup=true`, backup rule XML from expo-secure-store, `requestLegacyExternalStorage`, `.MainApplication` |
| FileProvider | 40-42 | authority `${applicationId}.updates`; `res/xml/update_file_paths.xml` exposes `files/updates/` |
| MainActivity | 46-72 | exported, singleTask, portrait. Filters: LAUNCHER (47-50); schemes `lyricflow`, `exp+lyricflow` (51-57); App Links autoVerify for `allegravibe.vercel.app` `/song/`, `/shared/`, `/blend/join/`, `/luvlink/join/` (61-71) |
| RescueActivity | 75 | not exported |
| PlaybackService | 80-86 | exported MediaSessionService, `mediaPlayback` |
| RNWidgetCollectionService | 88 | |
| Widget receivers `.widget.NowPlaying`, `.widget.Playlist` | 89-102 | action `com.lyricflow.app.WIDGET_CLICK`; classes `J/widget/NowPlaying.java:5`, `J/widget/Playlist.java:5` |
| Not found | | no ACTION_SEND share target, no static or dynamic shortcuts |

### 1.3 Deep links, widgets, notification actions, workers, launch jobs

| Entry | file:line | Detail |
|---|---|---|
| Link parser | `src/hooks/useDeepLinks.ts:43-70` | https hosts `allegravibe.vercel.app`, `allegra.music` (join links; the manifest only verifies the first) plus `lyricflow://` |
| Link actions | `src/hooks/useDeepLinks.ts:80-143` | diagnose, style, blend/join, share/song, share/playlist, luvlink/join, play?q, player or together sheets (menu, together, queue, timer, lyrics), open/{stream,luvs,library,playlists,blends,import,search,settings} |
| Widget links | `src/widget/useWidgetSync.ts:129-158` | `lyricflow://widget/play?playlist=&song=`, `widget/now-playing` |
| Widget tasks | `src/widget/widgetTaskHandler.tsx:38-122` | TOGGLE_PLAY, NEXT, PREVIOUS, TOGGLE_LIKE, PLAY_PLAYLIST; ADDED, UPDATE, RESIZED |
| Notification, lock screen, Bluetooth | `J/services/QueueForwardingPlayer.kt:12-44` | skip goes to the queue engine; play/pause/seek are the Media3 session on ExoPlayer |
| Notification channel | `J/services/PlaybackService.kt` | no channel id or provider set anywhere in app source: Media3 library default. Actual id unknown until read on a device |
| Download worker | `J/modules/DownloaderModule.kt:39-42` | unique work name = song id, tag = id, REPLACE; cancel `:69` |
| Update worker | `J/modules/AppUpdaterModule.kt:29`, `J/recovery/RescueActivity.kt:140` | unique work `app-update` |
| Headless JS | `index.ts:29-34` | widget task handler, JS-awake task |
| Launch jobs | `App.tsx:97-233` | preload, DB init, queue restore (143-152), crash recovery, download receipts and queue hydrate (167-170), lyrics scan hydrate, ListenBrainz flush, stream cache limit, search index, Luvs prefetch, update check and watcher, offline playlists, playlist migration |
| Rescue screen | `J/recovery/LaunchGuard.kt:13-17`, `J/recovery/RescueActivity.kt` | opens after repeated failed starts or restarts |
| Boot UI | `App.tsx:260-303` | retry button, error boundary "Reopen" |

## 2. State ownership

### 2.1 SQLite

| Store | Location / schema | Account scope | Writer |
|---|---|---|---|
| `lyricflow.db` | expo-sqlite default: `files/SQLite/lyricflow.db` (`src/database/db.ts:9,22`; module constant `defaultDatabaseDirectory`). No `user_version`; migrations are `PRAGMA table_info` + `ALTER TABLE` (`db.ts` ~289-400) | mixed, see below | `src/database/*` |
| tables | `db.ts:115-289`: songs, lyrics, generated_playlists, playlists, playlist_songs, download_jobs, lyrics_scan_jobs, liked_online_songs, playlist_online_songs, sync_outbox, sync_meta, listen_log, listenbrainz_queue, song_tempo, playlist_item_order | sync_outbox has `account_user_id`; sync_meta keys `account`, `outbox_stuck_since`, `rev:<userId>`, `reconcile:<userId>` (`src/database/syncQueries.ts`) | LibrarySync, stores, stats |
| added columns | `db.ts` ~295-399: songs lyrics_align, text_case, audio_uri, is_liked, vocal_stem_uri, instrumental_stem_uri, separation_status, separation_progress, is_hidden, youtube_video_id, origin_id, cover_remote_uri, catalog_checked_at, playlist_only; download_jobs.playlist_only; lyrics.words; `songs.id` TEXT PK | | |
| default playlist | id `default_liked`, "Liked Songs", `src/database/db_migration.ts:16-57` | no | one-time migration |
| `songs_fts` (FTS5) | `J/modules/SearchModule.kt:17-30`; this module and `J/startup/StartupPreloader.kt:19` use `getDatabasePath("lyricflow.db")` (`databases/`), which is not where expo-sqlite writes, so both look like no-ops. Verify on device | no | native |
| `allegra-import.db` | `src/services/import/importManifest.ts:7,21-22`, table `import_manifests` (account_key, file_hash, ...) | yes | `src/store/fileImportStore.ts` |

### 2.2 AsyncStorage (`databases/RKStorage`, table `catalystLocalStorage`; next-storage flag not set)

| Key | file:line | Scope | Content / writer |
|---|---|---|---|
| `lyricflow-settings` (v7) | `src/store/settingsStore.ts:407-462` | device | settings store incl. `downloadDirectoryUri` (:160) and listener-supplied provider keys/tokens in plain text |
| `lyricflow-daily-stats` | `src/store/dailyStatsStore.ts:71` | device | daily stats |
| `lyricflow-art-history` | `src/store/artHistoryStore.ts:37` | device | art history |
| `lyricflow-reels-feed` | `src/store/luvsFeedStore.ts:72` | device | Luvs feed |
| `@reels_preferences` | `src/store/luvsPreferencesStore.ts:9,79` | device | Luvs preferences |
| `luvlyrics-followed-artists` | `src/store/followedArtistsStore.ts:32` | device | follows |
| `luvlyrics-search-history` | `src/store/searchHistoryStore.ts:32` | device | searches |
| `luvlyrics-listen-together` | `src/store/luvLinkStore.ts:154-156` (partialised) | device | name, room prefs |
| `luvlyrics-stream-history` | `src/store/streamHistoryStore.ts:41` | device | stream history |
| `luvlyrics-updates` (v1) | `src/store/updateStore.ts:37` | device | update check |
| `luvlyrics-widget-snapshot` | `src/widget/widgetData.ts:10,94` | device | widget state |
| `luvlyrics-cover-attempts` | `src/hooks/useCoverArtBackfill.ts:7,58` | device | cover backfill |
| `allegra:pending-blend-invite` | `src/hooks/useDeepLinks.ts:92`, removed `src/screens/BlendJoinScreen.tsx:49` | device | invite |
| `blend-revealed:<userId or guest>:<blendId>:<builtFor>:<buildVersion>` | `src/screens/BlendScreen.tsx:44,114` | per user | reveal seen |
| `v6-library-sort` | `src/screens/LibraryScreen.tsx:32,82` | device | sort |
| `playlist_sort_<playlistId>` | `src/screens/PlaylistDetailScreen.tsx:126,148` | device | sort |
| `v6-playlists-layout` | `src/screens/playlistsView.ts:27` | device | grid or list |
| `allegra-connect-device-name` | `src/services/connect/ConnectProvider.tsx:106,397` | device | Connect name |
| `allegra-connect-device:<userId>` | `src/services/connect/ConnectProvider.tsx:105-117` | per user | Connect device id |
| `luvlyrics-hybrid-search-recent` | `src/services/search/hybrid/searchService.ts:22` | device | search cache |
| `stream-feed-cache-v1` | `src/services/stream/feedCache.ts:13` | device | Stream page (3 days) |

Quick picks persist in the SQLite `generated_playlists` table (`src/database/generatedPlaylistQueries.ts`, `src/store/quickPicksStore.ts:2,68`). Luvs lanes are not persisted.

### 2.3 SecureStore (SharedPreferences file `SecureStore`, keystore-encrypted, excluded from backup)

| Key | file:line | Scope |
|---|---|---|
| Convex Auth tokens (keys sanitised to `[A-Za-z0-9._-]`) | `src/services/account/secureStorage.ts:14-29` | account; decrypt failure deletes the entry (signed out) |
| `allegra-consent-pending` | `AccountProvider.tsx:96-122` (`src/services/account/`) | device |
| `luvlink_presence_<id>` | `src/services/luvLink/client.ts:71-146` | room |
| `allegra.listenbrainz.v1` | `src/services/listenbrainz/listenbrainzSync.ts:22,60-74` | device |

### 2.4 SharedPreferences, files, caches

| Name | file:line | Content |
|---|---|---|
| prefs `luvs_prefs` / `luvs_prefs_v1` | `J/luvs/LuvsPrefs.kt:16,208` | Luvs |
| prefs `stream_cache` / `limit_mb` | `J/playback/StreamCache.kt:21-22,42,52` | cache limit; brought to the nearest size here when the listener had changed it (OldApp.kt `KEEP`) |
| prefs `launch-guard` / `unhealthy-starts` | `J/recovery/LaunchGuard.kt:13-17` | crash counter |
| prefs `luvlyrics_display` / `scale` | `J/startup/DisplayScale.kt:21-22,47` | display size |
| prefs `performance` / `slowFrames` | `J/startup/FrameWatch.kt:21-22` | tier |
| prefs `app-updater` / `work-id` | `J/modules/AppUpdaterModule.kt:21,34`, `J/recovery/RescueActivity.kt:121,141` | update work |
| `files/native-queue.json` (+`.tmp`) | `J/services/PlaybackService.kt:310`, `J/playback/QueueStore.kt:29-32` | queue, position, shuffle, repeat; brought by OldApp.kt `queue` as a paused queue in its played order |
| `files/download-receipts/` | `J/workers/DownloadReceipt.kt:33,55` | finished downloads not yet in DB |
| `files/ui-crash.txt` | `J/recovery/UiRecovery.kt:30,125` | last crash |
| `files/updates/LuvLyrics.apk(.part)` | `J/workers/AppUpdateWorker.kt:18-20` | staged update |
| `files/music/<songId>/audio.mp3, cover.jpg, lyrics.lrc` | `J/workers/DownloadWorker.kt:56-76`, `src/services/DownloadManager.ts:127,156,205` | downloads; DB rows hold absolute `file://` URIs (`DownloadWorker.kt:65,81`) |
| SAF folder `All songs/<Title>.mp3, .jpg, .json`, `Playlists/<name>/`, `playlists.json` | `src/services/folder/folderNames.ts:15-17`, `J/saf/SafLibrary.kt`, grant `src/services/folder/nativeFolderPort.ts:59-61` | survives uninstall; legacy name `Artist - Title` (`folderNames.ts:49`) |
| `Ringtones/<title>` (MediaStore) | `J/modules/MainPlayerModule.kt:266-281` | ringtone |
| `files/lyricflow-backup-<date>.json` | `src/utils/exportImport.ts` | export |
| `cache/stream-cache`, `cache/luvs-http`, `cache/share_<ts>` | `J/playback/StreamCache.kt:20,34`, `J/luvs/SaavnClient.kt:34`, `src/components/library/useSongActions.tsx:122` | disposable; the first two are cleared once everything has arrived |
| WorkManager DB | library | pending downloads and update |

## 3. Upgrade hazards (same-id in-place upgrade)

| # | Hazard | Evidence |
|---|---|---|
| H1 | Signing identity. Main builds require a private release signer, Gradle falls back to debug signing without it, and `CLAUDE.md` / `../apps/web/public/.well-known/assetlinks.json` describe the debug key for App Links. Which certificate installed phones carry is unknown; a mismatch blocks the upgrade (and `AppUpdateWorker.kt:57` rejects it) or breaks App Link verification | `android/app/build.gradle:84-89,143`; `../.github/workflows/mobile-apk.yml` |
| H2 | Pinned versionCode 1065000. A replacement must ship with a code >= 1065000 (equal is accepted); raising it stops the retained rollback APKs installing | `rollback-version-code.json`; `android/app/build.gradle:111-115` |
| H3 | Database is at `files/SQLite/lyricflow.db`, not `databases/`. Room's default path would open an empty library; existing native code already assumes the wrong path | `src/database/db.ts:9,22`; `J/modules/SearchModule.kt:41` |
| H4 | No schema version (`user_version` unused), tables evolve by column checks. A Room identity/migration mismatch or destructive fallback loses the library; legacy JS itself deletes the DB when init fails | `src/database/db.ts:67-78` |
| H5 | Rows and queue file hold absolute `file://` download URIs and SAF `content://` URIs; the persisted folder grant must be kept and the `files/music/<id>/` layout not moved | `J/workers/DownloadWorker.kt:56-99` |
| H6 | Sign-in tokens are expo-secure-store encrypted (keystore alias and JSON format are library-specific). A native app must decrypt that format or users are signed out | `src/services/account/secureStorage.ts:14-29` |
| H7 | Settings and most preferences live in AsyncStorage `RKStorage` (a SQLite key/value file) with a versioned zustand envelope (v7); all need a one-time import | `src/store/settingsStore.ts:407-462` |
| H8 | Persisted WorkManager jobs name `J/workers.DownloadWorker` / `AppUpdateWorker`; renaming them strands queued work. Unique names: song id, `app-update` | `J/modules/DownloaderModule.kt:39`; `J/modules/AppUpdaterModule.kt:29` |
| H9 | Widgets and pinned home-screen instances bind to receiver class names `.widget.NowPlaying` / `.widget.Playlist`. Kept: `com/lyricflow/app/widget/Kept.kt` holds both names, and the icon's `com.lyricflow.app.MainActivity` is an alias in the manifest | `AndroidManifest.xml:89-102` |
| H10 | FileProvider authority `${applicationId}.updates` is also used by the rescue path | `AndroidManifest.xml:40-42`; `J/recovery/RescueActivity.kt:162` |
| H11 | Backup rules include only SharedPreferences (minus SecureStore): database, AsyncStorage and downloads are not restored by Android backup. Changing the rules changes this | expo-secure-store `res/xml/secure_store_*.xml`, referenced at `AndroidManifest.xml:39` |
| H12 | `native-queue.json` format must be read, or the saved queue and position are lost on first launch. Read since `OldApp.queue`, OldAppTest | `J/playback/QueueStore.kt:29-32` |
| H13 | Permission set is guarded (no accessibility, notification listener, overlay, SMS); adding one blocks sideloads | `src/androidPermissions.test.ts` |

## 4. Playback ownership

| Concern | Owner |
|---|---|
| Player and queue | `J/services/PlaybackService.kt:264-358`: ExoPlayer, `QueueEngine` (:310), MediaSession over `QueueForwardingPlayer` (:328-340); saves and stops on task removal (:350-358); stall watchdog (:74-112), recovery (:121-253) |
| Queue operations and persistence | `J/playback/QueueEngine.kt` (setQueue :154, next :291, previous :298, save :487, restore :518), rules in `J/playback/QueueMath.kt` |
| Position | ExoPlayer; `J/modules/PlayerBridge.kt` polls every 250 ms to JS while playing and in front |
| JS bridge | module `MainPlayer` (`J/modules/MainPlayerModule.kt:62-437`; events `:64`), wrappers `src/services/NativeAudioPlayer.ts`, `src/playback/nativeQueue.ts`. JS `playlistQueue` only mirrors the engine |
| Store entry points | `src/store/playerStore.ts`: owned-room router :41-46, `requestPlayback` ~:503, queue select :692, skipTo :805, next :822, previous :888 |
| Remote commands | `src/contexts/PlayerContext.tsx:215-218` (next/previous), :299-304 (iOS) |
| UI skip and seek | `src/services/player/skipControls.ts` (LuvLink first, previous restarts after 3 s); `src/hooks/useNowPlayingLogic.ts` ~:114-150 (LuvLink toggle and seek first) |
| LuvLink (owned rooms) | `src/services/luvLink/sync.ts`: seek :309, toggle :320, playback :342, next :353/:388, previous :362/:437, selection :368, natural end :415, intent :463, start :488-526 (router registration :508) |
| LuvLink (legacy Echo) | `src/services/luvLink/legacy/sync.ts` (`notifyLuvLinkUserSeek`) |
| Connect | `src/services/connect/ConnectProvider.tsx:187-251` (cannot take control while in a LuvLink room; pick router :214-237, stream queue router :240-251, listen tracker :326-388); `src/services/connect/playbackIntents.ts:43-87`; routing rule `../packages/connect/src/routing.ts` |
| Voice and widget | `src/hooks/useVoiceCommands.ts:120-175`, `src/widget/widgetTaskHandler.tsx:61-71` (native queue when JS player is not loaded) |
| Guard test | `src/connectRouting.test.ts` |

## 5. User actions

Columns: ID, action, entry (file:line), state owner, durable effect, offline/denied, test, status. `-` = none durable. Test names are under `src/` unless stated; `none` = no dedicated test found.

Prefixes: `c/` = `src/components/`, `s/` = `src/screens/`.

### 5.1 Launch and shell

| ID | Action | file:line | Owner | Effect | Offline/denied | Test | Status |
|---|---|---|---|---|---|---|---|
| LCH-01 | Cold start: preload, DB, queue restore, background jobs | `App.tsx:97-233` | boot phases | restores paused queue | works from local DB | `services/bootPhases.test.ts`, `store/storeInitOrder.test.ts` | written: App.onCreate reads the last screen, settings, fonts and the database's classes beside the main thread; restore/start as before; WorkManager starts when first needed; widget, updates and shortcuts wait 1.5 s. StartTest names what may exist before the first picture. Milliseconds need a phone or the bench workflow |
| LCH-02 | Retry failed initialisation | `App.tsx:260-268` | App | - | shown on init failure | none | left out: no separate init step that can fail here; crash rescue covers a start that dies |
| LCH-03 | Reopen after render error | `App.tsx:295-303`, `c/ErrorBoundary` | ErrorBoundary | - | player keeps playing | none | written: core/Rescue.kt `held`, ui/Trouble.kt: a page that throws is replaced by "Try again" in a fresh screen around the same player; three in ten seconds and Android closes the app as before. Tested in ui/TroubleTest.kt; not yet seen on Android itself (`luvnext://open/trip` in a test-server build) |
| LCH-04 | Tab press: Stream, Search, Library | `c/V6TabBar.tsx:103` | navigation | - | local | `navigation/tabs.test.ts`, `navigation/shellNavigation.test.ts` | written: ui/Room.kt Bar, ui/Nav.kt open |
| LCH-05 | Hold a tab (configured playlist) | `c/V6TabBar.tsx:105` | settings | - | unknown | none | written: ui/Room.kt hold Library + ui/SettingsRoom.kt "Library and widget" (opens the playlist, as old app) |
| LCH-06 | Library tab: pop home, scroll top, double tap opens Playlists | `src/navigation/TabNavigator.tsx:104-126` | navigation | - | local | `navigation/libraryRoot.test.ts` | written: App.toTop and Nav.again, ui/LibraryPage.kt: a second tap goes to the top of the shelf, the next one to Playlists; Search opens its field |
| LCH-07 | Open Create sheet, pick Luvs/Playlist/Blend/LuvLink, close | `c/nav/CreateSheet.tsx:40,46` | V6TabBar | - | unknown | `c/nav/CreateSheet.test.tsx` | written: ui/Sheets.kt Create |
| LCH-08 | Open profile menu; swipe closed | `c/nav/ProfileButton.tsx:23`, `c/nav/ProfileMenu.tsx:76-111` | shellMenuStore | - | local | none | written: Profile is a page; back closes it |
| LCH-09 | Profile menu: stats, downloads, import, settings, About | `c/nav/ProfileMenu.tsx:134-140` | navigation | - | local | none | written: ui/SettingsPages.kt ProfilePage (Downloads, About added) |
| LCH-10 | Back button / hardware back | `c/nav/PageBack.tsx:12`, `RootNavigator.tsx:56` | player sheet, navigation | - | local | `navigation/playerBack.test.ts` | written: ui/Nav.kt back |
| LCH-11 | Open legacy More menu and choose item | `c/MoreMenu.tsx:135-192`, `c/NativeMoreItems.tsx:60` | navigation | - | local | `c/moreMenuPayload.test.ts` | left out: old native menu, replaced |
| LCH-12 | You page shortcuts (Blends, LuvLink, Downloads, Import, Devices, Settings, About) | `s/YouScreen.tsx:24-32` | navigation | - | unknown | none | written: ui/SettingsPages.kt ProfilePage |
| LCH-13 | Open updates dropdown, pull or tap to dismiss | `c/about/StreamUpdatesDropdown.tsx:70-133` | updateStore | - | unknown | `c/about/StreamUpdatesDropdown.test.ts` | written: ui/SideBar.kt NewsCard hangs from the app mark; ui/UpdatesPage.kt is the full page: the state in one large line, a line of progress, the switch and the notes |
| LCH-14 | About: website, Instagram, coffee (copy UPI) | `c/about/AboutSheet.tsx:107-110` | none | clipboard | needs network for links | none | written: ui/AboutPage.kt (coffee row hidden until a UPI id is set, as old app) |
| LCH-15 | Send bug report with optional contact | `c/about/AboutSheet.tsx:119-154` | services/feedback | row on website backend | idle/sending/error state | `services/feedback.test.ts` | written: ui/AboutPage.kt + core/Feedback.kt; not sent against the live server |
| LCH-16 | Check for updates / retry | `c/about/UpdatePanel.tsx:296-341` | updateStore | last check saved | "Couldn't check"; failure not recorded | `services/updateCheck.test.ts`, `c/about/UpdatePanel.test.ts` | written: ui/UpdatesPage.kt |
| LCH-17 | Download update, retry, install | `c/about/UpdatePanel.tsx:296-351` | AppUpdateWorker | `files/updates/LuvLyrics.apk` | install permission required; signer checked | `services/appUpdateDownload.test.ts` | written: ui/UpdatesPage.kt, update/Updates.kt |
| LCH-18 | Roll back to an older version | `c/about/UpdatePanel.tsx:109` | AppUpdateWorker | staged APK | unknown | `services/appUpdate.test.ts` | left out: Android refuses a lower version over a higher one |
| LCH-19 | Expand recent updates, auto-check toggle, open releases page | `c/about/UpdatePanel.tsx:87,364,369` | updateStore | auto-check saved | "Could not open" notice | `services/updateWatcher.test.ts` | written: ui/UpdatesPage.kt notes, auto check, All releases row |
| LCH-20 | Info tour open, next, previous, jump, done | `c/allegra/InfoTour.tsx:226-297` | local | - | local | `c/allegra/InfoTour.test.ts` | left out: info tour |
| LCH-21 | Rescue screen: copy error, install latest, reopen | `J/recovery/RescueActivity.kt:118-163` | native | staged APK | needs network to install | none | written: core/Rescue.kt RescueActivity: open again, fresh screen, copy, latest version; not run on a device |
| LCH-22 | Read UI-crash notice and copy details | `src/services/uiCrash` | UiRecovery | clears `ui-crash.txt` | local | `services/uiCrashRecord.test.ts` | written: ui/AboutPage.kt copy last crash details |
| LCH-23 | Dismiss toast or run its action | `c/Toast.tsx:184,215` | caller | caller | local | none | written: ui/Toast.kt: a pull down dismisses, Undo, a message about a playlist shows its cover and opens it |
| LCH-24 | Sheet drag, scrim close, expand | `src/ui/Sheet.tsx:269-348` | ui | - | local | `ui/sheetPhysics.test.ts` | written: ui/SheetHost.kt: follows the finger, scrim and back close it, pulls up to full height, a list inside pulls it down from its top. RiseTest |
| LCH-25 | Confirm or cancel destructive dialog | `src/ui/ConfirmSheet.tsx:39-41` | caller | caller | local | none | written: Sheet.Ask |
| LCH-26 | Toggle frame-rate HUD | `s/SettingsScreen.tsx:471`, `c/PerformanceHUD.tsx` | settings | setting | local | none | left out: debug HUD |

### 5.2 Search

| ID | Action | file:line | Owner | Effect | Offline/denied | Test | Status |
|---|---|---|---|---|---|---|---|
| SRCH-01 | Type and submit query | `s/SearchScreen.tsx:646-653` | searchSessionStore, hybrid search | history, recent cache | phone results only offline | `services/search/hybrid/engine.test.ts`, `s/searchStatus.test.ts` | written: ui/SearchPage.kt field |
| SRCH-02 | Clear query / leave Search | `s/SearchScreen.tsx:624,656` | searchSessionStore | - | local | `store/searchSessionStore.test.ts` | written: ui/SearchPage.kt clear/cancel |
| SRCH-03 | Scope chips (All, phone, online) | `s/SearchScreen.tsx:525,570,677` | searchSessionStore | - | unknown | none | written: ui/SearchPage.kt scope chips |
| SRCH-04 | Category chips | `s/SearchScreen.tsx:674`, `c/search/SearchCategories.tsx:8` | searchSessionStore | - | unknown | `c/search/SearchCategoryResults.test.ts` | written: ui/SearchPage.kt Scope chips (All, Songs, Artists, Albums, Library) |
| SRCH-05 | Recent search: run, remove, clear all | `s/SearchScreen.tsx:462-476` | searchHistoryStore | `luvlyrics-search-history` | local | none | written: ui/SearchPage.kt Recents |
| SRCH-06 | Mood shortcut search | `s/SearchScreen.tsx:92-97,490` | search | history | online | none | written: ui/SearchPage.kt DiscoverPage moods |
| SRCH-07 | Play top match | `s/SearchScreen.tsx:666-670` | playerStore | queue | online if not local | none | written: first result row plays |
| SRCH-08 | Play phone result | `s/SearchScreen.tsx:534` | playerStore | queue, play log | works offline | none | written: search/SearchSession.kt phone + data/PhoneMusic (only with permission already given) |
| SRCH-09 | Play online result; long press = play next | `s/SearchScreen.tsx:593-594` | StreamService | queue | routes to Connect/LuvLink; needs network | `services/stream/StreamService.test.ts` | written: row tap plays; long press menu has Play next |
| SRCH-10 | Open artist from results | `s/SearchScreen.tsx:548` | Browse | - | online | none | written: artist rows in ui/SearchPage.kt |
| SRCH-11 | Retry failed online search | `s/SearchScreen.tsx:581` | hybrid search | - | "Try again" | `services/search/hybrid/hedge.test.ts` | written: ui/SearchPage.kt Try again |
| SRCH-12 | Category results: retry, open local artist/album/playlist, load more | `c/search/SearchCategoryResults.tsx:52-95` | hybrid search | - | retry message offline | `c/search/SearchCategoryResults.test.ts` | written: ui/SearchPage.kt Answers, search/SearchSession.kt mine, data/Shelves.kt: own playlists, artists, albums and songs with the letter that finds them; load more; retry. ShelvesTest, SearchSessionTest |
| SRCH-13 | Voice: hold or tap to talk, cancel | `c/VoiceMicButton.tsx:197-198`, `c/search/VoiceField.tsx:86-125` | voiceSearchStore, VoiceInput module | - | mic permission asked on first press; specific errors | `store/voiceSearchStore.test.ts`, `utils/voiceErrors.test.ts` | written: ui/VoiceSheet.kt MicKey: a tap listens until a pause, held down it listens until the finger lifts; cancel by closing at any moment; no permission, no recogniser, no network, unknown language each say what to do. Real speech: needs owner |
| SRCH-14 | Voice card: play, play next, download, choose other match, dismiss | `c/VoiceSearchCard.tsx:193-259` | voiceSearchStore | queue or download | library matches work offline | `utils/voiceIntentParser.test.ts` | written: ui/VoiceSheet.kt Found, voice/Allegra.kt Card and Picks: play, play next, download, add to playlist, ask again, up to three other matches. EarsTest |
| SRCH-15 | Voice transport words (next, stop, ...) | `src/hooks/useVoiceCommands.ts:120-175` | playbackIntents | playback | routed to Connect/LuvLink | `utils/voiceIntentParser.test.ts`, `connectRouting.test.ts` | written: voice/Order.kt, voice/Allegra.kt |
| SRCH-16 | Scan a code entry | `s/SearchScreen.tsx:637` | navigation | - | camera permission | none | written: ui/ScanPage.kt |
| SRCH-17 | Scan: camera, torch, choose photo, close | `s/ScanCodeScreen.tsx:146-175` | ScanCode | - | "Allow camera" or "Open settings"; photo fallback | `services/share/scanFlow.test.ts` | written: ui/ScanPage.kt |
| SRCH-18 | Scan result: save, open, scan another | `c/share/ScanResultCard.tsx:69-74` | services/share | library save | lookup needs network | `services/share/scanResolve.test.ts` | written: ui/ScanPage.kt |
| SRCH-19 | Local performance trace: show, clear, dump | `s/SearchScreen.tsx:630,690-691` | performanceTrace | memory only | local | `services/performanceTrace.test.ts` | left out: perf trace |

### 5.3 Library and media

| ID | Action | file:line | Owner | Effect | Offline/denied | Test | Status |
|---|---|---|---|---|---|---|---|
| LIB-01 | Play song from Library | `s/LibraryScreen.tsx:90` | playerStore, songsStore | queue, play count | offline | `s/libraryCollections.test.ts` | written: ui/Pages.kt LibraryPage; play/Player.kt play |
| LIB-02 | Sort songs | `s/LibraryScreen.tsx:86,139` | Library | `v6-library-sort` | local | `c/library/libraryShape.test.ts` | written: data/Sorting.kt; ui/Pages.kt order() (recently added, title, artist; remembered) |
| LIB-03 | Swipe or tap Library tabs | `s/LibraryScreen.tsx:131` | SwipePager | - | local | `ui/pagerPhysics.test.ts` | written: ui/LibraryPage.kt HorizontalPager: the finger pulls the next shelf in, the nearer chip is lit; tabs tap too |
| LIB-04 | Search within Library, clear, close | `s/LibraryScreen.tsx:128-132` | Library | - | local | none | written: ui/Pages.kt LibraryPage search button opens Search with Library scope |
| LIB-05 | Open album or artist collection, back | `s/LibraryScreen.tsx:107,112,126` | Library | - | local | none | written: ui/Pages.kt PlacePage album/artist, back |
| LIB-06 | Downloads button, overflow menu: create, import, Blends, add phone songs, hidden songs | `s/LibraryScreen.tsx:127,143-147` | navigation | - | unknown | none | written: ui/Pages.kt LibraryPage (Downloads, On this phone, Hidden songs line); Create sheet has import and Blends |
| LIB-07 | Add music files from this phone (select, select all, search, import) | `s/SettingsScreen.tsx:447,510-555` | songsStore | song rows | READ_MEDIA_AUDIO; denied path unknown | none | written: ui/MorePages.kt PhonePage: search, select, select all, add several; not run on a device |
| LIB-08 | Hide song / view hidden / unhide | `c/player/MiniSongMenu.tsx:159`, `s/SettingsScreen.tsx:450,580-587` | songsStore | `songs.is_hidden` | local | none | written: ui/Sheets.kt SongMenu hide / show again; ui/Pages.kt Hidden songs line (page was unreachable before) |
| LIB-09 | Delete song (and files) | `c/player/MiniSongMenu.tsx:160`, `src/database/queries.ts:351-360` | songsStore | row and files removed | local | none | written: ui/VersionSheet.kt DeleteSong; data/Library.kt forget. Phone-owned files need Android 10+; PhonePage refresh needs one line in MorePages.kt |
| LIB-10 | Edit title and artist | `c/player/MiniSongMenu.tsx:157`, `c/LibraryEditModal.tsx:38-59` | songsStore | song row | local | none | written: ui/Sheets.kt EditSong with Undo; data/Library.kt rename: the catalog never writes over a given name |
| LIB-11 | Cover from photos, online search, recent, remove | `c/player/MiniSongMenu.tsx:149-151,187`, `c/library/useSongActions.tsx:194` | songsStore | cover uri | online search needs network | `services/covers/CoverArtResolver.test.ts` | written: ui/VersionSheet.kt CoverPick: photos, chosen before (data/Covers.kt recent), found online as covers, original again, Undo |
| LIB-12 | Cover search screen: query, clear, pick | `s/CoverArtSearchScreen.tsx:67-92` | caller | cover uri | needs network | none | written: ui/VersionSheet.kt CoverPick search field (select all/clear by keyboard), tap to pick |
| LIB-13 | Another language or version (search, replace) | `c/SongVersionSearchModal.tsx:103-131` | DownloadManager | replaces audio | needs network | none | written: ui/VersionSheet.kt Versions with Undo; data/Library.kt replace; data/Downloads.kt swap, unswap |
| LIB-14 | Like / unlike (heart); tap while saving cancels | `c/NowPlayingControls.tsx:489-493` | songsStore, onlineLibraryStore | is_liked or `liked_online_songs`, outbox | queued in outbox offline | `hooks/isSongLikedNow.test.ts`, `services/sync/onlineLike.test.ts` | written: ui/Sheets.kt SongMenu heart with Undo at the same place; data/Library.kt toggleLike (instant, nothing to cancel) |
| LIB-15 | "Saved in": open, toggle playlists, Done or Cancel | `c/SavedInSheet.tsx:139-240`, `c/MiniPlayer.tsx:882` | savedInStore | diff to playlist tables | unknown | `services/savedIn.test.ts`, `services/savedInChanges.test.ts` | written: ui/Sheets.kt SaveTo: one touch adds, the cover flies into the message with Undo; a touch on a ticked list takes out |
| LIB-16 | Saved-in: new playlist, find, sort, retry, download row | `c/SavedInSheet.tsx:62,251-298` | playlistStore | playlist row | retry on load failure | `c/savedInSheet.test.ts` | written: ui/Sheets.kt SaveTo: new, find, sort (Recent, Name, Most songs, remembered), keep on this phone; the list is local, so nothing to retry |
| LIB-17 | Create playlist | `c/CreatePlaylistModal.tsx:79-97` | playlistStore | playlists row, outbox | offline, syncs later | none | written: ui/Sheets.kt NewPlaylist |
| LIB-18 | Add library songs to playlist (select, grid/list, search, done) | `c/AddToPlaylistModal.tsx:119-222` | playlistStore | playlist_songs | local | none | written: ui/PlaylistTools.kt AddSongs: library and catalog search, list or grid, tap to add or take out |
| LIB-19 | Pick playlist modal: choose, create, search, library only | `c/PlaylistSelectionModal.tsx:55-122` | playlistStore | playlist row / membership | local | none | written: ui/Sheets.kt SaveTo (choose, create, find) |
| LIB-20 | Playlists: open, grid/list toggle, back, create | `s/PlaylistsScreen.tsx:80,179,204,225,237` | playlistStore | `v6-playlists-layout` | local | `s/playlistsView.test.ts`, `s/PlaylistsScreen.layout.test.ts` | written: ui/LibraryPage.kt grid or list for every shelf, remembered; open, menu and create on the same page |
| LIB-21 | Playlists menu and long-press: rename, delete | `s/PlaylistsScreen.tsx:186,226,238,259-268` | playlistStore | row, outbox | default and generated are protected | `store/playlistStore.remove.test.ts` | written: ui/Sheets.kt PlaylistMenu rename, delete with undo |
| LIB-22 | Playlist: play/pause, shuffle, tap song | `s/PlaylistDetailScreen.tsx:354,400,413,461` | playerStore | queue | downloaded songs offline | none | written: ui/Pages.kt Songs play, shuffle, tap |
| LIB-23 | Playlist: sort | `s/PlaylistDetailScreen.tsx:396,474,601` | screen | `playlist_sort_<id>` | local | none | written: ui/Pages.kt Songs sort: your order, recently added, title, artist (remembered per list) |
| LIB-24 | Playlist: find in playlist, cancel, back to top | `s/PlaylistDetailScreen.tsx:437,561-583` | screen | - | local | `c/playlist/findReveal.test.ts` | written: ui/Pages.kt Songs find in list |
| LIB-25 | Playlist: reorder (edit mode, drag, done) | `s/PlaylistDetailScreen.tsx:470,544-546,589`, `c/PlaylistItem.tsx:90-101` | playlistStore | `playlist_item_order` | local, syncs later | `c/playlist/playlistReorder.test.ts` | written: ui/Carry.kt, ui/Pages.kt Grip: the row lies under the finger, the list runs on near its edges, holding the handle no longer opens the menu (only in "Your order", not while searching). DragTest |
| LIB-26 | Playlist: remove song with Undo | `s/PlaylistDetailScreen.tsx:265`, `c/PlaylistItem.tsx:125` | playlistStore | membership | local | `utils/playlistUndoOrder.test.ts` | written: ui/Sheets.kt SongMenu remove from playlist with undo |
| LIB-27 | Playlist: add songs, name and details | `s/PlaylistDetailScreen.tsx:406,467,472,587` | playlistStore | rows | unknown | none | written: ui/PlaylistTools.kt AddSongs; ui/Sheets.kt rename/details |
| LIB-28 | Playlist: cover from photos / reset to song covers | `s/PlaylistDetailScreen.tsx:590-591` | playlistStore | cover uri | photo picker | none | written: ui/Sheets.kt PlaylistMenu cover from photos / song covers; data/Covers.kt; data/Library.kt playlistCover (this phone only) |
| LIB-29 | Playlist: share | `s/PlaylistDetailScreen.tsx:457,588` | shareService | server share code | link needs account and network; else list | `services/share/share.test.ts` | written: ui/Sheets.kt PlaylistMenu share |
| LIB-30 | Playlist cover flip card: double tap, drag, deck scroll | `c/playlist/CoverFlipCard.tsx:152-228` | screen | - | local | `c/playlist/coverGesture.test.ts` | left out on purpose: a playlist opens as a hand of its own covers (ui/Hand.kt) that can be leafed through with one finger; a hidden double tap that turns the cover over would add a second meaning to the same picture |
| LIB-31 | Playlist row actions (long press or overflow) | `c/PlaylistItem.tsx:89-90,131`, `s/PlaylistDetailScreen.tsx:346` | useSongActions | per action | unknown | `c/player/songActionRows.test.ts` | written: ui/Rows.kt SongRow long press/more; ui/Sheets.kt SongMenu |
| LIB-32 | Retry playlist load | `s/PlaylistDetailScreen.tsx:388,446,484,488` | screen | - | saved songs stay | none | written: playlists are read from the local database, nothing to retry |
| LIB-33 | Saved Quick picks: open, remove | `c/library/SavedQuickPicks.tsx:18-20` | quickPicksStore | `generated_playlists` row | online to refresh | `store/quickPicksStore.test.ts`, `database/generatedPlaylistQueries.test.ts` | written: ui/Pages.kt saveMix saves Quick picks / a mix as a playlist; open and delete like any playlist |
| LIB-34 | Share sheet: link, picture, copy, list | `c/share/ShareSheet.tsx:99-110` | services/share | cache file, clipboard | link may need network | `services/share/codeCard.test.ts` | written: ui share sheet (Sheet.Share), existing |
| LIB-35 | Shared playlist: play, shuffle, save a copy, retry, back | `s/SharedPlaylistScreen.tsx:76-115` | shareService | playlist copy | needs network; retry | `services/share/sharedCache.test.ts` | written: ui/MorePages.kt SharedPage, existing |
| LIB-36 | Share the audio file | `c/player/MiniSongMenu.tsx:148`, `c/library/useSongActions.tsx:122` | useSongActions | temp cache file | local files only | none | written: ui/VersionSheet.kt shareAudio (downloaded and phone songs) |
| LIB-37 | Choose Spotify/file import: pick file | `s/ImportScreen.tsx:51,64-99` | fileImportStore | `allegra-import.db` | picker cancel | `services/import/importFile.test.ts` | written: ui/ImportPage.kt + data/ImportFile.kt: any file name and way of writing, hostile files only refused. ImportFileTest |
| LIB-38 | Import: select liked and playlists, run, review results | `s/ImportScreen.tsx:99-131` | fileImportStore | library/account rows | needs network to match | `services/import/importFile.test.ts` | written: ui/ImportPage.kt: tiles that grow into their pages, ticks a screen reader and a keyboard can use, covers landing while songs are found |
| LIB-39 | Spotify sync: connect, reconnect, select, select all, transfer, pause, refresh | `c/import/SpotifySyncPanel.tsx:104-379` | account API | server transfer job | sign-in required; needs network | `c/import/SpotifySyncPanel.test.ts`, `services/spotify/spotifyApi.test.ts` | written: ui/ImportPage.kt spotifyFlow, existing |
| LIB-40 | Spotify: daily sync switch, disconnect | `c/import/SpotifySyncPanel.tsx:372-374` | account API | server setting | needs network | `c/import/SpotifySyncPanel.test.ts` | written: ui/ImportPage.kt spotifyFlow, existing |
| LIB-41 | Export library to file | `s/SettingsScreen.tsx:448` | utils/exportImport | backup JSON | offline | `utils/exportImport.test.ts` | written: ui/SettingsPages.kt backup, existing |
| LIB-42 | Import a backup | `s/SettingsScreen.tsx:449` | utils/exportImport | DB rows | offline | `utils/exportImport.test.ts` | written: ui/SettingsPages.kt restore, existing |
| LIB-43 | Settings destructive confirmations (two) | `s/SettingsScreen.tsx:455,475` | Settings | data cleared (exact target unknown) | local | none | written: Sheet.Ask confirms, existing |
| LIB-44 | Stats: range chips, share, open artist/song, see all, past weeks | `s/ListeningStatsScreen.tsx:81-120`, `c/stats/RankedRows.tsx:29-49`, `c/stats/StatsParts.tsx:120-226`, `c/stats/PastWeeks.tsx:27` | listen_log | share image | offline; read error with retry | `services/stats/listeningStats.test.ts` | written: ui/StatsPages.kt, existing |
| LIB-45 | Stats: keep counting switch, clear stats | `s/ListeningStatsScreen.tsx:133-134` | settings, listen_log | log cleared | local | `services/stats/statsWiring.test.ts` | written: ui/StatsPages.kt, existing |
| LIB-46 | Stats top and insights: share card, swipe cards, play | `s/StatsTopScreen.tsx:55-92`, `s/StatsInsightsScreen.tsx:54-73`, `c/stats/InsightPager.tsx` | screens | share image | retry on read error | `services/stats/statsPages.test.ts` | written: ui/Insights.kt: cards to leaf through (top song, top artist, when, new finds, biggest day), one sentence of the week (core/Week.kt), share card with covers and light |

### 5.4 Playback and lyrics

| ID | Action | file:line | Owner | Effect | Offline/denied | Test | Status |
|---|---|---|---|---|---|---|---|
| PLY-01 | Play/pause (mini, pill, full) | `c/MiniPlayer.tsx:187,903`, `c/PillPlayer.tsx:271`, `c/NowPlayingControls.tsx:538` | playerStore `requestPlayback` | native state | LuvLink then Connect routing first | `store/playerStore.test.ts`, `playback/playbackIntent.test.ts` | written: ui/PlayerSheet.kt PlayKey |
| PLY-02 | Next / previous buttons | `c/MiniPlayer.tsx:174,191`, `c/NowPlayingControls.tsx:532,542`, `c/NativeSkip.tsx:59` | skipControls, QueueEngine | queue cursor | previous restarts after 3 s | `services/player/skipControls.test.ts`, `store/playerStore.skipRules.test.ts` | written: ui/PlayerSheet.kt |
| PLY-03 | Swipe to skip (mini, pill, native) | `c/MiniPlayer.tsx:522-564`, `c/PillPlayer.tsx:174-181`, `c/NativeSwipeSkip.tsx:63` | skipControls | cursor | local queue offline | `playback/miniSwipe.test.ts`, `c/nativeSwipeSkip.test.ts`, Kotlin `playback/MiniSwipeTest.kt` | written: ui/PlayerSheet.kt MiniRow swipe |
| PLY-04 | Retry failed playback, show details | `c/player/PlaybackFailureNotice.tsx:22-27`, `c/PillPlayer.tsx:271` | recovery | reload | link refetch needs network | `playback/recovery.test.ts` | written: play/Mend.kt (Trouble, in words), ui/PlayerKeys.kt Halt: what happened, try again, next song or another version; mini player says it too |
| PLY-05 | Open player (tap or swipe up) | `c/MiniPlayer.tsx:97-107,856-877`, `c/PillPlayer.tsx:190-243` | player sheet | - | local | `navigation/playerTransition.test.ts` | written: ui/PlayerSheet.kt tap and drag up |
| PLY-06 | Pill long press: song menu; accessibility actions next/previous | `c/PillPlayer.tsx:243-244` | MiniSongMenu | - | local | `playback/miniPlayerLabel.test.ts` | written: ui/PlayerSheet.kt MiniRow long press + accessibility actions |
| PLY-07 | Seek: scrubber drag/tap, +-10 s accessibility | `c/TimelineScrubber.tsx:181-220`, `c/player/AppleSlider.tsx:74-97`, `c/NowPlayingControls.tsx:510` | useNowPlayingLogic | position; resume if was playing | LuvLink seek first | `playback/seekTarget.test.ts` | written: ui/PlayerSheet.kt Seek |
| PLY-08 | Mini scrubber seek | `c/MiniScrubber.tsx:105-123`, `c/PillPlayer.tsx:281` | playerStore | position | local | `playback/miniScrub.test.ts`, Kotlin `scrubber/ScrubberMathTest.kt` | written: ui/Scrub.kt, ui/PlayerSheet.kt MiniRow: sideways from the lower edge moves the time; spoken forward and back 10 seconds |
| PLY-09 | Close player by drag down / header | `s/NowPlayingScreen.tsx:208-307`, `c/NowPlayingHeader.tsx:50` | player sheet | - | local | `navigation/sheetClose.test.ts`, `navigation/sheetFollowsFinger.test.ts` | written: ui/PlayerSheet.kt drag and chevron |
| PLY-10 | Cover tap (full/card), double tap seek 5 s, swipe skip | `s/NowPlayingScreen.tsx:604-660` | settings, playerStore | cover setting | local | `c/player/coverStage.test.ts` | written: ui/PlayerSheet.kt: tap switches full and card, double tap 5 s, swipe skips |
| PLY-11 | Lyrics button: show/hide, triple tap highlight mode, long press sources | `c/NowPlayingControls.tsx:599-606` | settings | `lyricsHighlight` | unknown | `c/player/lyricsButtonTaps.test.ts` | written: ui/PlayerKeys.kt Foot: show/hide, three taps change word by word, hold opens other lyrics |
| PLY-12 | Swipe lyrics up/down | `s/NowPlayingScreen.tsx:259-288` | player | - | local | `navigation/lyricsGesture.test.ts` | written: ui/PlayerSheet.kt flick up/down |
| PLY-13 | Tap a lyric line to seek | `c/SynchronizedLyrics.tsx:220,234` | useNowPlayingLogic | position | LuvLink seek first | `playback/nativeLyricsPayload.test.ts` | written: ui/Words.kt |
| PLY-14 | Return to playing line | `c/SynchronizedLyrics.tsx:962-963`, `c/NativeSynchronizedLyrics.tsx:155-156` | lyrics view | - | local | `playback/lyricMotion.test.ts` | written: ui/Words.kt Back to the line |
| PLY-15 | Pause/resume auto-scroll of plain lyrics | `c/SynchronizedLyrics.tsx:949-950` | lyrics view | - | local | none | written: ui/Words.kt Stop scrolling |
| PLY-16 | Lyrics fullscreen enter/exit | `c/NowPlayingControls.tsx:466-470` | player | - | local | `c/player/fullscreenFooter.test.ts` | written: ui/Words.kt full screen button |
| PLY-17 | Retry lyrics view after error | `c/NowPlayingLyricsArea.tsx:310` | ErrorBoundary | - | local | none | written: ui/Words.kt Try again |
| PLY-18 | Lyrics source picker: choose result | `c/player/LyricsPicker.tsx:73` | lyricsPicker | lyrics saved for local songs | needs network | `services/lyrics/lyricsPicker.test.ts` | written: ui/MorePages.kt Choices |
| PLY-19 | Search lyrics: title/artist, preview, edit, apply, back | `c/LrcSearchModal.tsx:87-178` | LyricaService | lyrics row | "Couldn't search" alert | `services/LyricaService.test.ts` | written: ui/LyricsEditor.kt WordsSheet: song and artist can be corrected before looking, each result opens whole before it is used, back to the list, Undo after; correcting single words is one touch further in the editor |
| PLY-20 | Lyrics editor: fields, find, source, paste, transliteration, shift, undo, length, alignment, save/close | `s/LyricsEditorScreen.tsx:297-403` | LyricsEditor | songs and lyrics rows | editing offline; find needs network | `utils/lyricsEditing.test.ts`, `utils/timestampParser.test.ts` | written: ui/LyricsEditor.kt with core/Score.kt (tests: core/ScoreTest.kt): write, paste, find, Latin letters (core/Script.kt), side or middle, undo of every step, a time for each line by touching one button while the song plays, all lines earlier or later, source kept, original again; leaving keeps the work with Undo. The length field is left out on purpose: here the length is measured from the sound |
| PLY-21 | Automatic lyric fetch/upgrade and scan queue | `src/navigation/RootNavigator.tsx:50`, `src/services/lyricsScanWorker` | lyricsScanQueueStore | `lyrics_scan_jobs`, lyrics | resumes later (unconfirmed) | `services/lyricsScanWorker.test.ts`, `services/lyrics/lyricsUpgrade.test.ts` | written: data/WordsStore.kt |
| PLY-22 | Song menu: play next / add to queue | `c/player/MiniSongMenu.tsx:131-132` | QueueEngine | queue file | remote device if Connect active | `services/player/queueNext.test.ts` | written: ui/Sheets.kt SongMenu |
| PLY-23 | Song menu: add to playlist, up next, sleep timer | `c/player/MiniSongMenu.tsx:134,137-138` | savedInStore, player | - | local | `c/player/MiniSongMenu.test.ts` | written: SongMenu add to playlist/queue; sleep timer in player |
| PLY-24 | Song menu: start radio | `c/player/MiniSongMenu.tsx:135` | StreamService | queue | needs network | `services/player/playerMenuActions.test.ts` | written: ui/Sheets.kt SongMenu radio |
| PLY-25 | Go to artist / open album | `c/player/MiniSongMenu.tsx:136`, `c/NowPlayingControls.tsx:436,443` | Browse | - | online | none | written: ui/Sheets.kt SongMenu |
| PLY-26 | Shuffle upcoming; repeat this song | `c/player/MiniSongMenu.tsx:139-140` | playbackModesStore, engine | queue order | local | `utils/shuffle.test.ts`, Kotlin `playback/QueueMathTest.kt` | written: ui/PlayerSheet.kt, ui/Words.kt QueuePage |
| PLY-27 | Reload audio | `c/player/MiniSongMenu.tsx:141` | player | refetch link | needs network | none | written: play/PlayService.kt reload + ui/PlayerTools.kt; not run on a device |
| PLY-28 | Find/change lyrics, details and cover, ambient, luvLink, devices entries | `c/player/MiniSongMenu.tsx:142-146,152-153` | player | - | unknown | none | written: ui/PlayerTools.kt ToolsSheet: lyrics, cover, devices, LuvLink, ambient; details in the song menu |
| PLY-29 | Set as ringtone | `c/player/MiniSongMenu.tsx:147`, `J/modules/MainPlayerModule.kt:245-281` | MainPlayer | MediaStore ringtone | needs WRITE_SETTINGS grant | none | written: ui/PlayerTools.kt ringtone; needs WRITE_SETTINGS manifest line; not run on a device |
| PLY-30 | Audio output switcher; equalizer | `c/player/MiniSongMenu.tsx:154-155`, `c/NowPlayingControls.tsx:577` | MainPlayer | system UI | notice if none | none | written: ui/PlayerTools.kt output and equalizer; vendor behaviour not verified |
| PLY-31 | Tempo and pitch steppers, reset | `c/player/PlayerExtras.tsx:67-87` | playbackModesStore | engine parameters | local | none | written: ui/PlayerTools.kt Step |
| PLY-32 | Sleep timer: choose, turn off | `c/player/PlayerSheet.tsx:50-52`, `c/NowPlayingControls.tsx:590` | sleepTimerStore | pauses playback | local | `store/sleepTimerStore.test.ts` | written: Sheet.Sleep |
| PLY-33 | System volume slider | `J/modules/MainPlayerModule.kt:136-138` | system | stream volume | local | none | written: ui/PlayerTools.kt Phone volume |
| PLY-34 | Ambient mode exit | `c/player/AmbientMode.tsx:37` | player | - | local | none | written: ui/PlayerTools.kt Ambient |
| PLY-35 | Up next: open (swipe or button), close | `c/player/UpNextPanel.tsx:245-266`, `c/NowPlayingControls.tsx:571` | player | - | local | `c/player/upNextGlass.test.ts` | written: button, flick up on the player, drag down to close |
| PLY-36 | Up next: play a row, drag to move | `c/player/UpNextPanel.tsx:106-170`, `c/player/NativeQueueList.tsx:65-66` | QueueEngine | queue file | tag guards stale edits | `c/player/nativeQueuePayload.test.ts`, `playback/nativeQueue.test.ts` | written: ui/Words.kt QueuePage |
| PLY-37 | Up next: shuffle, Familiar/Discover menu | `c/player/UpNextPanel.tsx:419-442`, `c/player/QueueMixMenu.tsx:36-44` | player | queue order | Discover needs network (unconfirmed) | `c/player/queueMix.test.ts` | written: ui/UpNext.kt shuffle, Familiar, Discover, Autoplay, Clear; play/QueueMix.kt |
| PLY-38 | Edit lyrics / change cover from details | `c/player/PlayerExtras.tsx:47-48`, `s/NowPlayingScreen.tsx:928,1030` | player | cover, lyrics | local songs | none | written: lyrics and cover from the player tools and the song menu; a new cover or name shows at once in the player, the queue and the notification while the sound goes on (Player.renew) |
| PLY-39 | YouTube video preview: open, play/pause, expand, close | `c/MiniPlayer.tsx:840-846`, `c/YtMiniPlayer.tsx:122-141` | YtMiniPlayer | - | needs user API key and network | none | left out: YouTube preview, outside this catalog |
| PLY-40 | Resume lyrics pill | `c/LyricsResumePill.tsx:22` | caller | - | local | none | written: ui/Words.kt Back to the line |
| PLY-41 | Automatic: advance, queue-low refill, stall reload, resume after network returns, queue restore | `J/services/PlaybackService.kt:74-253`, `J/playback/QueueEngine.kt:518` | service | queue file | resume on validated network | Kotlin `playback/ResumeOnlineTest.kt`, `QueueStoreTest.kt`, `CutoffGuardTest.kt` | written: advance, refill, restore; play/Mend.kt: a stall of 14 s is loaded again, then fetched afresh, then said; music stopped by the network goes on when it is back (10 minutes); MendTest |

### 5.5 Downloads and jobs

| ID | Action | file:line | Owner | Effect | Offline/denied | Test | Status |
|---|---|---|---|---|---|---|---|
| DL-01 | Download a song (row ring, tap pause/resume, retry) | `c/stream/DownloadButton.tsx:137` | downloadQueueStore, DownloadWorker | `files/music/<id>/`, song row, download_jobs | retry on failure; network behaviour of worker unknown | `services/DownloadManager.test.ts`, `utils/downloadState.test.ts` | written: data/Downloads.kt pause, retry (goes on from what arrived), pauseAll, resumeAll; ui/Rows.kt DownloadKey ring in every row; ui/MorePages.kt; ui/Sheets.kt. Real pausing in the middle of a file: needs a device |
| DL-02 | Background download processing (2 at a time) | `c/BackgroundDownloader.tsx` | downloadQueueStore | rows | continues in WorkManager | `c/BackgroundDownloader.test.ts`, Kotlin `workers/ProgressBusTest.kt` | written: data/Downloads.kt worker queue, existing |
| DL-03 | Recover finished downloads after process death | `App.tsx:167-170` | DownloadReceipt | row added once | local | `services/downloadReceipts.test.ts`, Kotlin `workers/DownloadReceiptTest.kt` | written: data/Downloads.kt job table requeue, existing |
| DL-04 | Downloads list: retry, remove, clear saved, close | `c/DownloadQueueModal.tsx:65-118` | downloadQueueStore | queue rows | unknown | `store/downloadQueueRemoveFinished.test.ts` | written: ui/MorePages.kt DownloadsPage, existing |
| DL-05 | Download/remove offline playlist, download the rest | `c/playlist/OfflineControl.tsx:82-94` | offline playlists | rows and files | unknown | `services/offlinePlaylistPlan.test.ts`, `database/offlinePlaylistQueries.test.ts` | written: ui/Pages.kt DownloadAll, PlaylistMenu keep/stop offline; data/Downloads.kt now fetches songs added to kept playlists |
| DL-06 | Download whole album | `c/stream/CatalogDownloadButton.tsx:99` | downloadQueueStore | queue | disabled when unavailable | `services/stream/albumDownload.test.ts`, `utils/catalogAlbumDownload.test.ts` | written: ui/Pages.kt album page DownloadAll |
| DL-07 | Add list: paste songs, find, swap match, skip, edit, pick playlist, save all | `c/stream/AddListSheet.tsx:114-199` | StreamService search, queue | queue, playlist | needs network | `services/stream/songList.test.ts` | written: ui/ImportPage.kt From.List; ui/ListFlow.kt; data/SongList.kt |
| DL-08 | Choose/change downloads folder | `c/settings/DownloadsFolderRows.tsx:57-77` | settingsStore, SAF | persisted URI grant | picker cancel returns null | `services/folder/libraryFolder.test.ts` | written: ui/SettingsPages.kt folder choose, existing |
| DL-09 | Copy library to folder; stop using folder | `c/settings/DownloadsFolderRows.tsx:79-83` | libraryFolder | SAF files | folder grant may be lost | `services/folder/libraryFolder.test.ts`, Kotlin `saf/Id3Test.kt` | written: ui/SettingsPages.kt copy all / stop copying, existing |
| DL-10 | Luvs "download all" from vault | `c/LuvsVaultModal.tsx:115` | downloadQueueStore | queue | needs network | none | written: ui/LuvsVault.kt "Download all", with what is still coming |
| DL-11 | Song cache limit and clear | `c/settings/SongCacheSettings.tsx:47-49` | StreamCache | `stream_cache` prefs | current song kept | Kotlin `playback/CacheBudgetTest.kt` | written: ui/SettingsPages.kt cache limit and clear, existing |
| DL-12 | Background cover and catalog backfill | `src/hooks/useCoverArtBackfill.ts`, `src/services/sync/catalogBackfill.ts` | jobs | cover, origin columns | retried later | `services/sync/catalogBackfill.test.ts` | written: data/CoverFill.kt, started from App.start: missing pictures of saved, imported and downloaded songs, 40 a run, again after a week. CoverFillTest |

### 5.6 Stream, Luvs and radio

| ID | Action | file:line | Owner | Effect | Offline/denied | Test | Status |
|---|---|---|---|---|---|---|---|
| STR-01 | Pull to refresh Stream | `s/StreamScreen.tsx:491` | homeFeed, feedCache | `stream-feed-cache-v1` | keeps cached page | `services/stream/feedCache.test.ts`, `services/stream/homeFeed.test.ts` | written: ui/Pages.kt StreamPage pull to refresh + accessibility action |
| STR-02 | Mood chip: load, retry, clear | `s/StreamScreen.tsx:217-300,398,455`, `c/stream/StreamHome.tsx:61` | moodMix | - | "Try again" | `services/stream/moodMix.test.ts` | written: ui/Pages.kt mood chips by the hour open a mix page (retry and other songs there) |
| STR-03 | Recent: Songs/Playlists switch and swipe | `c/stream/RecentShelf.tsx:26,90-98`, `s/StreamScreen.tsx:419,470` | Stream | - | local | `c/stream/recentSwipe.test.ts`, `services/stream/recentItems.test.ts` | written: ui/Recent.kt one track for Songs and Playlists, switch and swipe move together |
| STR-04 | Recent: play, long press play next, open playlist | `s/StreamScreen.tsx:422-424` | StreamService | queue | stream items need network | `c/stream/shortcutGrid.test.ts` | written: ui/Pages.kt StreamPage quick grid, existing |
| STR-05 | Quick picks: play, long press, save, open as playlist | `c/stream/StreamHome.tsx:116-146`, `s/StreamScreen.tsx:429`, `s/QuickPicksScreen.tsx:12` | StreamService, quickPicksStore | queue; saved picks | refresh needs network | `services/stream/liveQuickPicks.test.ts` | written: ui/Pages.kt quick picks play, menu, open, save as playlist |
| STR-06 | Open mix; mix actions play/shuffle/open | `s/StreamScreen.tsx:435,505-509` | Browse | - | unknown | none | written: ui/Pages.kt Mix page play/shuffle |
| STR-07 | Mix page: shuffle, play, row | `s/MixScreen.tsx:37-43` | playerStore | queue | stream mixes need network | none | written: ui/Pages.kt Mix page |
| STR-08 | Shelf items: open, play, long-press actions, more | `c/browse/BrowseShelf.tsx:36-111`, `s/StreamScreen.tsx:401,437-441` | browsePlay | queue | needs network | `services/ytmusic/browse.test.ts`, `services/stream/homePagination.test.ts` | written: ui/Pages.kt shelves, existing |
| STR-09 | Streamed-song action sheet | `c/stream/useStreamSongActions.tsx`, `c/stream/StreamItems.tsx:59` | StreamService | per action | unknown | `c/stream/trackRowPayload.test.ts` | written: ui/Sheets.kt SongMenu |
| STR-10 | Collection page: back, shuffle, play, row | `s/CollectionScreen.tsx:61-75` | browsePlay | queue | needs network | none | written: ui/Pages.kt Songs, existing |
| STR-11 | Live collection: play, shuffle, save/remove, refresh | `c/stream/DiscoveryCollection.tsx:31-43`, `s/CatalogAlbumScreen.tsx:33` | quickPicksStore, StreamService | saved flag | needs network | none | written: ui/Pages.kt "Find other songs" on moods and Made for you asks again (data/Discover.kt ask), old songs go to the end; play, shuffle, save as playlist |
| STR-12 | Artist page: back, play, radio, shuffle, follow, about, sections | `s/ArtistScreen.tsx:104-161` | followedArtistsStore | `luvlyrics-followed-artists` | retry on failure | none | written: ui/Pages.kt ArtistScreen (shuffle and radio added) |
| STR-13 | Artist releases: filter, open, play, retry, back | `s/ArtistReleasesScreen.tsx:73-92` | browse | - | "Try again" | `services/ytmusic/artistReleases.test.ts` | written: ui/Pages.kt ReleasesScreen by year, open, retry. No Albums or Singles filter: the server joins both lists before it answers (apps/api catalog.ts getArtist) and sends no kind, so a filter would be a guess |
| STR-14 | Luvs: swipe lanes and depth, tap play/pause, double tap like | `c/luvs/TasteExplorer.tsx:190-255`, `s/LuvsScreen.tsx:460-461` | luvsBufferManager, LuvsPlayer | feed, taste | needs network | `services/luvsLanes.test.ts`, `c/luvs/luvsMotion.test.ts`, Kotlin `modules/LuvsWarmPoolTest.kt` | written: ui/LuvsPage.kt, luvs/ lanes, play and like |
| STR-15 | Luvs: lane rail, fresh lanes | `c/luvs/LaneRail.tsx:24-42`, `s/LuvsScreen.tsx:438,450` | luvsLanes | - | needs network | `services/luvsTaste.test.ts` | written: luvs/ lane rail and fresh lanes |
| STR-16 | Luvs: like, save (retry), full song, add to playlist, seek | `s/LuvsScreen.tsx:485-502`, `c/luvs/LuvControls.tsx:222` | luvsStore/vault, queue | vault, downloads | save needs network | none | written: like, keep, full song, add to playlist, seek |
| STR-17 | Luvs vault: open, remove | `s/LuvsScreen.tsx:441`, `c/LuvsVaultModal.tsx:72` | Kotlin LuvsPrefs | `luvs_prefs` | local | none | written: ui/LuvsVault.kt |
| STR-18 | Song language picker | `c/LanguagePickerModal.tsx:58-76`, `s/SettingsScreen.tsx:423` | luvsPreferencesStore | `@reels_preferences` | local | none | written: languages in Settings and Luvs |
| STR-19 | World Cup shelf: open, continue, AI cup, mix (WIP) | `c/stream/WorldCupShelf.tsx:43-46` | worldCup service | - | needs network | none | written: ui/Pages.kt CupCard goes on with the Cup in play, from the account or this phone, with the two songs that meet next; votes shelf. No AI card |
| STR-20 | World Cup: create, sign in, start, reshuffle, replace, listen, vote, undo, restart, bracket, export, archive (WIP) | `s/WorldCupScreen.tsx:119-219` | worldCup service | server cup; exported playlist | sign-in and network required | none | written: ui/WorldCupPage.kt |

### 5.7 Social and devices

| ID | Action | file:line | Owner | Effect | Offline/denied | Test | Status |
|---|---|---|---|---|---|---|---|
| SOC-01 | Sign in, age/terms consent, cancel | `c/settings/AllegraAccountSettings.tsx:130`, `c/settings/AccountConsentSheet.tsx:15-30` | AccountProvider | tokens, `allegra-consent-pending` | cancel leaves signed out; needs network | `services/account/signInFlow.test.ts` | written: sign-in with age and terms consent; needs owner to sign in |
| SOC-02 | Sign out | `c/settings/AllegraAccountSettings.tsx:124` | AccountProvider | tokens cleared | unknown | none | written: App.signOut |
| SOC-03 | First sync choice: merge, account, phone | `c/settings/AllegraAccountSettings.tsx:105-107` | LibrarySync | account binding; downloads kept | needs network | `services/sync/plan.test.ts`, `services/sync/LibrarySync.test.ts` | written: JoinSheet, Library.join |
| SOC-04 | Sync now / retry sync | `c/settings/AllegraAccountSettings.tsx:116` | LibrarySync | pull and outbox flush | ops stay queued | `services/sync/playOutbox.test.ts`, `database/syncQueries.test.ts` | written: sync now, retry |
| SOC-05 | Open device picker | `c/connect/ConnectDropdown.tsx:18`, `c/NowPlayingHeader.tsx:54-60`, `c/settings/AllegraAccountSettings.tsx:123` | ConnectProvider | - | sign-in prompt `ConnectDeviceSheet.tsx:82` | `c/connect/ConnectDropdown.behavior.test.tsx` | written: ui/DevicesSheet.kt |
| SOC-06 | Transfer playback to a device; rename this phone | `c/connect/ConnectDeviceSheet.tsx:127-159` | ConnectProvider | device name key | needs network | `c/connect/ConnectDropdown.test.ts` | written: live/Session.kt move, rename |
| SOC-07 | Remote player: play/pause, skip, like, lyrics, seek, volume, drag close | `c/connect/ConnectRemotePlayer.tsx:220-361` | Convex session | remote commands | waiting state `:455` | `services/connect/songMatcher.test.ts` | written: the ordinary player drives the other device |
| SOC-08 | Remote mini player toggle | `c/connect/ConnectMiniPlayer.tsx:64` | session | command | unknown | none | written: the ordinary mini player drives the other device |
| SOC-09 | Remote queue: shuffle, repeat, clear, play, move to next, remove | `c/connect/ConnectRemotePlayer.tsx:376-440` | session | remote queue | needs network | none | written: the ordinary queue drives the other device |
| SOC-10 | Pick while another device plays; "Play on this phone?" yes/no | `c/connect/ConnectNoticeHost.tsx:42-50` | pickRouter | local or remote | offline device falls back with notice | `services/connect/pickRouter.test.ts`, `connectRouting.test.ts` | written: plays there; falls back here with a notice when it is offline |
| SOC-11 | LuvLink: sign in, start, join by code, leave/end | `c/luvLink/LuvLinkPanel.tsx:90-101,170`, `s/LuvLinkScreen.tsx:16` | luvLinkStore, client | room, presence token | sign-in to start; needs network | `services/luvLink/sync.test.ts` | written: ui/LuvLinkPage.kt |
| SOC-12 | LuvLink: share or copy invite | `c/luvLink/LuvLinkPanel.tsx:120` | panel | clipboard | disabled with no URL | none | written: share and copy invite |
| SOC-13 | LuvLink: own device/speaker mode, pause shared speaker, make speaker, control permission | `c/luvLink/LuvLinkPanel.tsx:124-135` | room server | room state | needs network | `services/luvLink/sync.test.ts` | written: live/LinkRoom.kt |
| SOC-14 | LuvLink queue: add current, play, move up, remove | `c/luvLink/LuvLinkPanel.tsx:141-149` | room server | room queue | disabled when busy or no control | `services/luvLink/sync.test.ts` | written: room queue |
| SOC-15 | LuvLink taste sharing, room picks refresh and add | `c/luvLink/LuvLinkPanel.tsx:156-164` | room server | member flag | needs network | none | written: taste sharing and picks |
| SOC-16 | Host: approve or decline join request | `c/luvLink/LuvLinkHost.tsx:73-76` | luvLinkStore | membership | needs network | none | left out: LuvLink has no join approval on the server; Echo rooms have it |
| SOC-17 | Echo room: name, create, join, auto-approve, cancel | `c/luvLink/LuvLinkLegacyPanel.tsx:84-119` | legacy client | `luvlyrics-listen-together` | needs socket | `services/luvLink/legacy/client.test.ts`, `services/luvLink/legacy/codec.test.ts` | written: ui/EchoPage.kt |
| SOC-18 | Echo room: copy/share code, approve, block, suggestions, make host, remove, resync, leave | `c/luvLink/LuvLinkLegacyPanel.tsx:161-243` | legacy client | blocked list | reconnect on resync | `services/luvLink/legacy/sync.test.ts` | written, with one limit said in the room: Echo Music plays by YouTube Music id. The old app asked YouTube Music itself for that id (`findSeedVideoId`); this app talks only to Allegra's API, which has no route that gives one, and asking YouTube Music would send song titles to a new service. So songs that start in Echo Music play here (found by name), songs that start here play for LuvLyrics friends, and the host reads that Echo Music may not find them |
| SOC-19 | LuvLink settings entry | `c/settings/LuvLinkSettings.tsx:19` | navigation | - | local | none | written: Profile and Create |
| SOC-20 | Blends list: sign in, consent, open | `s/BlendsScreen.tsx:82-108` | blendApi | - | sign-in and network | none | written: Blends list |
| SOC-21 | Blend join: consent, accept, retry | `s/BlendJoinScreen.tsx:58-61` | blendApi | membership; pending key removed | retry; sign-in | none | written: Blend join |
| SOC-22 | Blend: retry, sign in, play, shuffle, row, refresh, member filter | `s/BlendScreen.tsx:144-254` | blendApi | queue | "Couldn't refresh" retry | `services/blend/staleRefresh.test.ts` | written: Blend page |
| SOC-23 | Blend: invite, leave (confirm) | `s/BlendScreen.tsx:121,202-208,265`, `c/blend/BlendParts.tsx:96-105` | blendApi | membership | alert on failure | `c/blend/BlendScreen.confirmation.test.ts` | written: invite and leave |
| SOC-24 | Blend story and reveal: watch, tap, hold, play, close, skip, invite | `s/BlendScreen.tsx:221,268`, `c/blend/BlendStoryPlayer.tsx:205-339`, `c/blend/BlendStage.tsx:222-229` | BlendScreen | `blend-revealed:...` | unknown | none | written: Blend story |
| SOC-25 | ListenBrainz: token, connect, send switch, disconnect | `c/settings/ListenbrainzSettings.tsx:52-73` | listenbrainzSync | SecureStore, queue table | queued and backed off; 401 asks for token | `services/listenbrainz/listenbrainz.test.ts` | written: brainz/ListenBrainz.kt |
| SOC-26 | Automatic: listen tracking, presence, sync | `src/services/sync/listenTracker.ts`, `ConnectProvider.tsx:187-388` | tracker | listen_log, outbox | local log offline | `services/sync/listenTracker.test.ts` | written: listen tracking, presence, sync |

### 5.8 Native extensions and system entry points

| ID | Action | file:line | Owner | Effect | Offline/denied | Test | Status |
|---|---|---|---|---|---|---|---|
| NAT-01 | Notification / lock screen / Bluetooth play, pause, seek | `J/services/PlaybackService.kt:328-340` | MediaSession | player state | works without JS | none | written: play/PlayService.kt MediaSession |
| NAT-02 | Notification / Bluetooth next, previous | `J/services/QueueForwardingPlayer.kt:12-44` | QueueEngine | cursor | works without JS | Kotlin `playback/QueueMathTest.kt` | written: play/PlayService.kt transport commands |
| NAT-03 | Swipe app away: save, pause, stop service | `J/services/PlaybackService.kt:350-358` | service | queue file | - | none | written: play/PlayService.kt onTaskRemoved, Player persist |
| NAT-04 | Becoming noisy / audio focus loss | `J/services/PlaybackService.kt:264-307` | ExoPlayer | pause or suppress | - | `playback/playbackStatus.test.ts` | written: play/PlayService.kt audio attributes, becoming noisy |
| NAT-05 | Widget play/pause, next, previous | `src/widget/widgetTaskHandler.tsx:38-71` | playbackIntents, native queue | playback, snapshot | works with JS player not loaded | `widget/widgetTaskHandler.test.ts` | written: widget/SongWidget.kt; with the app closed the saved queue is put back first (widget/SongWidgetTest.kt). On a real phone: needs owner |
| NAT-06 | Widget like | `src/widget/widgetTaskHandler.tsx:73` | songsStore | like | unknown | `widget/widgetTaskHandler.test.ts` | written: widget/SongWidget.kt |
| NAT-07 | Widget pinned playlist tile | `src/widget/widgetTaskHandler.tsx:84-122` | playPinned | queue | unknown | `widget/playPinned.test.ts` | written: widget/SongWidget.kt |
| NAT-08 | Widget add/update/resize render | `src/widget/widgetTaskHandler.tsx:111-113` | widgetData | snapshot | local | `widget/widgetLayout.test.ts` | written: widget/SongWidget.kt `face`: a line, a square and a card with none, two or four playlists; every size is checked for cut words in Tamil and at 200 % (widget/SongWidgetTest.kt) |
| NAT-09 | Widget tap opens app / pinned song | `src/widget/useWidgetSync.ts:129-158` | useWidgetLinks | playback | unknown | none | written: widget/SongWidget.kt |
| NAT-10 | Choose widget pinned playlists and hold-tab playlist | `c/settings/ShortcutSettings.tsx:40-61` | settingsStore | settings | local | `widget/pinnedPlaylists.test.ts` | written: ui/SettingsPages.kt widget pins + Library tab |
| NAT-11 | Deep link: play?q, open tab, player sheets | `src/hooks/useDeepLinks.ts:110-143` | useDeepLinks | playback / navigation | search needs network | `hooks/useDeepLinks.test.ts` | written: share/Links.kt and Share.kt: play?q[&lyrics=1] finds the song, plays it and opens the player or its words; player[?sheet=menu, together, queue, timer or devices][&lyrics=1]; open/<place>. LinksTest |
| NAT-12 | App Link: song or playlist share | `src/hooks/useDeepLinks.ts:96-104` | services/share/openShare | playback or page | needs network unless local | `hooks/useDeepLinks.test.ts`, `services/share/checkShare.test.ts` | written: share/Links.kt |
| NAT-13 | Invite links: blend, LuvLink (pending resume) | `src/hooks/useDeepLinks.ts:91-108,150-155` | useDeepLinks | pending key | needs sign-in | `hooks/useDeepLinks.test.ts` | written: the invite page waits, comes back when Android ends the app, and a guest's page is kept for whoever signs in (restore/Snapshot.kt `of`). RestoreTest; the sign-in itself needs a real account |
| NAT-14 | Diagnostic and style links | `src/hooks/useDeepLinks.ts:80-90` | diag, settings | looks saved | local | `utils/styleLink.test.ts` | left out: diagnostic links |
| NAT-15 | Settings sections, jump chips, accordion | `s/SettingsScreen.tsx:273-281`, `c/settings/SettingsKit.tsx:107,241` | screen | - | local | `c/settings/choiceLayout.test.ts` | written: ui/SettingsRoom.kt: parts open in place, a search over every control, also those on pages of their own, and a small player that shows each look as it is chosen |
| NAT-16 | Display size | `s/SettingsScreen.tsx:295-296`, `J/startup/DisplayScale.kt:47` | native | `luvlyrics_display` | recreates activity | `utils/displaySize.test.ts`, Kotlin `startup/DisplayScaleTest.kt` | written: ui/SettingsPages.kt Display size |
| NAT-17 | Player look: cover styles, background, mini player, effects, canvas | `s/SettingsScreen.tsx:303-338` | settingsStore | settings | canvas needs network | `store/settingsStore.test.ts`, `utils/visualBudget.test.ts` | written: cover fills or floats, moving covers, colour wash. No choice of mini player style, on purpose: the old one had a bar and a floating island to choose from; here one mini player is the same object as the player it opens into, and a second shape would need a second journey without doing anything the first cannot |
| NAT-18 | Listener provider tokens (Apple MusicKit, Tidal, YouTube key) | `s/SettingsScreen.tsx:343-351,425-431` | settingsStore | plain text in AsyncStorage | optional | none | left out: no secrets in the client |
| NAT-19 | Playback toggles: mini-only, keep screen on, auto refill, native swipes, haptics | `s/SettingsScreen.tsx:369-375` | settingsStore | settings | local | `store/settingsStore.test.ts` | written: keep screen on, auto refill, haptics, "Open the player when a song starts" (the old mini-only switch, the other way round). The old app has no native-swipe switch any more |
| NAT-20 | Lyrics settings: size, align, highlight, spacing, delay, reset, auto-scroll | `s/SettingsScreen.tsx:379-403,614-655` | settingsStore | settings | local | `playback/lyricLayout.test.ts` | written: ui/SettingsPages.kt Lyrics (align is left or centre) |
| NAT-21 | Voice button and mode; Luvs hook; video preview; library start tab | `s/SettingsScreen.tsx:407-425`, `c/settings/ShortcutSettings.tsx:36-37` | settingsStore | settings | local | none | written: voice button and language, Library opens on (`Settings.libraryShelf`). Luvs start at the best part or at the beginning (`Settings.luvsHook`, in Settings and in Luvs). Left out: video preview, which the Kotlin Luvs feed has no choice for |

## 6. Counts

| Group | Rows |
|---|---|
| Launch and shell | 26 |
| Search | 19 |
| Library and media | 46 |
| Playback and lyrics | 41 |
| Downloads and jobs | 12 |
| Stream, Luvs, radio | 20 |
| Social and devices | 26 |
| Native extensions | 21 |
| Total | 211 |

## 7. Unknown (confirm before cutover)

- Signing certificate on installed phones (H1); actual media and worker notification channel ids.
- Whether the native search index and startup preload ever run (path mismatch, H3).
- expo-secure-store entry format and keystore alias as needed by a native reader (H6).
- Debug manifest variants, `minSdk` / `targetSdk` values, merged-manifest additions from libraries.
- Offline or denied behaviour in rows marked unknown; denied media/photo permission paths.
- Coverage: handler-level sweep of `src/screens`, `src/components`, `src/ui/Sheet.tsx`, `src/ui/ConfirmSheet.tsx`. Rows group related controls; a test named on a row may cover only part of it.

