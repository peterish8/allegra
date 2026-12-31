# Culling

## Selection

Do not use stale depth for aggressive rejection without disocclusion fallback.

## Techniques

### Hierarchical Z-buffer

Conservative projected bounds against depth pyramid; account for reversed Z and camera cuts.

### Frustum/occlusion culling

Cull clusters or instances rather than individual triangles; verify fast movement never drops visible objects.

### Occlusion hysteresis

Keep recently visible objects eligible for a short window and conservatively dilate bounds during rapid camera motion; test pop-in.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
