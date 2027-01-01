# Microfacet

## Selection

Keep metal base color in specular response; distinguish perceptual roughness from NDF alpha.

## Techniques

### GGX microfacet BRDF

Combine NDF, Smith masking and Fresnel with correct half-vector PDF; clamp only numerically unsafe denominators.

### Anisotropy

Orient lobe along tangent frame with separate axis roughness; test brushed metal rotated 90 degrees.

### Schlick Fresnel

Derive dielectric F0 from relative IOR and use angle-dependent reflectance; test grazing behavior and white-furnace response with roughness sweep.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Brent Burley, Physically-Based Shading at Disney (SIGGRAPH 2012)](https://disneyanimation.com/publications/physically-based-shading-at-disney/)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
