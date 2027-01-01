# Toon Shading

## Selection

Choose controlled shadow ramps and palette before adding linework.

## Techniques

### Cel shading

Quantize diffuse into artist-controlled bands, preserve light direction and shadow shape. Antialias narrow band transitions using a derivative-sized smoothing region instead of broad gradients.

### Ramp textures

Use NdotL plus controlled offsets, sample with stable filtering; check band transitions under animation.

### Band antialiasing

Smooth threshold by derivative-sized interval where appropriate, keeping interior bands flat; inspect animated silhouettes and light motion.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
