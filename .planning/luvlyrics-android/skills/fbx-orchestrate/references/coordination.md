# Coordinate execution

1. Pin the base revision and shared contracts. For each ready slice specify its outcome, allowed files, interfaces, forbidden side effects, evidence and dependencies. Keep one owner for shared schemas and integration.
2. Delegate only when the user and host permit it. Use isolated worktrees or disjoint write scopes. Serialize conflicting edits. Without delegation support, work sequentially and label it a single-agent run.
3. Give each worker only the agreed context and its own acceptance checks. Require a diff, actual commands, outcomes and unresolved risks. On contract drift, pause affected dependents, reconcile the contract and recheck their assumptions.
4. Inspect each diff. Integrate in dependency order and rerun checks against the combined revision. Exercise the interaction between slices, especially retries, shared state and compatibility. Report incomplete work even if every worker claimed success.

## Independent review

When authorized, give reviewers the same immutable diff, original request and evidence without each other's conclusions. Use complementary perspectives such as consumer behavior and failure recovery. Use distinct models only when available and permitted. Never send private code to an unapproved provider.

For each disagreement, identify the smallest reproduction or authoritative contract that settles it. Resolve findings by evidence, preserve unresolved dissent and rerun affected checks after changes. Report actual reviewer types and any fallback. Two passes by one agent are self-review.
