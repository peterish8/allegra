# Bloom Lens

## Selection

Bloom is scattered light approximation; physical highlights and exposure should work without it.

## Techniques

### Bloom

Extract or downsample HDR highlights, multiscale blur and composite before display mapping; avoid bleaching all surfaces.

### Lens flare

Use visibility-tested ghosts and streaks from bright emitters; ensure stable offscreen behavior.

### Bloom threshold in exposure space

Use luminance threshold and soft knee relative to exposure then composite in linear HDR; test small bright emitter and ordinary surfaces.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
