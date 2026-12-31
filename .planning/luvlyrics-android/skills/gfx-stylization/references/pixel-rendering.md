# Pixel Rendering

## Selection

Do not mix pixel grid with smoothing/post unless intentionally part of style.

## Techniques

### Pixel-perfect snapping

Render at integer-scaled internal resolution and snap camera/object consistently; avoid subpixel shimmer.

### Palette quantization

Map colors to designed palette in perceptual space, apply ordered dither when appropriate; verify contrast.

### Integer scaling

Render to virtual fixed resolution, snap camera consistently and upscale nearest with integer factor where possible; inspect scrolling.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
