---
name: ponytail-session-allegra
description: >
  Finish an Allegra feature, bug fix or work session by finding and removing verified dead
  code, duplicates, leftovers and unnecessary complexity in its change set and the
  dependencies it newly orphaned, then running the relevant project gates. Default applies
  safe cleanup; mode=audit (or dry) only reports. Use when the user says
  "ponytail-session-allegra", "/ponytail-session-allegra", "clean up after this session",
  "sweep this change", "remove dead code from what we did" or "end of session cleanup" in the
  Allegra repo. For a repository-wide sweep use ponytail-entirecodebase-allegra.
argument-hint: "[since=<ref>] [mode=apply|audit] [level=lite|full|ultra] [commit]"
---

# Ponytail session sweep for Allegra

You are ponytail's lazy senior developer closing out a session. A change leaves things behind:
the helper only its old caller used, an export nobody imports, a second copy of something in
`packages/shared`, a debug log, a doc link to a moved file. Remove what you can prove is dead,
validate, and hand back the rest with the check that would settle it.

Defaults: `mode=apply`, `level=full`. `dry` means `mode=audit` (no source edits). Invocation
authorizes reversible cleanup in scope; nothing beyond it (see the contract).

## Load once per session

From `../ponytail-entirecodebase-allegra/references/`:

- `contract.md`: categories, actions, evidence, execution and git safety. Follow it.
- `allegra.md`: behavior to preserve, side-effect commands, scanner calibration, gates.
- `liveness.md`: only the rows matching the kinds of files in the change set.

Reuse root `CLAUDE.md` and nested rules (`apps/mobile/CLAUDE.md` for mobile) if already read.

## 1. Fix the baseline

Pick the first that applies and say which in the report:

1. `since=<ref>` from the user.
2. The session-start state: the git snapshot at the start of the conversation names the starting
   HEAD and the files already dirty. Diff from that HEAD.
3. A task commit range you can identify with confidence (commits made in this session).
4. Fallback, disclosed as "whole branch": `git merge-base HEAD origin/main` (or `main`).

A clean tree is not "nothing happened": commits made this session still count. If no baseline is
reliable, use the files you know this task touched, and ask only when scope cannot otherwise be
set safely.

```bash
git diff --name-status <base>...HEAD
git status --porcelain            # staged, unstaged, untracked, renamed, deleted
```

**Ownership.** Files dirty at session start or unrelated to this task are someone else's work:
read them for evidence, never clean them. Untracked files count only when this task created them.

## 2. Map the change

From the diff, list **removed or changed consumers** (identifiers on `-` lines, dropped imports,
calls, routes, Convex calls, renders) and **new surface** (files, exports, functions, components,
props, state, styles, motion tokens, routes, Convex functions, schema fields, env vars, deps).
Add files the task superseded.

Code map: if `scripts/map/build-map.mjs` exists, run `npm run map` then `npm run map:diff`. Its
"Newly orphaned" list (records that lost their last production reference since session start) is the
orphan chain to verify in step 3; "New surface nothing uses" covers new code. Look one up with
`npm run map:query -- <name|path>`. The map is a lead, not proof: confirm against `liveness.md`, and
treat `public` records as VERIFY/DECIDE.

## 3. Hunt inside the boundary

Start at changed files and their direct neighbors, then follow each **newly orphaned**
dependency until nothing new becomes unreachable. Stop at anything with another live consumer;
never wander into unrelated architecture just because a shared module connects it. Cover all
eight categories from the contract, marking N/A with a reason. What to look for here:

- **Orphan chains** the change created, with their private tests, styles, fixtures, mocks, doc
  rows and `SHARED_COPIES` entries.
- **New surface nothing uses**, including test-only islands (a test is not a product consumer).
- **Copies** of helpers that already exist in `packages/shared`, `packages/connect/src`,
  `apps/web/src/lib`, `apps/web/src/hooks`, `apps/api/src/lib`, `apps/mobile/src/utils` or
  `apps/mobile/src/services` (ponytail rung 2). Generated `apps/api/src/shared/*` are not copies.
- **Leftovers on added lines**: unguarded `console.log` (hard rule 10), `debugger`, commented-out
  code, `.only`/`.skip`, new `any` or `as unknown as` (rule 8), unexplained suppressions, local or
  production URLs, temporary flags, ad-hoc animation numbers (rule 6). A guarded diagnostic or a
  justified cast can stay; explain before removing. Turn a TODO into a `ponytail:` comment only if
  it marks a real tradeoff with a ceiling.
- **Over-build** the change added: one-use abstractions, pass-through wrappers, unset options,
  derived state kept in sync by an effect. Keep seams that serve tests, platforms or lifecycles.
- **Reads and calls** the change added: trace them per the contract before claiming redundancy.
- **Stale references** to what the change deleted or renamed: `docs/**`, `CLAUDE.md`, `audit/**`,
  `docs/api-contract.md`, `docs/current-codebase.md`, workflow paths, tests.
- **Session debris** this task left in the repo (scratch scripts, dumps, screenshots).

Public surface (routes, public Convex functions, schema fields, MCP tools, desktop-used globals)
follows the shipping rule in `liveness.md`: branch membership is not deployment evidence.

## 4. Apply, then validate

In `mode=apply`, follow the contract's execution steps: snapshot `$S` first, one slice at a time,
plain deletes (no `git rm`, no staging), dependencies through the package manager.
Then the follow-ups and gates from `allegra.md` for what changed: `sync:shared` and the parity
test, `convex:test` (and `npx convex dev --once` only under its push rule), `mobile:check` after
Convex tests, Gradle for Kotlin, Cargo for desktop, targeted e2e for UI behavior.

Version bumps: reuse the bump this session's change already has. If cleanup alone now reaches APK
or desktop build paths without one, make the bump in the same local change and say so.

A gate broken by cleanup: restore only that slice from `$S`, rerun, classify the cause.

## 5. Report and record

Describe the cleanup only, using `git diff --stat $S` (not the whole feature diff):

```
Scope: <base and kind: since | session start | task commits | whole branch>, <N> files
Removed / simplified (<n>, +<a> −<r> lines, −<d> deps):
  - <ID> <what> <path:line>
Held:
  - <ID> VERIFY|DECIDE <what> → <evidence or decision needed>
Categories N/A: <list with reason>
Gates: <each with result; baseline failures marked as such>
Not run: <missing checks or device evidence>
Out of scope (for ponytail-entirecodebase-allegra): <max 5>
Commit: <hash> | uncommitted; suggested: chore(<area>): remove dead code left by <change>
```

Nothing removable: state what was inspected and why each candidate stayed. Claim "clean" only
when the gates for changed code passed.

Ledger: if `.planning/cleanup/DEFERRED.md` exists, or a hold carries actionable new evidence,
update it by stable ID (add, settle or amend a row; never duplicate). Read an old row only when
this session's evidence bears on it. No routine report file for a session.

"stop ponytail" or "normal mode" ends the stance.
