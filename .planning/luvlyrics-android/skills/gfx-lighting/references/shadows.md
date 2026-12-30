# Shadows

## Selection

Choose cascades for sun-scale coverage; contact shadows are local supplements, not standalone lighting.

## Techniques

### Cascaded shadow maps

Split camera frustum, stabilize texel snapping, blend cascade transitions; check swimming during camera motion.

### PCSS

Blocker search followed by variable-radius filter; compare contact hardening and cost versus fixed PCF.

### Contact hardening

Use blocker distance and emitter radius to increase penumbra with separation; compare against area-light reference and near-contact shadow.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
