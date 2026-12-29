# Helper notes, part done

Written by the two helpers before they were stopped on 2026-12-30. Not checked against the app. Merge into FEATURE-LEDGER.md.

```
LIB-01|done|ui/Pages.kt LibraryPage; play/Player.kt play
LIB-02|done|data/Sorting.kt; ui/Pages.kt order() (recently added, title, artist; remembered)
LIB-03|partial|tabs switch by tap; no swipe between shelves
LIB-04|done|ui/Pages.kt LibraryPage search button opens Search with Library scope
LIB-05|done|ui/Pages.kt PlacePage album/artist, back
LIB-06|done|ui/Pages.kt LibraryPage (Downloads, On this phone, Hidden songs line); Create sheet has import and Blends
LIB-07|partial|ui/MorePages.kt PhonePage adds one or all; no multi-select or search (file not mine)
LIB-08|done|ui/Sheets.kt SongMenu hide / show again; ui/Pages.kt Hidden songs line (page was unreachable before)
LIB-09|done|ui/VersionSheet.kt DeleteSong; data/Library.kt forget. Phone-owned files need Android 10+; PhonePage refresh needs one line in MorePages.kt
LIB-10|done|ui/Sheets.kt EditSong
LIB-11|partial|ui/VersionSheet.kt CoverPick (photos, online search, original again); no recent-covers list
LIB-12|done|ui/VersionSheet.kt CoverPick search field (select all/clear by keyboard), tap to pick
LIB-13|done|ui/VersionSheet.kt Versions; data/Library.kt replace; data/Downloads.kt swap
LIB-14|done|ui/Sheets.kt SongMenu heart; data/Library.kt toggleLike (instant, nothing to cancel)
LIB-15|done|ui/Sheets.kt SaveTo (each tap applies at once, so no Done/Cancel)
LIB-16|partial|ui/Sheets.kt SaveTo new, find, download; no sort, no retry (local list)
LIB-17|done|ui/Sheets.kt NewPlaylist
LIB-18|partial|ui/PlaylistTools.kt AddSongs (library + catalog search, tap to add); no grid/list switch
LIB-19|done|ui/Sheets.kt SaveTo (choose, create, find)
LIB-20|left out|extra cut by the owner's neat/minimal direction (open, back, create exist)
LIB-21|done|ui/Sheets.kt PlaylistMenu rename, delete with undo
LIB-22|done|ui/Pages.kt Songs play, shuffle, tap
LIB-23|done|ui/Pages.kt Songs sort: your order, recently added, title, artist (remembered per list)
LIB-24|done|ui/Pages.kt Songs find in list
LIB-25|done|ui/Pages.kt Grip (only in "Your order", not while searching)
LIB-26|done|ui/Sheets.kt SongMenu remove from playlist with undo
LIB-27|done|ui/PlaylistTools.kt AddSongs; ui/Sheets.kt rename/details
LIB-28|done|ui/Sheets.kt PlaylistMenu cover from photos / song covers; data/Covers.kt; data/Library.kt playlistCover (this phone only)
LIB-29|done|ui/Sheets.kt PlaylistMenu share
LIB-30|left out|extra cut by the owner's neat/minimal direction
LIB-31|done|ui/Rows.kt SongRow long press/more; ui/Sheets.kt SongMenu
LIB-32|done|playlists are read from the local database, nothing to retry
LIB-33|done|ui/Pages.kt saveMix saves Quick picks / a mix as a playlist; open and delete like any playlist
LIB-34|done|ui share sheet (Sheet.Share), existing
LIB-35|done|ui/MorePages.kt SharedPage, existing
LIB-36|done|ui/VersionSheet.kt shareAudio (downloaded and phone songs)
LIB-37|done|ui/ImportPage.kt + data/ImportFile.kt, existing
LIB-38|done|ui/ImportPage.kt, existing
LIB-39|done|ui/ImportPage.kt spotifyFlow, existing
LIB-40|done|ui/ImportPage.kt spotifyFlow, existing
LIB-41|done|ui/SettingsPages.kt backup, existing
LIB-42|done|ui/SettingsPages.kt restore, existing
LIB-43|done|Sheet.Ask confirms, existing
LIB-44|done|ui/StatsPages.kt, existing
LIB-45|done|ui/StatsPages.kt, existing
LIB-46|partial|share card and play exist; no swipeable insight cards
DL-01|partial|ui/Rows.kt row progress/waiting/failed; ui/Sheets.kt stop and retry; no pause/resume
DL-02|done|data/Downloads.kt worker queue, existing
DL-03|done|data/Downloads.kt job table requeue, existing
DL-04|done|ui/MorePages.kt DownloadsPage, existing
DL-05|done|ui/Pages.kt DownloadAll, PlaylistMenu keep/stop offline; data/Downloads.kt now fetches songs added to kept playlists
DL-06|done|ui/Pages.kt album page DownloadAll
DL-07|done|ui/ImportPage.kt From.List; ui/ListFlow.kt; data/SongList.kt
DL-08|done|ui/SettingsPages.kt folder choose, existing
DL-09|done|ui/SettingsPages.kt copy all / stop copying, existing
DL-10|partial|vault "Download all" needs one line in ui/LuvsVault.kt (not mine)
DL-11|done|ui/SettingsPages.kt cache limit and clear, existing
DL-12|partial|covers are fetched with each download; no separate background backfill
STR-01|done|ui/Pages.kt StreamPage pull to refresh + accessibility action
STR-02|done|ui/Pages.kt mood chips open a mix page (retry there)
STR-03|partial|recent playlists sit in the quick grid; no Songs/Playlists switch
STR-04|done|ui/Pages.kt StreamPage quick grid, existing
STR-05|done|ui/Pages.kt quick picks play, menu, open, save as playlist
STR-06|done|ui/Pages.kt Mix page play/shuffle
STR-07|done|ui/Pages.kt Mix page
STR-08|done|ui/Pages.kt shelves, existing
STR-09|done|ui/Sheets.kt SongMenu
STR-10|done|ui/Pages.kt Songs, existing
STR-11|partial|play, shuffle, save as playlist; no refresh button
STR-12|done|ui/Pages.kt ArtistScreen (shuffle and radio added)
STR-13|partial|releases open/play/retry; no Albums/Singles filter (catalog gives no kind)
```
