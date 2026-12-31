# Transmission

## Selection

Thin transparent sheet and closed volume have different paths; track thickness explicitly.

## Techniques

### Dielectric refraction

Use interface IOR and Snell's law, support total internal reflection; distinguish thin glass from closed volumes.

### Beer-Lambert absorption

Attenuate transmitted energy by exp(-sigma_a * distance); verify thickness dependence. For a closed mesh, compute distance between entry and exit; thin-sheet approximations need a declared effective thickness.

### Total internal reflection

Evaluate Snell discriminant for transition from higher to lower IOR; switch to reflection when negative. Check entering/exiting normal orientation.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Brent Burley, Physically-Based Shading at Disney (SIGGRAPH 2012)](https://disneyanimation.com/publications/physically-based-shading-at-disney/)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
