# Effects Compositing

## Selection

Resolve premultiplied alpha and depth convention; soft particles prevent hard intersections but not incorrect ordering.

## Techniques

### Distortion

Sample scene color with normal-driven offset and depth-aware masking; avoid refracting foreground.

### Soft particles

Fade against scene depth near intersection, handle reversed Z and linearization; test near walls.

### Depth-aware distortion

Offset scene-color sampling but reject samples crossing foreground depth discontinuities; compare effect intersecting solid geometry.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [Macklin, Müller and Chentanez, XPBD (2016)](https://mmacklin.com/xpbd.pdf)
