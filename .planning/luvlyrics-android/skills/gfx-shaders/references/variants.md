# Variants

## Selection

Specialize stable branches; avoid combinatorial explosion for dynamic features.

## Techniques

### Specialization constants

Compile meaningful variants instead of dynamic branches where profitable; track cache size.

### Shader debugging

Expose false-color normals, linear depth, roughness and NaN markers; use capture tools and minimal repro.

### Shader permutation control

Enumerate independent material/features, collapse unused combinations and precompile representative variants; test fallback pipeline and cache misses.

## Further reading (optional)

- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)
- [Khronos Vulkan documentation](https://docs.vulkan.org/spec/latest/)
- [Apple Metal](https://developer.apple.com/metal/)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
