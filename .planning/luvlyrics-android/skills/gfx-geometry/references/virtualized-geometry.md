# Virtualized Geometry

## Selection

Do not market ordinary LOD as virtualized geometry; verify streaming, cluster selection and memory bound.

## Techniques

### Virtualized geometry

Cluster mesh hierarchy by error, stream pages, select visible clusters against screen-space error; provide coarse proxy on missing pages.

### Meshlets

Group bounded triangles and vertices, store cone and sphere bounds; use mesh shaders only where supported, compute/indirect fallback otherwise.

### Hierarchical error budget

Store conservative parent bounds and monotonic simplification error; select visible hierarchy cut and resident ancestor fallback. Track page misses.

## Implementation detail

Offline: partition triangles into compact clusters, simplify groups into parent clusters while preserving boundaries, generate conservative bounds and a monotonic error metric, and pack pages with parent proxies. Runtime: traverse the hierarchy by projected error, frustum and conservative occlusion; request missing pages asynchronously, render resident ancestors as fallback, and cap visible cluster lists. Avoid holes by selecting a consistent hierarchy cut. Track resident geometry memory, requests, upload time, triangle count and overdraw. Do not describe a conventional three-level LOD system as Nanite or promise identical production behavior.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
