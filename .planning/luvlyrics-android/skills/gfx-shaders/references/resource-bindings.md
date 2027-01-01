# Resource Bindings

## Selection

Prefer explicit binding contracts and lifetime validation over guesses about native struct packing.

## Techniques

### Uniform/storage buffers

Respect alignment and padding for backend, separate per-frame and per-object updates. Check host/shader layout using a deliberately patterned buffer; prefer reflected offsets rather than guessed struct sizes.

### Texture arrays

Index homogeneous layers, validate bounds and sampler compatibility; avoid assuming bindless support.

### Buffer stride verification

Create known per-element pattern in host buffer and inspect shader output; verify offsets, alignment and array stride against backend layout rules.

## Further reading (optional)

- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)
- [Khronos Vulkan documentation](https://docs.vulkan.org/spec/latest/)
- [Apple Metal](https://developer.apple.com/metal/)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
