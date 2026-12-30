---
name: fbx-eval
description: "Compare agent workflows on matched tasks. Use for controlled skill evaluations and scoring, including inconclusive results."
---

# Evaluate a workflow

Before running, define the decision, primary outcome, critical failures and cost measures. Planning grants no permission for paid runs, delegation or live actions.

- Choose a realistic task, a failure case and a trivial control. Keep the rubric and answer key outside agent context. Reserve unseen tasks when tuning.
- Pin revision, model settings, tool access, inputs and budget. Use fresh isolated sessions. Change only the workflow. Verify activation and prevent baseline access to candidate instructions. Alternate order across repeats.
- Save sanitized prompts, outputs, diffs and measurements. Apply identical checks. Blind subjective comparisons where possible. Distinguish agent failures from invalid harness runs.
- Report paired scores, wins, losses, ties, costs, exclusions and uncertainty. Two missing observations are unverified. A critical failure overrides cosmetic gains.

A single pair supports a smoke test only. Without execution, return a trial plan and label outcomes unmeasured.
