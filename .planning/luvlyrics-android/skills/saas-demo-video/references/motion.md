# Motion

Everything is a pure function of the scene clock (seconds, `useContext(Clock)`). No CSS transitions, no timers, no
`Math.random()`. Springs run at 60 fps from `(t - delay) * 60`.

## The soft text landing (the signature)

`<Say text="…" y={130} size={92} d={0.15} step={0.2} />` from `engine/say.tsx`. Each word:

| Property | From → to | Notes |
|---|---|---|
| opacity | 0 → 1 | `p * 1.5`, so it is readable before it settles |
| translateY | 0.35 em → 0 | removed entirely at rest, so type stays sharp |
| blur | 14 px → 0 | this is what makes it feel soft |
| colour | light blue → line colour | over 0.45 s, starting 0.22 s after the word |
| spring | damping 20, mass 0.6, stiffness 150 | no bounce |

`step` is the gap between words: 0.09–0.13 s for a quick line, 0.18–0.28 s to follow a voice. Set `d` and `step` so the
word lands as it is spoken. Weight 560, letter-spacing −0.025 em, centred, one line.

## The other moves

| Name | Where | Behaviour |
|---|---|---|
| `Beat a b` | `say.tsx` | shows from `a`; leaves over 0.24 s growing 6 %, blurring to 12 px, fading. How one thing hands over to the next. |
| `Rise` | `say.tsx` | the one object of a shot: up 200 px with a 20° tilt, lands flat (`lift` spring). |
| `In` | `motion.tsx` | any card: give `from={{y, s, rx}}` and a spring. Blur follows the distance left. |
| `Pop` | `blocks.tsx` | small things: up 40 px and from 85 % (`snap`). Crowds stagger 0.012–0.055 s, steps 0.35–0.45 s. |
| `Tick` | `blocks.tsx` | scale from a spring; lands 0.35–0.4 s after the one before. |
| Shot exit | `Stage` | last 0.3 s: cubic ease-in, scale 1.06, blur 14 px. |
| Photo | `Plate` | slow push, 0.6 % per second; night dissolves to day over 0.2–2 s. |

Springs (`PHYS`): `lift` for cards (one small overshoot), `snap` for chips and buttons, `settle` for backgrounds, `drop`
for something that should bounce, `word` for text.

## Building a scene

```tsx
const Few = () => (
  <Stage bg={3}>                                  {/* 3 = dot wave; 'day' | 'night' | 'gold' = photo */}
    <Say text="Only a few get through." y={130} size={92} d={0.25} step={0.14} />
    {items.map((_, i) => <Pop key={i} x={…} y={…} w={184} h={190} d={0.02 + i * 0.012}>…</Pop>)}
  </Stage>
);
```

- Canvas 1920×1080, positioned absolutely. Headline at y 100–130; the content block below it, centred.
- The picture must show the sentence: "hundreds apply" is a pile, "only a few" is a grid with three lit.
- Add the scene to `SCENES` under the name used in `film.json`.

## The workflow window

One scene (`flow`) spans the intro and the four steps. Inside it: `Window` (never re-enters), `StepCards` first, then
`Tracker` plus one `Beat` per step holding a `Head` and a few `Box` cards. Take times from `film.json` (`at('step2')`),
never as literals, so retiming the voice does not break the picture. The window's content area is x 286–1634,
y 430–900.

Keep sizes large: card text 30 px and up, headlines 56 px inside the window, 84–100 px outside it.

## Checking

Stills at moments mid-step and just before each cut. Look for: empty frames, text under a card's corner marks, two
things competing, anything smaller than 22 px. `WebGL unavailable` means a render without `chromiumOptions {gl: 'angle'}`.
