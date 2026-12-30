# Human experience, morphs and flow

Use for product direction, interaction implementation and redesign.

## FBX walkthrough

Start from an actual person and repeated task, not an animation catalog. Inspect the current interaction and nearest state owner. For each important moment capture: the person's intent; what changes and what stays anchored; what is immediately acknowledged versus actually complete; what the person understands and can do next; interruption, error and recovery; and a concrete observation method.

Observe whether the person can complete the task and maintain orientation. Test a second plausible scenario to see whether the design rule generalizes. A technical checklist is necessary where appropriate, but does not prove the interaction feels good.

## Feel and polish in practice

At every meaningful state make clear what changed, what is known or uncertain, and the person's next possible action. Keep immediate response separate from a real save, delivery or other completion. Preserve stable identities, focus, drafts and prior context. Check actual components, pending and active feedback, keyboard focus, accessibility and reduced motion. Decide how to observe each expectation and identify any subjective judgment needing user testing; do not present an imagined response as observed evidence. Define the start and end of any timing measurement; cite an established budget or label a new target as a proposal.

For an existing working experience, observe the actual path, record a reproducible baseline and name the contract to preserve. Examples include the number of actions needed, a confusing error, lost focus or information the person must re-enter. If several issues compete, address the one that prevents completion or repeatedly costs effort. For advice-only requests, recommend the smallest effective change and stop.

When editing is authorized, address the underlying cause within scope using existing controls and conventions where appropriate. Preserve consent, accessibility and existing interfaces. Immediate feedback must handle rejection honestly. Replay the same task and a likely regression, including rejection, cancellation or keyboard use, under matched conditions. For a speed claim measure equal successful work over repeated matched runs and report variation. Report the change, observed outcome and remaining tradeoff; isolate or revert only your own ineffective change when safe.

An example: a form press can respond visually at once, then show pending while the save runs. If saving fails, retain the input, return focus usefully and offer retry; do not show a success animation as if the save had completed. Verify the actual failure path, not just the happy-path animation.

## Continuity and morphing

- Choose stable anchors: shell, navigation, surface, canvas, media, object or position. Focus, scroll and drafts are also continuity.
- For a true shared object, coordinate bounds, position, scale, corner radius, clipping and opacity. Handoff between representations without a double object, flash or missing frame; keep content readable and actions available when sensible.
- Reverse from the current rendered state on rapid back/retap. If the source is missing, scrolled away, reordered or still loading, provide a clear fallback rather than jumping to an invalid location.
- Use direction to express spatial relationships. A sheet moves over a persistent surface; a chosen object can grow into detail. Avoid pretending unrelated objects are the same.
- Let the primary object establish direction; optionally stagger supporting content briefly and cap delay. Exits can clear faster. Do not make repeated tasks wait for choreography.

## Motion graphics and material

Use ambient or illustrative motion when it clarifies a state or supports the identity: a slow environmental layer, meaningful progress transformation or responsive highlight. Content is the focus, interaction comes next, atmosphere last. Pause invisible or unnecessary loops and simplify for reduced motion. Avoid distractions during reading, typing or drawing.

Texture can come from restrained depth, shadow, softness, material transition and tactile feedback; it need not be animated blur or grain. Maintain contrast and readability; watch overdraw and battery. Use haptics selectively for meaningful events, never every frame.

## Recipes

- **Press:** immediate subtle compression or emphasis and natural release; preserve long press and drag.
- **Drag/sheet:** follow the finger, resist meaningful limits, settle on release; support cancellation.
- **Navigation:** retain context, show direction or true object continuity, provide fast back and interrupted-transition handling.
- **State change:** acknowledge immediately; show uncertainty honestly, then success or recovery without losing work.
- **Lists:** animate stable identities, preserve selection/focus and avoid jumps on live changes.
- **Precision:** draw, type, scroll and edit directly; effects must not introduce lag.

In a redesign preserve valued existing behavior and brand. For a targeted fix reuse the system; do not start a full redesign.
