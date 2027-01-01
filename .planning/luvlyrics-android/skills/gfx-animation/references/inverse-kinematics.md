# Inverse Kinematics

## Selection

Use analytic two-bone IK for limbs, iterative solvers for chains; clamp unreachable targets before solve.

## Techniques

### Two-bone IK

Solve triangle with clamped reach and stable pole vector; test target crossing singularities.

### FABRIK

Forward/backward chain iterations with joint constraints; bound iterations and check endpoint error.

### Foot locking

Lock stance target in world or moving-platform space, blend IK weight around contact events; plot planted-foot drift across the step.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
