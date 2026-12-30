# Soft Bodies

## Selection

Choose shape matching for elastic visual proxies; use validated tet mesh and constitutive model where needed.

## Techniques

### Shape matching

Approximate clusters with best-fit rigid transforms, blend influences; inspect conservation and shape recovery.

### Volume constraints

Enforce signed tetrahedral volume with inversion handling; compare compression and recovery. Keep rest-volume sign consistent and prevent inverted cells from silently satisfying an absolute-volume constraint.

### Tetrahedral inversion barrier

Monitor signed volume/determinant per cell and limit pathological inversion during constraint solve; test compression and release.

## Further reading (optional)

- [Macklin, Müller and Chentanez, XPBD (2016)](https://mmacklin.com/xpbd.pdf)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
