# Cleanup contract (shared by ponytail-session-allegra and ponytail-entirecodebase-allegra)

Read once per session and reuse it. Explicit invocation authorizes reversible, evidenced
cleanup inside the declared scope; no second approval round. It does not authorize contract
retirement, feature removal, destructive data changes, deploys, pushes, PRs or releases.

## Ladder

Understand the real flow first, then stop at the first rung that holds: remove the behavior
or code; reuse what the repo already has; stdlib; platform primitive; installed dependency;
the smallest readable change. Shorter syntax is not simpler. Never add a utility framework to
remove two small copies.

## Eight categories

Check every category inside the scope. Mark an irrelevant one `N/A: <reason>`; never skip
one silently.

| # | Category | Inspect |
| --- | --- | --- |
| 1 | Dead code | Functions, modules, files, components, routes, RPCs, variables, imports, exports, types, props, state, deps, unreachable branches. Judge reachability from entrypoints, not reference counts: a cycle of unused files references itself. |
| 2 | Duplicate logic | Same behavior in several places. Name the surviving owner and any semantic difference. Generated mirrors are not manual copies. |
| 3 | Unused UI | Components, screens, styles, assets, motion tokens, handlers, obsolete controls. Check routing, lazy loading, flags, responsive variants, native registration, deep links. Retired on purpose and disconnected by accident need different fixes. |
| 4 | Unnecessary complexity | Redundant state or effects, dead options, pass-through layers, duplicate state machines, costly algorithms, abstractions with no second use. Show the simpler equivalent. File size alone is not a finding. |
| 5 | Legacy | Retired providers or adapters, old compatibility paths, finished one-off tools, old config. Check supported clients, stored data and recovery paths first. Applied migration history stays. |
| 6 | Redundant reads and calls | Repeated hydration, unbounded reads, redundant refetches, duplicate provider requests, subscription churn. Trace trigger → request → database or provider. Identical `useQuery` text may share one subscription; a read in a loop is a candidate, not proof of N+1. Preserve auth, consistency, invalidation and cancellation. New caching is not the default answer. |
| 7 | Abandoned files | Source, tooling, fixtures, archives, experiments, scripts, docs, assets with no current consumer. Manual tools and runbooks can be useful with no imports. Age proves nothing. |
| 8 | Technical debt | Drifted contracts, types or config, obsolete flags, stale guidance, unneeded deps, tests outside any runner glob, circular init, duplicate ownership, temporary workarounds. Prefer a concrete small fix over a rewrite. |

## Actions

Record confidence (`high`, `medium`, `low`) and risk separately.

- **REMOVE**: proven unnecessary for the reachable app and tooling in scope. Applied in `mode=apply`.
- **SIMPLIFY**: needed behavior with a clearly smaller equivalent. Applied when you understand
  it and a check can show equivalence.
- **VERIFY/DECIDE**: unresolved consumer, deployment history, data migration, product intent or
  broad redesign. Kept, with the exact evidence or decision needed. Independent cleanup continues.
- **KEEP**: inspected and needed. Give the actual reason, not a blanket exemption.

`level=lite` applies only high-confidence REMOVE. `full` applies REMOVE and SIMPLIFY.
`ultra` also raises feature-retirement questions as DECIDE; it never applies them.

## Evidence before a change

- Scanners (knip, `tsc --noUnused*`, graft, codebase-memory) produce candidates. Two of them can
  miss the same entrypoint, so they are not two independent proofs. Every change needs source
  reading plus the matching registration and contract checks in `liveness.md`.
- Check graph freshness and index coverage for the files you rely on; read reported gaps.
- A test-only reference does not prove production use. It can mean a retained contract worth
  keeping, or a dead implementation plus its private test. Decide which.
- Deduplication must match inputs and outputs, failure behavior, timeouts through the body read,
  already-aborted signals, retries, auth and account identity, platform support, units, ordering
  and cleanup. Keep differences that matter.
- Never print secrets from diffs, logs or env files.

Per material finding: stable ID (`<category>.<slug>`), category, path, symbol and baseline line,
why it is unnecessary or costly, evidence and consumer checks, impact labelled `measured`,
`estimated` or `unmeasured`, risks, ordered plan, validation, final disposition. Group trivial
import-only removals that share evidence. Line count is maintenance surface, not bundle savings;
unreachable code may already be tree-shaken.

## Execution

1. **Snapshot before the first edit.** `S=$(git stash create); S=${S:-$(git rev-parse HEAD)}`
   records tracked working-tree state without touching the index or files. Copy any untracked
   file you will edit to the scratchpad. Note files that were staged.
2. **Work in the current checkout.** No resets, stashes that change the tree, checkout switches,
   or new branches cut from main underneath a dependent task.
3. **One slice at a time.** Apply one coherent change with its imports, registrations, config,
   generator inputs and current docs, then re-trace what it newly orphaned.
4. **Delete files with a plain delete, not `git rm`.** Do not stage anything.
5. **Dependencies** go through the right package manager, only after checking runtime, build,
   test, CLI, plugin, peer, type and native consumers. Review the lockfile diff for unrelated
   churn. Never hand-edit a lockfile.
6. **Tests.** Keep tests for retained behavior. Remove a test only when it covers nothing but the
   retired implementation. Add the smallest behavior check when nontrivial logic is simplified,
   using existing test tools. Never weaken an assertion to let cleanup pass.
7. **Checks.** Targeted checks while working; the full required gates once on the final state.
   Record failures that exist before cleanup (run the failing gate on `$S` state if unsure).
   A gate broken by cleanup: restore only that slice (`git show "$S:<path>" > <path>` for tracked
   files, the scratch copy for untracked ones), then classify the cause correctly. A failure does
   not automatically mean KEEP.
8. **No implicit remote writes.** Commands that push or deploy (see `allegra.md`) run only inside
   existing authorization; otherwise report them as the remaining step.
9. **Commit** only with the `commit` argument or prior user authorization: one commit, conventional
   `chore(<area>): ...`, project author identity, no tool-origin notes. Never push, open PRs,
   merge or release from a cleanup invocation.
10. **Idempotence.** A rerun on the same state makes no code, version, report or ledger change.

## Reporting honestly

Report actual changes separately from possible ones, with check results and remaining holds.
If nothing was safely removable, say what was inspected and why. If a gate or coverage is
missing, say so; never "Lean. Ship." over a missing check. Default to solo work and reuse
evidence already gathered this session. A budget limit changes how far a sweep gets, never
the proof required to delete.
