# LuvLyrics for Android: where things live

App: `apps/luvlyrics-android` (Kotlin, Compose, one module). Package root: `app/src/main/java/com/peterish8/luvlyrics`.
No React Native, no Expo, no JavaScript. `App.kt` builds every part once, the first time it is needed.

| Feature | Files | Who owns the state |
|---|---|---|
| Start and last screen | `App.kt`, `MainActivity.kt`, `restore/Snapshot.kt` | `SnapshotStore` (`files/screen.json`), written when the app leaves the front |
| Getting around | `ui/Nav.kt`, `ui/Room.kt` | `Nav`: one stack per tab, player deck, one sheet |
| Colours, type, icons, movement | `ui/Look.kt` | `Ink`, `Type`, `Glyph`, `Moves` |
| Rows, shelves, empty states, messages | `ui/Rows.kt`, `ui/Drag.kt` | `App.note` |
| Search | `search/SearchSession.kt`, `search/Typeahead.kt`, `ui/SearchPage.kt` | `SearchSession` |
| Discovery and Stream | `data/Discover.kt`, `ui/Pages.kt` | `Discover` (`files/discover.json`) |
| Playing and queue | `play/Player.kt`, `play/PlayService.kt`, `play/QueueMath.kt` | `Player`, the only queue owner (`files/queue.json`) |
| Which quality to stream | `play/Quality.kt`, `play/Link.kt` | `Link`, chosen once per song |
| Autoplay and radio | `play/Autoplay.kt`, `core/Radio.kt` | `Autoplay` |
| Listening records | `play/Ear.kt`, `account/Tell.kt` | `Library` (plays), account |
| Mini player and player | `ui/PlayerSheet.kt` | `Nav.deck` + `Player` |
| Lyrics | `core/Lyrics.kt`, `data/WordsStore.kt`, `ui/Words.kt` | `WordsStore` |
| Library, playlists, likes | `data/Library.kt`, `data/Db.kt`, `ui/Pages.kt`, `ui/Sheets.kt` | `Library` over Room |
| Account sync | `data/LibrarySync.kt`, `data/SyncPlan.kt` | `LibrarySync`, outbox table |
| Sign-in | `account/Account.kt` | `Account` |
| Downloads | `data/Downloads.kt`, `data/Folder.kt`, `ui/MorePages.kt` | `downloads` table, WorkManager |
| Music on the phone | `data/PhoneMusic.kt`, `ui/MorePages.kt` | MediaStore |
| Sharing and links | `share/Links.kt`, `share/Share.kt`, `ui/ShareSheet.kt` | none |
| Choices | `data/Settings.kt` | `Settings` |

Tools: `tools/mock-api.mjs` (test server with slow and offline modes), `tools/launch-bench.ps1` (paired cold starts).

## Rules this app keeps

- Every row that belongs to a listener carries its owner. Signing out removes them.
- The database has no destructive fallback. A failed upgrade must not empty the library.
- The first frame reads one small file. Database, player and network start after it.
- Nothing starts sound by itself, at launch or after typing.
- A song keeps one quality from start to end, because the versions do not line up.
