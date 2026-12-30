---
name: fbx-ship
description: "Handle PRs, CI and release readiness for a specific revision. Stop at the requested stage. Merge, deploy or roll back only with authorization."
---

# Track one revision

Resolve repository, base, head SHA, environment and requested stage. If unclear, stay local. A readiness check grants no publication or deployment authority.

1. Review the diff, generated files, migrations and release notes. Exclude unrelated work and secrets. Run project checks and record gaps.
2. For authorized PR work, update an existing PR when possible. Summarize change, risk and evidence. Verify review findings against current code before editing. Retest fixes.
3. Check required jobs and reviews on the latest SHA. Trace the first failure to a product error, runner problem or unresolved cause. Retry only with a reason. Keep the original failure visible if a rerun passes. If monitoring was requested, follow pending jobs through completion or a concrete blocker.
4. Before authorized merge, refresh approvals, branch rules and revision. After a push, recheck affected findings and required jobs at the new head. Never carry an earlier green result forward. Stop on unexpected drift or unmet gates. Guard the expected head and verify the resulting revision.
5. For authorized deployment, confirm artifact, compatibility, health checks and recovery plan. Verify deployed revision and a safe consumer path. Stop rollout on regression. Follow only authorized recovery procedures.

Report the last confirmed stage, SHA, links and blockers. Keep merge, deployment and observed health distinct.
