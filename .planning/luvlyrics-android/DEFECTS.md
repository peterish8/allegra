# Open defects and accessibility notes

As of commit `e780354e`, 30 December 2026. U = `apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics`. Everything was found with invented songs on the
computer or on GitHub's emulator, never on a phone. Mend from the top. Write the failing test first, and take the row out in the same commit.

## Defects

| # | Page | How to see it | What happens | Where, and a way to mend it |
|---|---|---|---|---|
| 1 | Stream, first start | Start the app for the first time while the phone has a network but the server does not answer. With the invented server: `/__net?offline=1`, start, then `/__net?offline=0` | "You're offline" stays and nothing fills in by itself | `U/data/Discover.kt:62` `load`, `:74` calls every failed connection "offline"; `U/ui/Pages.kt:105` asks again only when `app.online` changes. Ask again after 2, 5 and 15 s, and say "offline" only when `app.online` is false. Seen on 2 of 21 emulators in one walk; the server recipe is a suggestion and was not tried. The walks press "Try again", so they hide this |
| 2 | Library, Search your library | Library, magnifier, type "nig", Back | Back closes the search but leaves the listener on Search, not in the Library | `U/ui/LibraryPage.kt:90`, `U/ui/SearchPage.kt`, `U/ui/Nav.kt` |
| 3 | Search | Press Back about 60 ms after touching Search, while it opens | Search ends on "Back to these" instead of leaving | Found by `rough.py` on `6437585`. `U/ui/SearchPage.kt`, `U/ui/Nav.kt` |
| 4 | Lyrics, Edit | Player, Lyrics, Edit, Back | Lands on Stream with the player closed, not in the lyrics. "Go to artist" from the player goes the same way | `U/ui/Nav.kt:70`: `push` closes the player |
| 5 | Up next, What plays next | New library, play from "Made for you", Up next, What plays next, Familiar | The message says there is nothing to add yet, but the queue is emptied | `U/ui/UpNext.kt:124`, `U/play/Player.kt:330` `lineUp` clears first. With nothing to add, leave the queue alone |
| 6 | Player and Up next with TalkBack | Open the player, move through the page by swiping | Stream, Search, Library, More are still read out behind the player, and the player's buttons behind Up next | `U/ui/PlayerSheet.kt:268` `gone`, `U/ui/Room.kt:126` `quiet`, `U/ui/Bar.kt`. 10 of the 26 known lines below |
| 7 | Any message with Undo | Android's "Time to take action" on 30 s, delete a playlist | Undo goes after 6 s all the same | `U/ui/Toast.kt:106`. Use `AccessibilityManager.getRecommendedTimeoutMillis` |
| 8 | Lyrics | Open lyrics of a long song, look for "Other lyrics" or Edit | They stand under the last line, some ten swipes down | `U/ui/Words.kt:134`. `cea3791` put lyrics in the player's tools too; check whether that is enough |
| 9 | Song menu, Find another version | Do it for "Something (Acoustic)" | Searches the whole name with its bracket and finds nothing | `U/ui/VersionSheet.kt:77` `Versions`. `U/echo/EchoRoom.kt:493` has `bare` |
| 10 | A sheet opened right after a message | Rename a playlist, open its menu at once | The message lies over the round buttons of the sheet | `U/ui/Toast.kt`. The same message can cover "Take it out" in the records room |
| 11 | Records room | First song has a name of two lines | Everything can be read, but the artist gets 25 of 28 dp and the dark fade lies on the white button | `U/ui/RecordsPage.kt:134`, 6 dp more in `tall`, fade behind the button |

## Smaller things seen in films and pictures

- Phone held sideways: the mini player and the menu cover almost half the screen.
- For a few pictures in the middle of a page change the words of both pages lie over each other.
- 200 % text: the mini player's words hardly grow (its height is held), and artist names break inside a word in Search ("Anirud / hh").
- In a playlist, two handles are both called "Move".

## Accessibility

`ui/EasyTest.kt` opens 54 pages, sheets and player states at usual text and at 200 % on a 360 dp phone. It found no button without a name and no touch area under 48 dp.
`ui/EasyBrightTest.kt` measures words on white, yellow and lime covers. 26 lines are known and not mended. They stand in `app/src/test/resources/easy-known.txt`, one per line.
Take a line out when it is mended. Never add one for something new.

| What | Lines | Where |
|---|---|---|
| Menu, or the player's buttons, read out behind the player and Up next | 10 | defect 6 |
| Allegra sheet has no heading | 2 | `U/ui/VoiceSheet.kt` |
| The filter and the tab are both spoken as "Library" in Search | 1 | `U/ui/SearchPage.kt` |
| 200 %: the sign-in sheet's explanation is cut. The most important one: people must be able to read it | 1 | `U/ui/SignIn.kt:21` |
| 200 %: "From songs you love" and "Picked from your Liked songs" cut or squeezed in Search | 3 | `U/ui/SearchPage.kt` |
| 200 %: numbers squeezed in Album and ListenBrainz lists | 7 | album rows, `U/ui/BrainzPage.kt` |
| White cover: chosen filters "Playlists" and "4 weeks" reach 9 of the 10 parts of contrast they need | 2 | `U/ui/Look.kt:212` `lamp` |

Not done by anyone: listening to TalkBack itself, a whole journey with TalkBack only, one with a keyboard only.
