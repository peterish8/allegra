# The owner's references

These pictures belong to their designers. They are here so an agent can see what the owner means. Take ideas about shape, light, spacing and
movement. Never copy the artwork, photos, logos or names, and never ship these files in an app. They are not covered by this repository's licence.

Look at all of them before you design anything. The newest ones (04 to 08) decide the theme.

| File | Given | What it is | What to take | Where it is in the app |
|---|---|---|---|---|
| `01-burning-edge-gallery.jpg` | 2026-12-30 | Gallery app by @krisstinadiz: a large card whose edge burns orange, pills under it, uneven mosaic of round pictures | One bright object per page; light at the edge, dark inside; big light + bold type on two lines; mosaic of different sizes | "Put on a record" card and "Made for you" mosaic on Stream: `ui/Ember.kt` |
| `02-cover-flow-window.jpg` | 2026-12-30 | A wide black box with covers turned away on both sides | Real perspective, neighbours fall into the dark, title on the front cover | "Popular now" (`ui/CoverFlow.kt`), player on a phone held sideways (`Sideways` in `ui/PlayerSheet.kt`) |
| `03-click-wheel-player.jpg` | 2026-12-30 | Player whose cover melts softly under the title, with a click wheel below | The melt; one physical control you can feel | `Art.haze` in `ui/Stage.kt`, optional wheel in `ui/Wheel.kt` |
| `04-steps-big-numbers.jpg` | 2026-12-30, newest set | Step counter: black page, very large thin coloured numbers, blue light rising from below, a sentence with bold numbers | Numbers as the picture; light from below; a sentence instead of a table | Listening stats: `ui/Figures.kt`, `ui/StatsPages.kt` |
| `05-film-app-outlined.jpg` | newest set | Film app: near-black, outlined round buttons, white chosen pill, very round pictures, frosted strip of buttons over a picture | Neutral black, thin outlines, the strip | `HeadKey` in `ui/Bar.kt`, `Strip`, `Bend` and `rim` in `ui/Look.kt` |
| `06-velora-fan-of-covers.jpg` | newest set | Velora music app by @uix.vikram (light): covers fanned like a hand of cards, title and a small control pill under it | The fan. In dark colours only: the owner said "ofc dark themed!" | Playlists and mixes: `ui/Hand.kt` |
| `07-search-glowing-pill.jpg` | newest set | Search app: near-black, thin-edged fields, the chosen pill glows, large round pictures | The glow belongs to the chosen thing only | `Chip` with `halo` and `lamp` in `ui/Look.kt` |
| `08-meditation-black.jpg` | newest set | Meditation app: pure black, tilted stack of cards, frosted menu, thin-lined tiles | Calm, much empty black, one picture carries the colour | Page rhythm everywhere; sign-in pages of Blend, LuvLink, World Cup |
| `09-old-app-mini-player.jpg` | from the old LuvLyrics folder | Small dark player over a photo | Dark card with a soft thick rim; buttons as quiet discs | Not used directly yet; useful for the widget |
| `10-old-app-record-player.jpg` | same | A record player drawn as a pill | A physical object with weight | Only for the records room, never Now Playing |
| `11-old-app-record-card.jpg` | same | Record with the cover as its label, on a soft grey card | Same | Records room: `ui/RecordsPage.kt` |
| `12-pinterest-page-pushed-by-player.jpg` | 2026-12-30 | Frames of [this pin](https://in.pinterest.com/pin/257197828717729247/): the player grows from below and pushes the page up as one sheet | The page and the player are one object | `pushed` in `ui/Room.kt`, `ui/PlayerSheet.kt` |
| `13-pinterest-record-shelf.jpg` | 2026-12-30 | Frames of [this pin](https://in.pinterest.com/pin/821414419583945641/): sleeves on a shelf, one comes out, the needle starts the song | Play as an act of the hand | `ui/RecordsPage.kt`, `ui/Rack.kt` |

Also given: [MOOUN music app on Behance](https://www.behance.net/gallery/206512053/MOOUN-Music-App-UX-UI-Design/modules/1172522315). Taken from it: lit
rings and calm sign-in pages. Its waveform was skipped on purpose, because we have no real waveform data and a drawn one would be fake.
