# Subsurface

## Selection

Use profile diffusion for practical raster; random-walk transport for thin intricate cases offline.

## Techniques

### Subsurface scattering

Choose screen-space diffusion for skin at distance or random-walk transport offline; use scale-aware scattering radius.

### Sheen

Use grazing fiber lobe for textile; test dark and bright fabric without excessive energy.

### Diffusion profile radius

Scale scattering distances in world units per color channel; test identical object at different mesh scale with adjusted physical parameters.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Brent Burley, Physically-Based Shading at Disney (SIGGRAPH 2012)](https://disneyanimation.com/publications/physically-based-shading-at-disney/)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
