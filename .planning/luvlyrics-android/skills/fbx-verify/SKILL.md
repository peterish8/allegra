---
name: fbx-verify
description: "Check delivered work against known requirements or acceptance IDs. Report pass, fail and unverified with evidence. Use inspection for open-ended defect discovery."
---

# Verify agreed requirements

Freeze the original criteria and target revision. Preserve IDs. For each requirement identify the consumer boundary, the observation that would disprove it and the cheapest check that can produce that observation. Leave product code unchanged during verification.

Inspect the diff and run safe checks in an authorized isolated environment. Exercise a realistic failure for risky changes. Verify durable effects independently of messages. Where feasible show that the test catches a known violation.

Report each ID once, failures first.

- **Fail** when a valid observation contradicts the requirement.
- **Unverified** when evidence is missing, stale, ambiguous or from the wrong boundary. Name the missing check.
- **Pass** when the requested outcome is observed at the target revision under the required conditions.

Record expected versus actual, reproduction and environment. Distinguish self-review from independent verification. Recheck after edits. Never average away a failure or trigger live effects for proof.

For structured handoffs only, read [coverage checks](references/coverage.md) before using the optional Python 3.10+ helper. It checks the report structure, not whether observations are true.
