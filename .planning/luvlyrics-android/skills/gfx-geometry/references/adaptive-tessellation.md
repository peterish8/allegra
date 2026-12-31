# Adaptive Tessellation

## Selection

Only tessellate for displacement/curvature that changes silhouette; normal maps suffice for unresolved relief.

## Techniques

### Adaptive tessellation

Subdivide by projected error and synchronize shared-edge factors; on APIs without tessellation use offline or compute-generated patches.

### Displacement mapping

Expand bounds by displacement amplitude and sample a compatible mip level; verify silhouettes and shadows.

### Crack-free edge factors

Quantize edge subdivision from shared endpoint/projected error and synchronize neighbors; test patch boundaries across camera movement.

## Implementation detail

For shared triangle/quad edges, evaluate each edge in a common camera/projected coordinate space and derive subdivision from length plus curvature/displacement error. Quantize symmetrically and cap the factor. Both incident patches must agree on the factor and edge sample positions. For a compute fallback, count output triangles first, prefix-sum counts, emit vertices/indices into bounded buffers, and draw indirectly if supported. A pre-tessellated mesh or adaptive offline subdivision is a valid lower-tier option. Test high displacement next to a low-detail tile, extreme FOV changes and a rapidly moving camera; independent patch refinement typically produces T-junctions.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
