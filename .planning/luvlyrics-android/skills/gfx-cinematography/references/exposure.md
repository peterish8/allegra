# Exposure

## Selection

Calibrate exposure using fixed lighting; motion blur and brightness should not be independently inconsistent.

## Techniques

### Physical exposure

Couple aperture, shutter interval and gain/ISO through linear exposure scale; preserve highlight latitude.

### Motion blur

Integrate shutter interval, use velocity buffer or temporal sampling; handle disocclusions and rotating objects.

### Shutter angle

Convert shutter angle and frame duration into exposure interval; integrate motion over that interval, not arbitrary screen blur.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
