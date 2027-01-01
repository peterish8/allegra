# Whole-codebase report template

One living file: `.planning/cleanup/CLEANUP-AUDIT.md`. Update it in place each run (git keeps
history); keep stable finding IDs so reruns update rows instead of adding them.

---

# Allegra cleanup audit

| Baseline | Value |
| --- | --- |
| Date / branch / HEAD | `<YYYY-MM-DD>` / `<branch>` / `<sha>` |
| Pre-cleanup snapshot | `<$S>`; dirty paths at start: <list or none> |
| Scope / mode / level | `<scope>` / `apply|audit` / `lite|full|ultra` |
| Graph freshness | graft / codebase-memory state, coverage gaps read |

## Coverage ledger

| Area | Entrypoints checked | Tools and searches | Candidates reviewed | Tests run | Not reviewed |
| --- | --- | --- | --- | --- | --- |
| apps/web | | | | | |

Inventory is not verification. Anything not reviewed is listed here with a continuation scope.

## Summary

| Category | REMOVE (applied) | SIMPLIFY (applied) | VERIFY/DECIDE | KEEP | N/A reason |
| --- | --- | --- | --- | --- | --- |
| 1 Dead code | | | | | |
| 2 Duplicate logic | | | | | |
| 3 Unused UI | | | | | |
| 4 Complexity | | | | | |
| 5 Legacy | | | | | |
| 6 Reads and calls | | | | | |
| 7 Abandoned files | | | | | |
| 8 Tech debt | | | | | |

Applied diff: `+<a> −<r>` lines, `<f>` files, `<d>` deps (from `git diff --stat $S`).
Possible but not applied: listed under holds, never added to the applied totals.

## Findings

### `<category>.<slug>` <ACTION>, confidence <high|medium|low>, risk <low|medium|high>

- **Where:** `path:line` (baseline), symbol
- **Why unnecessary or costly:** <what it does, why nothing needs it, or what it costs>
- **Evidence:** `<command>` → <result>; liveness rows checked: <rows>; source read: <files>
- **Impact:** <value> (`measured` | `estimated` | `unmeasured`); for reads: user action → requests
  per action, and how that scales with list size, focus changes or subscriptions
- **Risks:** <consumers outside the checkout, data, release channel, loud or silent failure>
- **Plan:** <ordered steps, generator reruns, docs, version bump>
- **Effort:** small | medium | large, because <reason>
- **Validation:** <checks run and results>
- **Disposition:** applied | held (needs <evidence or decision>) | kept (<reason>)

Trivial import-only removals with shared evidence: one grouped row.

## Checks and limits

<gates with results; failures that existed before cleanup; device, production or release
evidence that is missing>

## Remaining steps

Ordered by dependency and risk; each with the evidence or decision it waits on.
