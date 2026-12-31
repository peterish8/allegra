# Camera Movement

## Selection

Use world-space camera damping and avoid uncontrolled FOV shifts during tracking.

## Techniques

### Dolly vs zoom

Move position for parallax, change focal length for magnification; keep deliberate subject framing.

### Camera damping

Critically damp position/rotation and limit acceleration; test tracking under sudden target motion.

### Parallax staging

Select near, mid and far anchors, then move through scene with consistent optical axis; compare apparent relative motion across layers.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
