# Color Pipeline

## Selection

Avoid applying sRGB encoding twice; place grading in explicitly defined scene/display space.

## Techniques

### Tone mapping

Map scene HDR to display range with a monotonic curve and highlight handling; check neutral gray and saturated hues.

### Color grading LUT

Operate in declared working/log space and interpolate accurately; compare chart and skin tones.

### Display transform

Convert scene-linear working primaries to target display, apply tonemap and transfer once; test grayscale ramp and saturated highlights.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
