---
name: fbx-parity
description: "Compare a rendered UI with a supplied design or prior build. Identify visual and interaction differences, then recheck authorized fixes."
---

# Compare matched states

Establish the reference, target and intended differences. Use authorized assets and fixtures. If the reference is unavailable, identify exactly what is missing.

1. Match viewport, scale, zoom, theme, fonts, locale, data, scroll and motion. Capture the same state. Name any masks or unavoidable differences.
2. Compare bounds, wrapping, typography, spacing, colors and icons. Overlay captures when possible. If several children shift together, compare their offsets relative to the nearest shared parent before adjusting individual elements. Record state, region, expected versus observed measurements and likely cause.
3. Test focus order, keyboard input, resizing and failure recovery separately. For motion, compare the trigger, first feedback and settled state on matching recordings. Still images leave timing and behavior unverified.
4. Edit only when requested. Correct shared layout causes first, preserve accessibility and recapture the original and a second relevant viewport.

Return prioritized mismatches and paired capture references. With source alone, label rendered parity unverified.
