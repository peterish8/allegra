# Rigging

## Selection

If deformation collapses with correct weights use DQS; when volume is excessive, use pose correctives.

## Techniques

### Dual quaternion skinning

Blend normalized dual quaternions with hemisphere consistency; inspect twist versus linear blend.

### Corrective shapes

Drive local deformations from joint angle and add after base skinning; test extreme poses.

### Skin-weight normalization

Normalize weights after influence pruning; retain joint coverage along bend axis. Compare elbow twist and shoulder elevation against unskinned rest geometry.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
