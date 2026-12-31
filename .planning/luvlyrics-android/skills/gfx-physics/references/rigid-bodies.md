# Rigid Bodies

## Selection

CCD for fast small objects; sleeping reduces solver churn while maintaining stable stacks.

## Techniques

### Sequential impulses

Solve contacts with restitution, friction and warm starting; test stacked bodies. Clamp normal impulse to nonnegative and friction to a Coulomb cone; investigate jitter at low speed.

### Continuous collision detection

Sweep fast bodies against colliders, handle time of impact; verify tunneling prevention.

### Sleeping islands

Group bodies connected by contacts/joints and sleep after bounded low-velocity interval; wake connected island on new impulse.

## Further reading (optional)

- [Macklin, Müller and Chentanez, XPBD (2016)](https://mmacklin.com/xpbd.pdf)
- [Real-Time Rendering resources](https://www.realtimerendering.com/)
