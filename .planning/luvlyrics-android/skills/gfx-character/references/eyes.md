# Eyes

## Selection

Model separate cornea and sclera; keep pupil and limbus coherent as eye rotates.

## Techniques

### Corneal refraction

Use convex transparent cornea and recessed iris, physically plausible IOR; verify iris magnification and grazing reflections.

### Tear meniscus

Model thin wet rim with specular response and occlusion; check blink and contact with lids.

### Iris parallax

Recess iris below corneal shell and derive viewing distortion from optical geometry or a calibrated view-dependent UV proxy; inspect extreme angles.

## Implementation detail

Separate sclera, iris, corneal shell and lid geometry. The iris should be behind the cornea so refraction changes apparent depth and viewing angle. For a closed optical model, implement interface refraction using relative IOR, handle total internal reflection and correct outward-facing normals. For raster-only fallback, approximate the apparent iris with view-dependent UV parallax and a cornea reflection layer, explicitly documenting the approximation and avoiding double refraction. Use tearline highlights, lid occlusion and wetness only where anatomy suggests. Verify both eyes from oblique viewpoints and check lid intersection through blinks.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Brent Burley, Physically-Based Shading at Disney (SIGGRAPH 2012)](https://disneyanimation.com/publications/physically-based-shading-at-disney/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
