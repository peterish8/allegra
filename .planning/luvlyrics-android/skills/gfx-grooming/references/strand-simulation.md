# Strand Simulation

## Selection

Simulate guides not all render hairs; collision proxies and substeps matter more than strand counts.

## Techniques

### Strand-based hair simulation

Integrate guide particles with stretch and bend constraints, pin roots and collide against head/shoulders.

### Substeps and shock propagation

Increase substeps for fast motion, damp residual velocities; test head turns and no explosive stretching.

### Bend compliance

Use rest curvature and XPBD bend constraints with timestep-scaled compliance; pin roots, validate stretch, collisions and rebound after motion.

## Implementation detail

Simulate guide control points in a fixed-step solver: predict positions from velocity and external acceleration, pin roots to posed scalp, solve segment length and bending constraints, resolve collisions against signed-distance/capsule proxies, then derive updated velocities. Interpolate render children from simulated guides while retaining their rest offsets. Subdivide long segments near contact, bound time steps and tune damping rather than allowing hair to stretch. For long hair, include body contacts and test fast turn, jump, rest and recovery under the same seed. For cards, deform a coarse ribbon skeleton instead of making each texture strand a particle.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Brent Burley, Physically-Based Shading at Disney (SIGGRAPH 2012)](https://disneyanimation.com/publications/physically-based-shading-at-disney/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
