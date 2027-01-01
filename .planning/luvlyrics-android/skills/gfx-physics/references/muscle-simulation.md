# Muscle Simulation

## Selection

Use calibrated FEM only for actual tissue mechanics, reduced proxy or corrective shapes for visual animation.

## Techniques

### Muscle simulation

Use activation-driven fiber contraction within volume-preserving muscle geometry; attach origin/insertion to skeleton, couple skin via sliding.

### Finite element method

Discretize tissue into tetrahedra, solve elastic response with stable integration; use reduced proxy or corrective blend shapes in real time.

### Fiber activation

Drive contraction with normalized activation, rest lengths and volumetric preservation; compare muscle bulge and antagonist pairs over pose range.

## Implementation detail

Begin with an anatomical skeleton and attachment points; set rest fiber directions, rest length and an activation signal in [0,1]. Use active shortening along fibers, passive elastic resistance and near-incompressibility. Couple outer muscle volume to fascia/skin via constraints that allow sliding where anatomically intended, not rigid welding everywhere. FEM requires valid tetrahedra, constitutive model parameters, a stable nonlinear solve and collision handling. In a real-time character, use a reduced mesh/constraint proxy or pose-driven bulge correctives; do not claim true tissue simulation for a blend shape. Test contraction under load, antagonistic bend pairs, volume error and recovery after release.

## Further reading (optional)

- [Macklin, Müller and Chentanez, XPBD (2016)](https://mmacklin.com/xpbd.pdf)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
