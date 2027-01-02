# LuvLyrics for Android: where things live

App: `apps/luvlyrics-android` (Kotlin, Compose, one module). Package root: `app/src/main/java/com/peterish8/luvlyrics`.
No React Native, no Expo, no JavaScript. State of the work: `NEXT.md`. Open defects: `DEFECTS.md`. `App.kt` builds every part once, the first time it is needed.

| Feature | Files | Who owns the state |
|---|---|---|
| Start and last screen | `App.kt` (`onCreate` reads ahead beside the main thread, `restore`, `start`), `MainActivity.kt`, `restore/Snapshot.kt` | `SnapshotStore` (`files/screen.json`), written when the app leaves the front and after a sign-in |
| Getting around | `ui/Nav.kt`, `ui/Room.kt`, `ui/Bar.kt` (bottom menu, More card, profile menu) | `Nav`: one stack per tab, player deck, one sheet. `Nav.lit` is the tab the menu shows while Luvs is open. `Nav.tap` = a finger on the open tab (top, then back), `Nav.open` = from code. `Stay` = how long a page left alone is kept. `StayTest` |
| Tablet layout | `ui/Room.kt`: `Space` (read as `LocalSpace.current`) is the one place that decides, by the window in dp: `tablet` from 600 wide and 480 tall, `rail` from 840 wide, `split` (player in two halves, a list with its head beside it) when it is also wider than tall. `widest()` there says how wide each page grows. Up next and the words beside the song: `Beside` in `ui/PlayerSheet.kt`. From 1000 wide on its side (`docks`) the player rests beside the page: `ui/SidePlayer.kt` is what it shows, `ui/PlayerSheet.kt` still owns its glass and cover. `two` = room for two columns (artist, search answers, lists) | `Settings.sidePlayer` shows or hides it. A phone is `Compact` and must not change. `TabletTest` |
| First pages of the tabs, kept | `ui/Room.kt` (`KeptPages`), `ui/Morph.kt` (`LocalAwake`, `OnShow`, `OnLeave`) | Built once, asleep out of sight. Anything that moves on them has to run in `OnShow` |
| Drawing a row aside | `ui/Swipe.kt` (`Swept`, `Sweep` = the rules), used by `Songs` in `ui/Pages.kt` | `open`: the one row that shows its button |
| Menu of a whole list | `ui/ListMenu.kt` (`Sheet.ListMenu`): album, mix, likes, artist, from the page or from a cover | `part`: only some of its songs are known, so the rest is asked for |
| Several songs at once | `Songs` and `ChooseBar` in `ui/Pages.kt`; `SongRow(pick = …)` | `Nav.choosing`: the page on which songs are being picked |
| Friends | `social/Friends.kt`, `social/Near.kt` (Bluetooth), `ui/FriendsPage.kt`, `ui/MomentCard.kt`, `ui/KnockCard.kt`, `ui/NearPage.kt` | server: `convex/friends.ts`, `moments.ts`, `knocks.ts`, `nearby.ts` |
| Pictures that travel between pages | `ui/Morph.kt` (`rememberLift`, `leaves`, `lands`) | `Nav.lifted`: which picture was touched and its address |
| Waiting and arriving | `Waiting`, `rememberArrival`, `arrives` in `ui/Rows.kt`; `MosaicPlaces` in `ui/Ember.kt`; `HandPlaces` in `ui/Hand.kt` | none |
| The one light of the app | `ui/Light.kt` (`RoomLight`, read as `LocalLight.current` **while drawing**: `now`, `main`, `power`, `breath`). `ui/PlayerSheet.kt` turns it when the song's cover lands | `RoomLight`, made in `ui/Room.kt`; its last colours in `data/Settings.kt` `light` |
| Things that fly over the app | `ui/Flight.kt`. `val spot = remember { Spot() }` + `Modifier.spot(spot)` on what is touched, then `Flight.go(art, spot)` = cover to the mini player, `Flight.fly(art, spot.rect(), to)` = cover to another place, `Flight.light(spot)` = a short light to the mini player (hearts, "kept"), `Flight.light(spot, to)` = to a place of your own. Less motion is handled inside | `Flight`; drawn by `Overhead` in `ui/Room.kt` |
| Colours, type, icons, movement | `ui/Look.kt` | `Ink`, `Type`, `Glyph`, `Moves` |
| Rows, shelves, empty states | `ui/Rows.kt` (`SongRow`, `DownloadKey`, `Roll` = words that change in place, `veiled` = a list fades under a fixed header, `Soon` = a wait shows only when it is long, `lit` = typed letters light up), `ui/Drag.kt` | none |
| Moving a row by hand | `ui/Carry.kt` (`rememberCarry`, `Modifier.handle` on the grip, `Modifier.carried` on the row) | `Carry`, page state; the order is written when the finger lifts |
| Sheets | `ui/SheetHost.kt` (the one sheet, `Rise` = where it rests), `ui/Sheets.kt` (song and playlist menus, save to, names), `ui/PlaylistTools.kt`, `ui/VersionSheet.kt` | `Nav.sheet` |
| Search | `search/SearchSession.kt`, `search/Typeahead.kt`, `ui/SearchPage.kt`; what the listener keeps is searched through `data/Shelves.kt` | `SearchSession` |
| Discovery and Stream | `data/Discover.kt` (also `moods(hour)`, `ask` = other songs for a mood), `ui/Pages.kt` (`StreamPage`, `Chapter` = its two-weight headings, `CupCard`, `MoodScreen`, `ReleasesScreen`) | `Discover` (`files/discover.json`) |
| Playing and queue | `play/Player.kt`, `play/PlayService.kt`, `play/QueueMath.kt` | `Player`, the only queue owner (`files/queue.json`) |
| Which quality to stream | `play/Quality.kt`, `play/Link.kt` | `Link`, chosen once per song |
| Autoplay and radio | `play/Autoplay.kt`, `core/Radio.kt` | `Autoplay` |
| Listening records | `play/Ear.kt`, `account/Tell.kt` | `Library` (plays), account |
| Mini player and player | `ui/PlayerSheet.kt`, `ui/Stage.kt` (covers, blurred room, geometry), `ui/Flow.kt` (light behind lyrics), `ui/PlayerKeys.kt` (title, buttons, play mark), `ui/Scrub.kt` (the time under a finger), `ui/Roll.kt` (`Passing`, `Rolls`, `Digits`: text that moves), `ui/UpNext.kt`, `ui/Drag.kt` (`Haul`: rows that step aside), `ui/Ion.kt` (filled icons) | `Nav.deck` + `Player`; `Stage` holds the picture on show |
| Moving covers | `canvas/CanvasStore.kt` (lookup), `canvas/CanvasMatch.kt` (rules), `canvas/CanvasVideo.kt` (silent loop and its colours) | `App.canvas`; setting `canvas` |
| Familiar and Discover | `play/QueueMix.kt`, `ui/UpNext.kt` | `Player.lineUp` |
| Jump back in | `ui/Recent.kt` | `RecentView`: one number for the switch and the shelf |
| Lyrics | `core/Lyrics.kt` (lines, breaks), `core/Script.kt` (other letters in Latin ones), `data/WordsStore.kt`, `ui/Words.kt` (the page, word light), `ui/Glide.kt` (how the lines travel; the list itself is always at rest), `ui/VersePicture.kt` (lines as a picture) | `WordsStore`; `Settings.latin` |
| Writing and timing lyrics | `ui/LyricsEditor.kt` (`LyricsEditor`, `WordsSheet`; open with `app.write(song)`), `core/Score.kt` (lines with times, undo) | `Score` until it is left, then `WordsStore` |
| Sound that stops, songs that fail | `play/Mend.kt` (what to do, pure), `play/Player.kt` (`nurse`), `play/PlayService.kt` (`Patient`), the note in `ui/PlayerKeys.kt` (`Halt`) | `Player.trouble` |
| Sleep timer and the calm night | `play/Player.kt` (`sleepIn`, `night`), `play/QueueMath.kt` (`fade`, `dusk`), light: `ui/Light.kt` `rest`, `ui/PlayerSheet.kt` | `Player.night` |
| Moving covers and when they rest | `canvas/CanvasStore.kt`, `canvas/CanvasVideo.kt`, `canvas/Thrift.kt` | `App.thrift` |
| Library, playlists, likes | `data/Library.kt`, `data/Db.kt`, `ui/Pages.kt`, `ui/Sheets.kt` | `Library` over Room |
| Account sync | `data/LibrarySync.kt`, `data/SyncPlan.kt` | `LibrarySync`, outbox table |
| Sign-in | `account/Account.kt` | `Account` |
| Downloads | `data/Downloads.kt`, `data/Folder.kt`, `data/CoverFill.kt` (missing covers), `ui/MorePages.kt` (`keepAll` = the call for every "Download all") | `downloads` table, WorkManager |
| Music on the phone | `data/PhoneMusic.kt`, `ui/MorePages.kt` | MediaStore |
| Sharing and links | `share/Links.kt`, `share/Share.kt`, `ui/ShareSheet.kt` | none |
| Choices | `data/Settings.kt` | `Settings` |
| Settings page | `ui/SettingsRoom.kt` (parts, colours, `settings()` = every control, `sought()` = the search), `ui/Controls.kt` (switch, slider, choice, `Way` and `Crest` = a row whose sign grows into its page, small player), `ui/Picker.kt` (`SleevePick`: playlists chosen by their sleeves, with the songs inside), `ui/TasteDial.kt` (favourites or new songs, as two piles of covers), `ui/SettingsPages.kt` (account, what it learns, backup) | page state; values in `Settings` |
| Records room | `ui/RecordsPage.kt` (shelf, table, arm), `ui/Rack.kt` (`Rack` = shelf shapes, `Deckle` = needle maths, tested in `RackTest`), `ui/Ember.kt` (`ember` edge light, `Mosaic`, the records button at the top of Stream) | page state for the shelf; what plays and where is `play/Player.kt` |
| Library shelves | `ui/LibraryPage.kt` (two columns, three or a list, shelves side by side in a pager, three songs to start with, `order()` = remembered sort) | `data/Library.kt`; grid or list in `data/Settings.kt` |
| Listener's side bar, app mark | `ui/SideBar.kt` (`SideBar`), `ui/AppMark.kt` (the logo), `ui/GlassIcon.kt` and `ui/Glint.kt` (glass icons and the light that crosses them; pictures made by the scripts in `logo/`), `ui/UpdateDrop.kt` (what is new, unrolled from the logo) | `Nav.sheet == Sheet.Me` or `Sheet.News`; `Nav.backing` = how far a finger pulls back |
| More | `ui/Bar.kt`, `ui/MoreCard.kt` (tiles that show what is behind them) | none |
| Pulling Stream down for fresh picks | `ui/Pull.kt` (`rememberPull` always lets the page go back, tested in `PullTest`) | `Pull.by` |
| Messages (toast) | `ui/Toast.kt` (`Notes`, frosted glass, `Busy`, `Sight` = the cover beside a message: `app.say("Added to x", Sight(listId, name, from = spot.rect(), flies = song.art(150)))` flies a cover into it) | `App.note` |
| Cover head of album, artist, playlist; page light | `ui/Hero.kt` (`Hero`, `HeroBar`, `headerGlow`, `settingsGlow`), `ui/Hand.kt` (a playlist or mix opens as a fanned hand of its covers, which a finger turns through), `ui/Deal.kt` (where each card lies, tested in `DealTest`), `ui/InfoBubble.kt` (a playlist's description, behind its "i") | `Nav.list(key)`; whether a hand has opened is page state |
| Cover carousel | `ui/CoverFlow.kt` (`Flow`, `FlowCard` = Popular now on Stream), `ui/Fan.kt` (its shapes, tested in `FanTest`) | `Leaf.pos` = which cover is in front |
| Click wheel and the player on its side | `ui/Wheel.kt` (`Wheel`, `Leaves`, `Leafing`), `ui/Fan.kt` (`Ring` = where a finger is and how far it turned), `ui/PlayerSheet.kt` (`Sideways`, `round`), `ui/Landing.kt` (the chosen cover leaves the row and lands on the player's, tested in `LandingTest`) | on or off: `data/Settings.kt` `wheel`; queue and play: `play/Player.kt` |
| Pictures of pages about more than one person | `ui/Together.kt` (`BlendLight` and `TogetherLight` before signing in, `TasteLight` = a match as two lights, `RoomStage` = people round the song, `Notice`), `ui/CupArena.kt` (`CupPreview`) | none, drawn from the room's light and the listener's own covers |
| Listening numbers | `ui/StatsPages.kt`, `ui/StatsArt.kt` (light down the page, sky, hours as a horizon, pillars; `StatsMath` is tested in `FiguresTest`), `ui/Figures.kt` (large numbers, light from below), `ui/Insights.kt` (`WeekLine`, cards to leaf through, `statsCard` = the picture that is sent) | `core/Stats.kt`, `core/Week.kt` (one true sentence about the last seven days) |
| Colours, corners, pills, edges | `ui/Look.kt` (`Ink`, `Bend`, `rim`, `Chip` with `halo` and `lamp`, `Strip`) | one place for the whole app |
| Luvs | `luvs/LuvsFeed.kt` (`Lane`: songs, place, `over` = past the last one, `home` = made of downloads), `luvs/LuvsPlayer.kt` (one small player beside the queue; the World Cup uses it too), `luvs/Vault.kt`, `ui/LuvsPage.kt` (`Lamps` = one light behind both pagers), `ui/LuvsVault.kt` | `LuvsFeed`, `Vault` (`files/luvs-vault.json`) |
| Suggestions, moods, learning | `taste/Book.kt`, `taste/Moods.kt`, `taste/TasteStore.kt` | `TasteStore` |
| Stats | `core/Stats.kt`, `ui/StatsPages.kt` | none, worked out from plays |
| Encrypted backup | `data/Backup.kt`, `data/Crate.kt` | none |
| Voice Allegra | `voice/Allegra.kt`, `voice/Order.kt`, `ui/VoiceSheet.kt` | `Allegra` |
| Connect (other devices) | `live/Live.kt` (line to Convex), `live/Wire.kt` (messages), `live/Session.kt` (rules), `live/Connect.kt`, `ui/DevicesSheet.kt` | `Session`; `Player.outside` sends the buttons there |
| Play on both (one account's devices at once) | `live/Session.kt` ("sounding together"), `core/Together.kt` (how far is far, how fast to catch up), `ui/BothSheet.kt`; server `convex/connect.ts` `setTogether`, `clock` | `Session`, tested in `SessionTest`; the list is on the server |
| The listener's own circle and picture | `ui/OwnFace.kt` (`Tide` = its colours, `OwnFace`, `FlowPick`), `data/Covers.kt` `face`; server `convex/faces.ts`, `workers/faces` | `Settings.flow`; the picture is the account's, off until the server has a place for it |
| LuvLink | `live/LinkRoom.kt`, `live/SavedRooms.kt`, `ui/LuvLinkPage.kt`, `ui/RoomShelf.kt`, `ui/RoomArt.kt`, `ui/RoomLight.kt` | Saved membership and styling in `convex/savedRooms.ts`; playback and presence in `convex/luvLink.ts`; covers reuse `ui/Hand.kt` |
| Echo rooms | `echo/`, `ui/EchoPage.kt` | `EchoRoom` |
| Blend | `social/Blends.kt`, `ui/BlendPages.kt`, `ui/BlendStory.kt` | server |
| Music World Cup | `social/WorldCups.kt` (the account's Cups), `social/HomeCups.kt` (Cups on this phone, no account; `Bracket` = the rules, tested in `HomeCupsTest`), `ui/WorldCupPage.kt`, `ui/CupArena.kt` (`Arena`, `CupTree`, `Champion`, `Ear` = hear a song beside the queue) | server, or `App.cups` (`files/cups.json`); `App.cups.going` is the Cup to carry on with |
| ListenBrainz | `brainz/ListenBrainz.kt`, `ui/BrainzPage.kt` | `ListenBrainz` |
| Scanning a code | `share/LuvCode.kt` (rules and reader), `ui/ScanPage.kt` (camera, photo, what it stands for), drawn by `paint` in `ui/ShareSheet.kt` | none |
| Finding a song from its cover | `sight/CoverSeek.kt` (reads the words on the phone, asks the catalog, compares covers), `sight/Print.kt` (which words are a name; `Verdict` = is it the one), `sight/Likeness.kt` (is this cover in the photo), all but the first tested in `SightTest`; `ui/CoverScan.kt` (the photo, its light, the answer) | none; the photo is never kept or sent |
| Import: file, list, Spotify, old app | `data/ImportFile.kt`, `data/SongList.kt`, `data/SpotifyLink.kt`, `data/OldApp.kt`, `ui/ImportPage.kt`, `ui/ListFlow.kt` | `Library.bring`; the old app's queue goes to `Player.adopt`, its changed choices to `Settings`, its two caches are cleared last |
| Widget and shortcuts | `widget/` | `Player` |
| Updates, About, feedback | `update/Updates.kt`, `ui/UpdatesPage.kt`, `ui/AboutPage.kt`, `core/Feedback.kt` | `Updates` |
| A page that breaks | `core/Rescue.kt` `held` (tells it from a crash, keeps the main thread going), `ui/Trouble.kt` (what is left out, "Try again") | `App.trouble` |
| Crash rescue | `core/Rescue.kt` (own process) | `files/crash.txt`, never sent |
| Player tools (volume, equalizer, ringtone) | `ui/PlayerTools.kt` (`Sheet.Tools`), `core/PlayerBits.kt` | `Player` |

Tools, all under `tools/`:

| Tool | For |
|---|---|
| `mock-api.mjs` | Test server with invented songs, slow and offline modes. "halo" finds a white, a yellow and a lime cover |
| `booth.sh` | Pictures of any state of the real app, without an emulator. `contrast:` measures words, `list:` says what TalkBack finds |
| `reel.sh` | Smooth films of whole chapters, drawn picture by picture. They show movement, never speed |
| `emulator/` | `walks.py` (chapters), `crawl.py` (every button), `bench.py` (numbers), `rough.py` (killed, turned, hammered), `eye/` (looks and touches at once). Labels on the pull request start them on GitHub, see its README |
| `launch-check.sh`, `launch-bench.ps1` | Three starts without internet in every check; paired cold starts on Windows |

Tests that hold for the whole app: `ui/EasyTest.kt` opens 54 pages and sheets, at usual and at 200 % text, and on white, yellow and lime covers, and fails for a button without a name,
a touch area under 48 dp, words that are cut or too weak, and pages without a heading. What is known and not mended stands in `app/src/test/resources/easy-known.txt`.

## Rules this app keeps

- Every row that belongs to a listener carries its owner. Signing out removes them.
- The database has no destructive fallback. A failed upgrade must not empty the library.
- The first frame reads one small file. Database, player and network start after it.
- Nothing starts sound by itself, at launch or after typing.
- A song keeps one quality from start to end, because the versions do not line up.
