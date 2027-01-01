# Reflections

## Selection

Blend SSR with probe or ray-traced fallback; never hide missing offscreen geometry with blur alone.

## Techniques

### Screen-space reflections

Trace hierarchical depth with roughness-dependent rays; provide probe fallback for offscreen misses.

### Ray-traced reflections

Trace roughness-sampled rays and filter temporally; measure acceleration structure update overhead. Use a probe fallback when ray budget is exceeded; compare roughness-dependent noise at equal exposure.

### Box-projected probes

Correct reflection lookup using local proxy-box intersection and blend probe coverage at boundaries; test reflection during camera translation.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
