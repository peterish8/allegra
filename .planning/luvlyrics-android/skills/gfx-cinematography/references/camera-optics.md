# Camera Optics

## Selection

Choose thin-lens ray samples for offline fidelity; post blur trades occlusion accuracy for speed.

## Techniques

### Focal length

Compute horizontal FOV as 2*atan(sensorWidth/(2*f)); change camera position separately to alter perspective.

### Diaphragm depth of field

Sample finite aperture disk or polygon and focus plane; raster approximation uses circle of confusion and foreground-aware blur.

### Circle of confusion

For post DOF compute signed defocus from physical lens/focus distances, clamp by pixel footprint, and separate near/far occlusion. Test point highlights.

## Implementation detail

A thin-lens implementation samples a point on the aperture and aims from that point at the focus-plane intersection of the pinhole ray. Physical aperture diameter is focal length divided by f-number; keep units consistent. Polygonal sampling yields blade-shaped bokeh, while aperture rotation and anamorphic ratio alter its shape. In a real-time post pass, compute signed circle of confusion from view-space depth and lens parameters, spread near and far contributions separately and handle foreground occlusion. Compare a chart at several depths, bright out-of-focus points and moving foreground edges at constant exposure.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
