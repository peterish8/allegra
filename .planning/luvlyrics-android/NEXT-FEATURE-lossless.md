# Lossless sound

Asked for on 31 December 2026: like Groovix, with a setting for never, only on Wi-Fi, or always.

## What Groovix does, and why we do not

Its lossless files are Qobuz's and TIDAL's paid catalogues, fetched through other people's servers with no sign-in and no sign of a licence. Its own notes tell of one of those servers going away. We do not use such sources.

## What our songs can do

Our catalogue ends at 320 kbps. No switch makes those songs lossless, so the setting appears only once the listener has a source that has lossless songs.

## Plan, in this order

1. Say what is really playing (FLAC, 320 kbps …), read from the file. FLAC files on the phone already play.
2. Quality apart for Wi-Fi, mobile data and downloads, with the size beside each choice. Useful for today's songs too.
3. The listener's own music server (Navidrome or another that speaks Subsonic), original or lighter.
4. **Lossless: Off, Only on Wi-Fi, Always.** Off to begin with. A connection that costs money counts as mobile data, also a hotspot. When Wi-Fi ends within a song: play what is stored, then the lighter version from the same second, and say so.
5. Original quality for downloads, on Wi-Fi only.

Data for four minutes: 2 MB at 64 kbps, 4 at 128, 10 at 320, about 21 to 30 lossless.

Files: `play/Quality.kt`, `play/Link.kt`, `play/PlayService.kt` (the cache's names for versions), `data/Downloads.kt`, `data/PhoneMusic.kt`, `data/Settings.kt`, `ui/SettingsRoom.kt`, `ui/Sheets.kt`, a new `data/HomeServer.kt`. No change to the stream route.

## Decide first

Steps 1 and 2 need nothing. Step 3 only makes sense if listeners have a music server.
