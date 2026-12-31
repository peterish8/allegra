---
name: fbx-benchmark
description: "Compare runtime, latency, throughput or cost on matched workloads. Use for measurement and performance claims. Route implementation requests to optimization."
---

# Test a performance claim

Define the decision, primary metric, meaningful change and correctness guardrails before measuring. Separate acknowledgement from useful completion.

1. Match inputs, versions, concurrency, environment and cache state. Count attempts, successes and failed work in both arms. Reject comparisons that skip required work or change the endpoint being timed.
2. For authorized bounded runs, separate warmup and cold starts. Repeat unchanged trials to estimate noise. Alternate baseline and candidate order. Keep raw samples and failures. Never load remote systems without permission.
3. Isolate one variable between versions. Recheck correctness and cost at the real caller.
4. Report units, sample size, success rates, median and spread. Compute tail metrics from individual end-to-end samples. Never add stage percentiles or discard timeouts silently. Mark inconsistent or noisy results inconclusive.

Give a reproduction command, limitations and the decision supported by the data. Stop at measurement unless edits are requested.
