# Direct Lighting

## Selection

Treat point sources as approximation of small emitters; use area lights for visible penumbra.

## Techniques

### Area lights

Integrate solid angle or approximate with LTC for polygon emitters; compare penumbra with reference.

### IES profiles

Apply normalized angular intensity distribution to fixture orientation; check total flux and beam shape.

### Inverse-square falloff

Use intensity convention consistent with source units and integrate finite emitter geometry at near range; check illumination at two distances.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
