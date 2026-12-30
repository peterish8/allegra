# Topology

## Selection

Use subdivision for smooth hero mesh, QEM for general LOD; preserve deformation weights and silhouette.

## Techniques

### Subdivision surfaces

Maintain edge loops and crease weights; inspect poles, extraordinary vertices and silhouettes.

### Quadric error simplification

Collapse lowest-cost edges with UV/normal seam constraints; evaluate silhouette and normal deviation.

### Tangent seam preservation

Split vertices at incompatible UV/normal/tangent discontinuities and constrain simplification there; compare normal map seams under grazing light.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
