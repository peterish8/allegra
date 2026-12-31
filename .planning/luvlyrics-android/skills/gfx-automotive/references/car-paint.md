# Car Paint

## Selection

Separate basecoat, metallic flakes and clear coat; avoid energy double counting across layers.

## Techniques

### Metallic flakes

Use orientation-distributed microflake specular with footprint-dependent filtering; inspect sparkle aliasing. Use analytic or mip-filtered roughness once flakes become smaller than a pixel; test slow camera movement.

### Clear-coat BRDF

Dielectric top lobe over pigmented base with energy attenuation; verify grazing reflections and distinct highlight width.

### Flake antialiasing

Blend resolved flake sparkle toward effective roughness as footprint grows; compare still and slow dolly for temporal sparkle.

## Further reading (optional)

- [Brent Burley, Physically-Based Shading at Disney (SIGGRAPH 2012)](https://disneyanimation.com/publications/physically-based-shading-at-disney/)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
