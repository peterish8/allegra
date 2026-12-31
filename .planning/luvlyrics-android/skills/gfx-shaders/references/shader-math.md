# Shader Math

## Selection

Avoid excessive fractal noise octaves; remove frequencies finer than footprint.

## Techniques

### Derivative-aware noise

Use fwidth or explicit mip/footprint; remove frequencies beyond pixel resolution. Compute footprint in the coordinate system of the noise, not the framebuffer alone.

### Signed distance fields

Sphere trace conservative distances with step cap and epsilon; handle nonuniform transforms safely.

### Derivative-safe branch

Evaluate texture gradients outside nonuniform control flow or use explicit gradients where needed; compare mip selection at grazing surfaces.

## Further reading (optional)

- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)
- [Khronos Vulkan documentation](https://docs.vulkan.org/spec/latest/)
- [Apple Metal](https://developer.apple.com/metal/)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
