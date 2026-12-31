# Slides

Two to three content slides and a closing one. Content and speaker notes live in `src/deck.json`; build with
`npm run deck`. Slides are full-page images, so the type is exact on any machine but not editable in PowerPoint: say so.

## Layouts (`type`)

| Type | Looks like | Fields | Good for |
|---|---|---|---|
| `tiles` | three textured 01/02/03 squares on one line, night landscape | `title`, `items[3]{title, lines[2]}` | an overview |
| `columns` | headline over the day photo, side paragraph, four columns split by hairlines | `title[2]`, `body`, `columns[4][name, when]` | today vs next |
| `stack` | headline left with the last line blue, three or four textured hard-edged cards right, night landscape behind | `title[3]`, `items[3-4]{icon, title, lines[2]}`; icons `case`, `scale`, `trend`, `chat` | **the default feature slide**; the user picked it |
| `cards` | immersive card grid: photo card with a check panel and chips, a hub with four items flowing in, a wide blue card with a paper stack and a big number, a tall app card | `check{title, body, panel, rows[3], chips[3]}`, `hub{title, body, nodes[4]{who, score}, note}`, `wide{title[2], body, from, to, numeral, caption, who, paper{title, sub, bars[2], last}}`, `app{pill, title, body, search}` | a busier feature slide, only when asked for something immersive |
| `numeral` | one big thin number lit from the middle: soft beams, thin bars, two lines, a pill, the logo | `numeral` (2 characters), `line`, `strong`, `pill` | the one big idea; only a real or planned figure |
| `thanks` | pale left half, photo and mark on the right | `title[2]`, `url` | the close |

Lines are fixed arrays or fixed boxes: keep text about the length of the sample ones. In `cards`, `**word**` makes it bold; chip words are about six letters, or the row overflows.
The sample deck uses `tiles`, `columns`, `stack`, `thanks`; `cards` and `numeral` are spares.

## Rules

- Boxes in a row sit on one straight line (no raised third), and stacked boxes stay compact: the user rejected both a
  staggered row and big tall boxes.
- If the PowerPoint is open on screen it is locked; `make-pptx.py` then saves a `-v2` copy: tell the user which to open.
- No glow and no soft components: no big radius, blurred shadow or glowing rim. Use the textured `Panel` (grain, dot grid,
  corner marks) with a small corner and a solid step shadow, over the night landscape.
- `cards` and `numeral` are soft, glowing styles from before that rule: use them only if the user asks for one.
- No footer bar, page numbers or small labels above headlines: the user removed them all.
- No two slides in a deck share a layout; two tile slides were rejected as looking the same.
- For a feature slide use `stack`. The user rejected plain light rows, then chose this over the busy card grid.
- Anything that looks like data on a card (names, scores, counts) is made up: mark it "sample".
- On the closing slide the product name sits under the logo, large, and nowhere else.
- One idea per slide; the user asked for simple, well-designed slides, not dense ones.
- Plans are written as "will" and marked "Next"; only what ships today is "Today".
- Name each feature by its plain real word ("compiler", "ATS integration") and say what we do with it: "We will add a
  compiler for the DSA coding round." The user rejected clever titles that left the word out.
- If you suggest a feature of your own, say it is a suggestion so the user can drop it.
- When the user sends reference images, follow their layouts and keep our colours and photos. Add a layout to
  `deck.tsx` rather than bending an existing one.
- Render the sheet (`out/deck/sheet.jpg`) and look for text touching art, orphan words and uneven spacing.
