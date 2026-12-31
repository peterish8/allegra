# Texture Streaming

## Selection

Budget complete mip chains and format support; avoid unstable residency thrashing.

## Techniques

### Mipmapping

Filter in linear space for color and renormalize normals; test aliasing and alpha coverage.

### Block compression

Choose device-supported BC/ASTC/ETC2 or transcode KTX2; inspect artifacts and budget residency. Compare normal-map error and alpha coverage as well as color PSNR; avoid unsupported formats.

### Virtual texture feedback

Record visible pages via feedback or conservative prediction, request asynchronously and show resident coarser mips on misses; inspect fast motion.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [Khronos glTF 2.0 specification](https://registry.khronos.org/glTF/specs/2.0/glTF-2.0.html)
- [Google Filament rendering documentation (entry point redirects)](https://google.github.io/filament/Filament.html)
