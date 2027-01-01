---
name: ui-unified-app
description: Design, build, redesign, or refine an app as a coherent human-centered experience using Prodit and Rosit-inspired motion, physical transitions, morphing, continuity, and behavior-driven verification. Use when unified app feel or motion craft is part of the request.
---

# Unified app: feature, behavior, experience and motion

Create an app that feels like one coherent place, with a motion language informed by Prodit and Rosit. Adapt the character to the product; do not copy their palette, imagery, brand, metaphors or layout. Motion matters, but the user's task, direct input, accessibility and performance come first.

## Work in the requested mode

- **Explain or plan:** inspect the relevant product and produce a concrete direction; do not edit product code unless asked.
- **Existing app:** inspect the experience, components, motion and state before changing them. Preserve working behavior, product identity, user data and unrelated edits.
- **New app:** derive the system from the product, audience, device and core journey; implement the authorized scope rather than stopping at a moodboard.
- **Targeted fix:** limit changes to the requested flow and its dependencies; do not impose a whole-app redesign.

Follow the user's scope, stack, creative choices and existing workflow. Reuse appropriate tokens and libraries. Prefer real product behavior to ornamental demos. This skill does not itself authorize external publication or delegation.

## Use FBX: feature, behavior and human experience together

For the most important repeated journey, establish:

1. **Feature:** who is doing what, what success means, and what must remain working.
2. **Behavior:** actual input, state owner, visible result, intermediate states, interruption, cancellation, failure and recovery. Distinguish immediate acknowledgement from completion.
3. **Experience:** what the person sees and understands, what they can do next, what stays anchored, and how touch, focus, waiting, haptics and accessibility feel. Treat impressions as hypotheses to observe, not facts established by a spec.

Trace actual UI and state before changes. Pick the smallest complete journey and implement it end to end when authorized. Replay the task, reversal and a plausible failure. This is behavior-driven craft **and** an explicit contract: a checklist alone cannot prove that an interaction feels good.

For each important state, identify what changed, what the person knows, and what they can do next; check pending versus complete, focus, drafts, accessibility and reduced motion. Give each material expectation an observation method and name the start/end points of any timing measurement. The self-contained human experience and polish workflow is in [references/experience-and-morphs.md](references/experience-and-morphs.md); apply it when designing or changing a user-facing journey.

For an existing flow, observe the real path and capture a repeatable baseline, such as steps, lost focus, confusing feedback or work that must be re-entered. State the contract to preserve. Address the friction that blocks completion or repeatedly costs effort, using existing patterns where suitable; make changes only when authorized. Replay the same path and a likely regression such as cancellation, rejection or keyboard use. Compare matched successful work; label subjective judgments and unverified outcomes. An experience earns return visits by making useful work easier and trustworthy, not by trapping attention or promising retention.

## Create one connected world

- Establish an appropriate persistent spatial idea: a workspace, stage, surface or coherent shell. Preserve navigation, scroll, content, draft, focus and selection state as appropriate.
- Let meaningful objects retain identity between states. Coordinate bounds, corners, clip and opacity when source-to-destination transforms improve orientation. If there is no credible shared object, use a clear lightweight transition rather than a misleading morph.
- Centralize a small set of typography, spacing, shape, surface, icon, interaction and motion roles. Related controls should feel related while allowing product-specific expression.
- Choose hierarchy and texture intentionally. Material, depth, light, grain, layers and ambient graphics can add character, but must remain readable, performant and useful. Do not force blur, glass, noise or bounce onto every surface.
- Design the journey, including empty, loading, failed and restored states, rather than isolated screens.

## Motion is a product system

Design the purpose of each movement: immediate press feedback; direct manipulation; navigation and morphs; restrained entry/exit choreography; meaningful success; optional subtle ambient life. Motion should be responsive, interruptible, spatially coherent and appropriately weighted. Reversal must not snap to a stale start state. Follow the finger; settle with position and velocity where appropriate. Do not add spring lag to ink, typing, scroll or other precision input.

Use a few shared named roles and tune them in context. Prefer established platform APIs. Reuse or port the Prodit/Rosit model only when needed and verify on the target platform; custom physics is not mandatory.

The references are Kotlin and JavaScript examples, not a required stack. For React Native, Flutter, SwiftUI, native Android, web, desktop or any other app, translate the behavior and state model into the project's own language, framework and existing animation tools. Preserve interaction semantics and tune native parameters; do not insert Kotlin into an incompatible project or assume its constants are portable. If the exact engine is explicitly requested, port and verify its equations and timing rather than merely using a visually similar preset.

- For the actual model, source values and caveats, read [references/motion-engine.md](references/motion-engine.md).
- For human workflows, morphs and motion graphics, read [references/experience-and-morphs.md](references/experience-and-morphs.md).
- For platform adaptation and proof, read [references/platform-and-verification.md](references/platform-and-verification.md).
- For phone ergonomics, task hierarchy, compact layouts and habit-forming usefulness, read [references/human-product-design.md](references/human-product-design.md) when designing or substantially revising an app. Adapt to the actual users rather than assuming everyone uses the same grip.

## Deliver and verify

Implement or describe a compact contract for the journey, stable anchors, states, gestures, motion roles, interruptions, reduced-motion outcome and recovery. Observe the rendered interaction when practical, including rapid retaps, reversal, cancellation, back navigation, state restoration, keyboard/screen reader and reduced motion. Check a neighboring flow after changes. Measure performance where appropriate; screenshots or unit tests alone do not establish smoothness or usability. Report unobserved behavior and limits plainly; do not claim a frame rate or improvement without evidence.
