# Now Playing, bottom menu and Stream header

- Target: the first LuvLyrics (apps/mobile), Apple Music layout, bottom menu, Stream header with the Songs and Playlists shelf.
- Destination: apps/luvlyrics-android, Kotlin and Compose.
- Fidelity: mixed. Layout, sizes, colours and timings follow the old source; pages that grow out of the touched picture are new.

| What | Trigger | Time | From -> to | Easing |
|---|---|---|---|---|
| Card to player | tap, drag, flick | spring | card 64 high, 8 from the sides -> whole screen | Moves.open |
| Cover | same | same | 44 -> full width, 65 % of the height, melting from 75 % down | same |
| Cover to lyrics thumbnail | Lyrics | 520 ms | hero -> 46, corner 8, beside the title | .32 .72 0 1 |
| Lyrics appear | same | from 30 % of the above | 28 lower, clear -> in place | same |
| Line dims | next line | 360 ms | 1 / .62 / .46 / .36 behind, .42 / .33 / .27 ahead | .4 0 .2 1 |
| Up next | button, flick up | spring | below the screen -> half height | Moves.open |
| More card | More | spring | 60 lower, .92 -> in place, out of the More key | Moves.open |
| Songs and Playlists | tap, swipe | spring | one number moves the switch and the shelf | Moves.open |

Picture: cmp.jpg, old on the left of each pair.
