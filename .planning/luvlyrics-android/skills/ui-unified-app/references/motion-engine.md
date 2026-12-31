# Prodit and Rosit motion engine

Read when implementing or tuning the shared motion model, mapping it to another library, or explaining the source. These paths are optional references, not dependencies; verify current code if present. If unavailable, use this description without claiming inspection.

- Prodit Android: (private prodit repo) app/src/main/java/com/peterish8/prodit/ui/Motion.kt, App.kt and Kit.kt.
- Prodit web prototype: (private prodit repo) design/engine.js and css.js.
- Rosit: (private rosit-last-light-release repo) app/src/main/java/com/peterish8/rosit/v2/Motion.kt and Stage.kt; intent in (private rosit-last-light-release repo) DESIGN.md.

Both custom engines maintain position x, velocity v, filtered target q, destination g, and parameters w and z. Retargeting can preserve position and velocity, supporting uninterrupted reversals. Rosit also provides a velocity-based fling, travel clock and separate ambient beat. Prodit schedules frames while its engine has work. The model is shared, not every scheduling behavior.

## Prodit spring characters

| Role | w | z | Typical feel |
|---|---:|---:|---|
| press | 22 | 0.70 | quick tactile response |
| sheet | 15 | 0.95 | stable, little bounce |
| toy | 11 | 0.42 | expressive settling |
| soft | 9 | 0.60 | gentle movement |
| panel | 10 | 0.86 | controlled structural motion |
| glow | 8 | 0.40 | relaxed, expressive |
| light | 9 | 0.90 | gradual, stable |

These numbers are specific to this custom engine: **not** Compose stiffness or CSS cubic-bezier values. Prodit's Android tap uses a 0.955 pressed scale with different Compose springs on press and release; tune to the control, not as a global rule. The web prototype uses 80 ms per-line stagger and the native stage uses small capped staggering. Rosit often exits faster than it enters. Avoid applying these effects mechanically.

## Model for an intentional port

For elapsed dt, the engine uses n = max(1, ceil(dt / 0.0045)) and h = dt / n. Prodit's frame loop caps elapsed frame time at 0.05 s; Rosit's step receives dt from its caller and also advances a travel clock using pace. The core substep:

```text
omega = w * 1.35
lead = 1 - exp(-w * 1.15 * h)
repeat n times:
    q += (g - q) * lead
    v += (omega² * (q - x) - 2 * z * omega * v) * h
    x += v * h
```

When close to rest, snap to the goal and stop spring work. Prodit uses approximately 0.002 position / 0.02 velocity thresholds; Rosit uses 0.0008 / 0.004. The meaning depends on units. Delays use the appropriate engine/travel time; coordinate timed choreography and cancellation on a defined clock.

Port only if useful. For exact behavior verify initialization (a new key targeted by to starts at its goal), scheduling, delayed goals, retargeting, units, frame clamp, thresholds, lifecycle and reduced motion against the selected source. Target filtering adds lag: direct manipulation should follow the pointer immediately, with spring settling after release. Use platform primitives where sufficient.

## Invariants

- Retarget from the current state without jumping; preserve suitable release velocity.
- Stop unnecessary work at rest and pause invisible content. Handle large/zero timesteps and lifecycle restart.
- Respect system reduced motion across independent animations and loops; keep the final functional state reachable.
- Test initialization, reversal, variable frame intervals, settling, cancellation and reduced motion. Compare sampled traces against the selected engine only when exact portability is requested; otherwise tune for the product.
