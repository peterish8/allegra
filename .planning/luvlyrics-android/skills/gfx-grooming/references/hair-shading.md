# Hair Shading

## Selection

Use melanin for absorption and fiber lobes for highlights; avoid diffuse-only coloring.

## Techniques

### Melanin-based hair color

Map eumelanin/pheomelanin mix to absorption, not diffuse pigment; test blond/brown/red under neutral light.

### Marschner scattering

Model R/TT/TRT lobes using longitudinal and azimuthal terms; use cheaper anisotropic lobe for cards.

### Fiber transmittance

Estimate aggregate attenuation through overlapping fibers with deep shadow or coverage-aware approximation; compare backlit blond versus dark swatches.

## Implementation detail

Use a physically motivated absorption mapping from melanin concentration and pigment ratio. Feed absorption into the fiber model's internal transmission paths. Treat longitudinal roughness, azimuthal roughness and index of refraction separately; a single surface GGX lobe does not reproduce transmitted lobes. Use tangents along strands and evaluate lighting in the local fiber frame. Deep shadow/transmittance or a suitable approximation is important where fibers overlap. Compare a swatch under frontal, back and grazing light. Avoid sampling arbitrary RGB base colors for melanins while calling the result spectral.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Brent Burley, Physically-Based Shading at Disney (SIGGRAPH 2012)](https://disneyanimation.com/publications/physically-based-shading-at-disney/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
