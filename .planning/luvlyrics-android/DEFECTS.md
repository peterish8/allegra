# Open defects and accessibility notes

As of commit `e780354e`, 30 December 2026. Numbers 1, 2, 4, 5 and 9 and the sheet part of 10 were mended on 31 December (`T/ui/ReturnTest.kt`, `T/ui/SmallThingsTest.kt`). U = `apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics`. Everything was found with invented songs on the
computer or on GitHub's emulator, never on a phone. Mend from the top. Write the failing test first, and take the row out in the same commit.

## Defects

| # | Page | How to see it | What happens | Where, and a way to mend it |
|---|---|---|---|---|
| 3 | Search | Press Back about 60 ms after touching Search, while it opens | Search ends on "Back to these" instead of leaving | Found by `rough.py` on `6437585`. `U/ui/SearchPage.kt`, `U/ui/Nav.kt` |
| 6 | Player and Up next with TalkBack | Open the player, move through the page by swiping | Stream, Search, Library, More are still read out behind the player, and the player's buttons behind Up next | `U/ui/PlayerSheet.kt:268` `gone`, `U/ui/Room.kt:126` `quiet`, `U/ui/Bar.kt`. 10 of the 26 known lines below |
| 7 | Any message with Undo | Android's "Time to take action" on 30 s, delete a playlist | Undo goes after 6 s all the same | `U/ui/Toast.kt:106`. Use `AccessibilityManager.getRecommendedTimeoutMillis` |
| 8 | Lyrics | Open lyrics of a long song, look for "Other lyrics" or Edit | They stand under the last line, some ten swipes down | `U/ui/Words.kt:134`. `cea3791` put lyrics in the player's tools too; check whether that is enough |
| 10 | Records room, right after a message | Take a record out while a message is still up | The message can cover "Take it out" | `U/ui/Toast.kt`. Over a sheet it now comes down from the top; this page has no sheet |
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
