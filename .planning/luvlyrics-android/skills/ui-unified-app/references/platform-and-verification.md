# Platform adaptation and verification

## Adapt to the user's stack

The goal is a consistent experience, not identical code or pixel dimensions across platforms.

- **Android/Compose:** use platform state, gesture and animation primitives where suitable. Scope work to lifecycle; handle window size, insets, text scale and accessibility. Avoid heavy image work in per-frame paths. Respect system motion preferences across custom and independent animations.
- **Web:** prefer transform and opacity where appropriate; support prefers-reduced-motion, keyboard and focus; pause background loops. CSS transitions alone do not guarantee physical velocity across interruptions. Use a suitable animation API or shared engine where warranted. Watch blur, layout thrashing and perpetual loops.
- **React Native:** use the project's supported animation and gesture libraries and platform accessibility settings. Keep gesture tracking and frame-critical animation on a suitable UI-thread execution path when available; avoid unnecessary JS-thread round trips. Preserve the existing Expo or native workflow and validate on real target devices. Translate the reference physics rather than assuming Android/Compose constants map directly.
- **Flutter:** use the project's animation controllers, gesture system and accessibility settings; handle interruption and lifecycle within its rendering model. Tune spring parameters for the actual units and implementation.
- **Other native:** use the platform's gesture, lifecycle, accessibility and motion APIs; adapt to actual device interactions instead of copying Android constants.

Animation completion is not network or task completion. Preserve authoritative state, user data and actionable failures.

## Verify the human journey

1. Establish a representative task and baseline. Preserve a comparison for a redesign where possible.
2. Exercise a complete rendered flow. Observe spatial continuity, hierarchy, focus, touch response and whether the next action is clear.
3. Retap, reverse midway, dismiss, go back, resize and restore. Check for jumps, duplicated objects, dead controls and lost drafts.
4. Check keyboard/screen reader, large text, contrast and reduced motion. Ensure equivalent outcomes without animation.
5. Exercise a slow operation, failure and interruption; distinguish pending, success and recovery.
6. For movement-sensitive performance work, measure representative hardware and workload. Record device, refresh rate, build and method; report frame timing/jank and input latency only if measured. A 60 Hz frame interval is about 16.7 ms; 120 Hz is about 8.3 ms for the entire frame. Compare equal successful work under matched conditions.
7. Check a neighboring flow; report what was observed, tested, measured and remains unverified.

A screenshot proves a visual state, not smoothness or usability. Unit tests do not prove a human feeling. Small prototypes can settle a real uncertainty, but carry authorized implementation through working states and appropriate verification.

## Matched before-and-after evidence

When testing an existing flow, capture the same actual screen, viewport, input and state before and after: include the important non-happy path when that is the friction being fixed. Record device or browser, dimensions, fixture, revision and exact interaction. Inspect whether a new message or panel shifts the primary action, clips content, steals focus or changes the user's selection; verify reachability at smaller viewports and large text. A truthful recovery can be a substantive UX improvement even when the visual change is small.

If a harness mocks the backend, authentication, gestures or animation primitives, say exactly which parts are mocked and restrict conclusions to what the harness exercised. Matched stills can show layout and feedback; they cannot prove timing, physics, native touch feel or live delivery. For motion claims observe a real animated interaction on the relevant platform, preferably with a video or frame trace; if unavailable mark it unverified. Do not manufacture comparisons, use different states without labeling them, or equate a successful retry in a fixture with live service reliability.
