# Fluids

## Selection

Use shallow-water for depth-averaged flow, FLIP/APIC for volumetric free-surface simulation.

## Techniques

### Shallow-water simulation

Evolve height and horizontal momentum with stable CFL bound; preserve mass and handle wet/dry interfaces.

### FLIP/APIC

Transfer velocities between particles and grid, solve pressure, reconstruct surface; reserve for high-fidelity simulation.

### CFL time-step bound

Choose simulation step from grid spacing and maximum wave/advection speed, substep when needed; track volume and boundary leakage.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [Macklin, Müller and Chentanez, XPBD (2016)](https://mmacklin.com/xpbd.pdf)
