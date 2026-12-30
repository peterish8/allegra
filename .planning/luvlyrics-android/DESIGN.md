# LuvLyrics for Android: style, theme and feel

The design guide for the Kotlin app. It holds what the owner chose, in order of time; the newest choice wins. Written 2026-12-30.
Pictures: `references/` (what the owner showed), `now/` (what the app looks like).

## In one sentence

A dark, quiet room where the music brings all the colour: true black, big round covers, light that comes from the song that is playing,
and pages that grow out of whatever you touched. Easy enough for one thumb, and with a few things to play with that no other music app has.

## What the owner said

| Topic | Their words | Status |
|---|---|---|
| Theme | "this gray is looking so old and not good, not modern"; "like these inspo u take and do propelry ofc dark themed!" | Newest. Replaces "only the old app's blacks" |
| Taste | "it shld not be anothe rmusic player it shlad have taste to it and fun to play songs and enjoy!" | In force |
| Experience | "The accessibility of the user's experience should be very important. The users should feel it is convenient to use and also have a creative-minded kind of design." | Newest, 2026-12-30 |
| Movement | "every page shld smartly morph into any other page … all feature shld be interconnected" | In force |
| Goal | "take good ui from the old app and then make it better by just unifying experience and fast opening" | In force |
| Bottom menu | "exactly like my previous app": Stream, Search, Library, More, with Luvs inside More | In force. Overrides decision Q5 |
| Stream | Old header, positions and "Jump back in" with songs and playlists | In force |
| Now Playing | "i want apple music layout and with teh canvas dynamic and those stuffs lyrics view"; not Spotify | In force |
| Settings | Rosit-like, searchable, a little more colour, not boring | Built |
| Buttons | Pills everywhere, "so it feels modern" | Built |
| Header | The real LuvLyrics mark at the top right opens updates. Devices live inside the profile | Built |
| Profile | A real side bar with smooth movement, not a popup | Built |
| Library | A grid of covers like Spotify's, not a plain list | Built |
| Messages | Frosted, bouncy, swipe down to dismiss | Built |
| Film | "with great motion graphics" | Being filmed again |

Rejected: Spotify's player layout, blue-tinted greys, invented shades, popups for the profile, boxy buttons, a record spinning inside Now Playing, clutter.

## Theme

All values live in `ui/Look.kt`. Do not write a colour, corner or movement anywhere else.

| Role | Value | Use |
|---|---|---|
| `Ink.ground` | #000000 | Page |
| `Ink.deep` / `card` / `raised` | #090909 / #0E0E0E / #121212 | Wells, cards, sheets |
| `Ink.control` / `pressed` | #1C1C1C / #282828 | Buttons, touched |
| `Ink.text` / `soft` / `faint` | #F5F5F5 / #A3A3A3 / #858585 | Three text levels. No fourth |
| `Ink.danger` | #FF6B61 | Errors and removal only |
| White | main action, one per view | "Play", "Sign in" |

- **The greys have no blue in them.** If a surface looks navy or slate, it is wrong.
- **Colour comes from the song or cover**: `Glow.light(url)` gives a main and a second colour. It lights the top of the page, the chosen filter, the mini player,
  the numbers in stats and the sign-in pages. The interface has no brand colour of its own. Settings is the exception: small coloured icon tiles.
- **Type** is Geist, regular, semibold and bold, always in `sp`. Sentence case. Big titles may use two lines, one bold and one light. No capitals with wide spacing.
- **Corners** come from `Bend`: 12 dp small cover, 22 dp card, 32 dp sheet, pills for buttons and fields.
- **Space** comes from `Gap`: 16 dp page edge, 48 dp smallest touch area, 56 dp rows and menu, 64 dp mini player.

## Light, texture and material

| Effect | Where | Rule |
|---|---|---|
| Hair-thin edge light (`rim`) | Cards, sheets, fields, quiet pills | 1 dp, 17 % white at the top to 5 % below. It replaces boxes and shadows |
| Glow of the chosen thing (`halo`, `lamp`) | The chosen filter only | If two things glow, one is wrong |
| Room light (`headerGlow`, `settingsGlow`) | Top of pages | Fades as you scroll |
| Light from below (`dawn`) | Listening stats | Only there, so it stays special |
| Burning edge (`ember`, a runtime shader) | the frame of the Scan page | Android 13 and newer; older phones get a still light. It rests when off screen |
| Band of light and lit words (`CoverLook`) | Scanning a cover | Runs only while it looks. Then the cover rises from where it was found, and its colour is the only light |
| Sleeves in space (`SleevePick`) | Album and playlist pickers | One sleeve opens at a time. The names beside it stay readable |
| Soft melt (`Art.haze`) | Under the title in Now Playing | The cover dissolves into the page. No hard edge anywhere |
| Moving wash (`WashLight`, `ui/Flow.kt`) | Behind lyrics and player | Slow. Stops when paused, off screen or with less motion |
| Frosted glass (`frosted`, `Strip`) | Messages, button strips, notes over pictures | Clear, never a dark veil. Not on every surface |
| Perspective (`Fan`, `Rack`) | Carousel, wheel, records room | Real corners through a matrix, neighbours fall into the dark |
| Grain | Nowhere yet | Allowed as a very faint still layer on large glows to hide banding, if a phone shows banding. Never as decoration |

Every effect is drawn, not laid out, and must cost nothing at rest. No bitmap is decoded on the main thread.

## Movement

All movement is `Moves` in `ui/Look.kt`: springs that can change their mind half-way.

| Role | Spring (stiffness, damping) | For |
|---|---|---|
| `press` | 1400, .80 | Finger lands |
| `release` | 420, .62 | Finger lifts, a little soft |
| `open` | 400, 1.0 | Page, sheet, player |
| `settle` | 700, .86 | Chip, heart, row |
| `fade` | 900, 1.0 | The only movement left with less motion |

- A page opens **from** what was touched: `rememberLift()`, `Modifier.leaves`, `Modifier.lands`. Back returns it to the same place, even after scrolling.
- Follow the finger first, spring afterwards with its speed. Never put a spring between a finger and typing, scrolling or dragging.
- Any movement can be reversed half-way without a jump. No animation delays a tap, and none is needed to understand a page.
- Launch: a sweep and small zoom of 160 to 250 ms at most, only while real work happens, skipped when coming back.
- **Less motion** (the phone's setting or the app's own) keeps every feature. Things arrive, nothing travels, loops stop.
- One moving thing at a time draws the eye. Lists never play an entrance again when you return.

## What makes it different

Keep these good before adding more: the records room where the needle starts the song; the burning card; a mood that opens like a hand of cards;
the click wheel; the player that pushes the page up; the cover window sideways; stats as large numbers; the room light that follows the song.

Each playful thing has a plain way to do the same job. Nobody must turn a wheel, drag a needle or tilt a phone to play a song.

## Easy to use and accessible

This is as important as the look. Every page has to pass all of it.

1. **One thumb.** The main action sits in the lower half or has a twin there. Touch areas are at least 48 × 48 dp, even when the drawing is smaller, with 8 dp between them.
2. **Says what happened.** Something visible changes on the next frame after a touch. Waiting names what it waits for. Pending never looks like done.
3. **Undo rather than ask.** Removing, clearing and leaving offer Undo. Only something that cannot be undone asks first.
4. **Never lose my place.** Back returns to the same row, filter and words. So does a phone call, a rotation or the app being closed by Android.
5. **TalkBack.** Every control has a short name, a role and a state ("Playing", "Selected", "3 of 12"). Pictures that only decorate are silent. Order follows the eye.
   Every gesture has a spoken action: swipe on a cover, drag to reorder, wheel, needle, side bar, message. A page announces its title once.
6. **Contrast.** Text at least 4.5 : 1, large text and icons 3 : 1, measured on the real picture behind it, for the brightest cover you can find (white, yellow, lime).
   When a cover is too bright, deepen its light. Do not add a dark veil across the page.
7. **Never colour alone.** The chosen filter also has a state for TalkBack and a brighter edge. Errors have words.
8. **Large text.** At 130 %, 160 % and 200 % nothing is cut, overlaps or hides a button. Grids lose a column first (`fontScale` in `LibraryPage.kt`, `Recent.kt`).
9. **Languages.** Tamil and Hindi titles are taller and longer. Check them in rows, cards, lyrics, player and widget.
10. **Keyboard and switches.** Everything can be reached with Tab and arrows, focus is visible (a 2 dp white ring in `press`), Escape goes back.
11. **Quiet by default.** Touch feedback only for deliberate acts, and it can be turned off. Sound never starts by itself.
12. **Plain words.** "Couldn't reach the catalogue. Try again." with a button that really tries. No codes, no jargon, no exclamation marks.
13. **Weak phones and weak networks** get the same features with cheaper light, never fewer controls.

## Before you call a screen finished

- Thumbnail test: at 10 % size you can still tell which page it is and where to look.
- One bright thing. If the second look goes to a button, the button is too loud.
- Swap test: with another app's name on it, would it still fit? Then it needs more of its own idea.
- Put the photo next to the reference it came from, and next to the old app's page in `apps/mobile`.
- Take one thing away. If nobody would miss it, leave it out.
