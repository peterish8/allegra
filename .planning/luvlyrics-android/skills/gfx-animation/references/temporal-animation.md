# Temporal Animation

## Selection

Compare resampled poses at 30/60/120 Hz; measure root displacement and joint error.

## Techniques

### Quaternion slerp

Choose shortest path and normalize; avoid Euler discontinuity. Negate one quaternion when their dot product is negative; use normalized linear interpolation for almost identical rotations.

### Fixed-timestep update

Sample simulation at consistent ticks and interpolate display; test 30/60/120 FPS equivalent poses.

### Animation compression

Quantize rotations and translations with per-bone error thresholds, test cumulative end-effector error after decoding at target sample rate.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
