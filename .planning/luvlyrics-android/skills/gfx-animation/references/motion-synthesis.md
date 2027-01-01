# Motion Synthesis

## Selection

Prefer phase-aligned blend spaces for small clip sets; motion matching needs broad coverage and search budget.

## Techniques

### Motion matching

Search pose/trajectory features with normalized weights, align root and inertialize transitions. Validate feature-search latency, trajectory tracking and contact continuity on turns and stops.

### Blend spaces

Interpolate clips by speed/direction after phase alignment; inspect start/stop and foot contact.

### Inertialization

Capture pose and velocity offsets when switching clips; decay offsets continuously. Test sharp direction changes for velocity spikes and foot sliding.

## Further reading (optional)

- [Real-Time Rendering resources](https://www.realtimerendering.com/)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
