# Visual Diagnostics

## Selection

Render debug views and label suspected versus confirmed cause; no blind post-processing.

## Techniques

### G-buffer inspection

Visualize geometric/shading normals, linear depth, albedo and roughness; identify inconsistent spaces and asset import errors.

### Exposure isolation

Turn off creative grade and vary exposure, test neutral reference; locate clipping or double color transforms.

### Material isolation

Replace materials with neutral rough gray while holding geometry/light constant, then re-enable albedo, specular and normal separately.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)
