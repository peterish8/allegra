# Cloth

## Selection

Use collision thickness and self-collision budget separately from bend/stretch tuning.

## Techniques

### XPBD stretch and bend

Solve compliance-scaled constraints with accumulated multipliers; test stiffness across dt and iterations.

### Self-collision

Use spatial hashing and thickness-aware corrections; monitor cloth intersections and solver cost.

### Bending constraint

Constrain dihedral angle or equivalent rest curvature with compliance; test fold retention across timestep and iteration settings.

## Further reading (optional)

- [Macklin, Müller and Chentanez, XPBD (2016)](https://mmacklin.com/xpbd.pdf)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
