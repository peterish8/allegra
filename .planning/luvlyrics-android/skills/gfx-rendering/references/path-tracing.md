# Path Tracing

## Selection

Choose hardware RT only when exposed; compute BVH is software tracing with different performance limits.

## Techniques

### Path tracing

Intersect BVH, sample BSDF and emitter, accumulate throughput and radiance until termination; validate against diffuse Cornell-box reference.

### Multiple importance sampling

Combine light and BSDF PDFs with power heuristic; verify no energy bias for small bright lights.

### BVH traversal

Build conservative hierarchy, use nearest-hit traversal and robust ray bounds; test against brute-force intersections on tiny scenes.

## Implementation detail

Use a path state with ray, RGB/spectral throughput beta, accumulated radiance L and depth. At each hit, add emitted radiance with MIS weighting when appropriate, importance sample an emitter for direct light, and then sample the BSDF for the continuation. Update beta by f * abs(dot(n, wi)) / pdf. For delta events use the sampling measure returned by the BSDF, not a solid-angle heuristic. Offset the next ray robustly to avoid self hits. Terminate on invalid PDF or throughput. Reset accumulation when the camera, materials, lights or geometry change unless reliable reprojection handles the change. For interactive compute, design bounce queues or bounded iteration and account for BVH build/refit separately. A ray-traced reflection pass alone is not path tracing.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)
