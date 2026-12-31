# Memory

## Selection

Estimate memory including formats, mip chains, MSAA and history buffers, not asset sizes alone.

## Techniques

### Resource aliasing

Reuse transient attachments only when lifetimes do not overlap and barriers are correct.

### Streaming budget

Track resident bytes, asynchronous uploads and eviction hysteresis; test quick camera teleport.

### Transient allocation

Plan render-target lifetimes from pass dependencies; reuse only nonoverlapping compatible allocations and apply correct synchronization.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [NVIDIA ray tracing](https://developer.nvidia.com/rtx/ray-tracing)
- [W3C WebGPU specification](https://www.w3.org/TR/webgpu/)
