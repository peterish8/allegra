# Compositing

## Selection

Separate compositing from color transform; preserve near/far DOF occlusion.

## Techniques

### Premultiplied alpha

Compose in linear space with matching blend state; test transparent edges on dark and bright backgrounds.

### Depth-of-field compositing

Separate near and far blur with occlusion-aware weights; inspect foreground bleed. Dilate near coverage before compositing, and preserve the background behind defocused foreground geometry where available.

### Alpha convention audit

Match premultiplied versus straight alpha at asset import, filtering and blend state; test on dark and bright backgrounds.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
