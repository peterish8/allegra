---
name: fbx
description: "Use for Feature, Behavior, Experience (FBX) requests or end-to-end software changes. Follow the requested scope from planning through verification."
---

# FBX

Read the request, project instructions, nearest caller and relevant tests. Start from observed behavior. Ask only about consequential choices the available evidence cannot settle. For mechanical edits, preserve the affected invariant, run its check and stop.

## Route by the task

Select the narrowest installed skill for the current decision. Load another only when the decision changes. Skip unavailable skills and use the steps below. Never install, delegate or publish implicitly.

| Task | Skill |
| --- | --- |
| Compare source implementations | `fbx-research` |
| Define scope / isolate a bug | `fbx-define` / `fbx-investigate` |
| Specify transitions / consumer feedback / ownership | `fbx-behave` / `fbx-feel` / `fbx-architect` |
| Split work or coordinate authorized reviewers | `fbx-orchestrate` |
| Preserve behavior while simplifying code | `fbx-refactor` |
| Improve performance or resource cost | `fbx-optimize` |
| Design or audit an information-rich workspace | `fbx-craft` |
| Measure performance / compare rendered states | `fbx-benchmark` / `fbx-parity` |
| Discover defects / check agreed requirements / improve a flow | `fbx-inspect` / `fbx-verify` / `fbx-polish` |
| Manage release stages / compare agent workflows | `fbx-ship` / `fbx-eval` |

Carry the same decisions, requirement IDs and evidence forward. Return one answer. Stop at the requested deliverable. Planning and review leave product code unchanged.

## Follow one outcome

1. **Feature.** Name the consumer, intended result and scope boundary. Reuse accepted criteria. Distinguish assumptions from commitments.
2. **Behavior.** Trace success and the failure most likely to escape a test. Identify who owns the durable effect, what must never happen and how recovery ends. For asynchronous work distinguish acceptance, commit and acknowledgement. Reconcile uncertain effects before replay.
3. **Experience.** Describe what the person or caller knows, how long they wait and what they can do next. Separate feedback from completion. Use existing conventions and sourced targets. For internal work, state the preserved contract.

Keep checks inline unless a saved spec is requested. Consult [examples](references/examples.md) only for ambiguous recovery or measurement.

## Build and check

When authorized, reproduce the failure or demonstrate a failing check at the consumer boundary. Implement one complete outcome including safeguards. Rerun the check and nearby regressions. Keep intermediate states safe for existing callers.

Compare the result to the original request. Report failures, gaps and passes with observations, revision and environment as relevant. Mocks establish only what they exercised. Keep unmeasured claims unverified. Fix in-scope failures and recheck.
