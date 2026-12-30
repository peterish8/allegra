---
name: fbx-optimize
description: "Use to improve latency, throughput, memory, CPU, storage, build time, token use or cost. Explore 100x improvements by default, even when no target is given. For measurement alone use benchmarking."
---

# Optimize

Start every optimization by asking what would make a 100x improvement possible. Use that ambition to challenge the architecture. Preserve the user's actual goal, behavior and constraints.

## Establish the baseline

Identify the consumer, metric, representative workload and unacceptable tradeoffs. Measure successful work, errors and resource use before editing. If blocked, label hypotheses unverified. For advice only, stop after recommending an experiment.

## Challenge the ceiling

Profile the critical path. Estimate the best possible gain if the suspected cost vanished. For extreme goals, check [feasibility](references/ambitious-targets.md).

What work could disappear? Which assumptions force repeated computation or data movement? Compare [structural options](references/structural-optimization.md) before tuning individual operations. Choose the simplest promising change within scope.

## Prove the result

Change one significant variable at a time. Preserve existing tests. Compare outputs and failure behavior against the original. Repeat matched trials, check variation and measure the real caller when accessible. Check [measurement traps](references/performance-traps.md) if work, cache state or costs shift.

Stop at the agreed goal, budget, measured ceiling or diminishing returns. Never weaken correctness to hit a number.

Report target and measured result separately. Include the reproduction command, baseline, sample count, spread, tradeoffs, remaining bottleneck and unverified claims.
