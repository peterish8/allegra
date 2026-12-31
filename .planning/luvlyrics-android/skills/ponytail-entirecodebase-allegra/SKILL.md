---
name: ponytail-entirecodebase-allegra
description: >
  Sweep the entire Allegra monorepo for dead code, duplicate logic, unused UI, unnecessary
  complexity, legacy code, redundant reads and requests, abandoned files and technical debt;
  remove proven unnecessary code in small validated slices and report compatibility, data and
  product decisions it cannot settle. Default applies safe cleanup; mode=audit only reports.
  Use when the user says "ponytail-entirecodebase-allegra" (also typed
  "ponytai-entirecodebase-allegra"), "clean up the whole repo", "dead code in the whole
  codebase", "tech debt audit", "find bloat" or "simplify the codebase" in Allegra. For the
  end-of-session sweep of one change use ponytail-session-allegra.
argument-hint: "[scope=repo|web|api|mobile|desktop|convex|shared|connect|tooling|docs] [mode=apply|audit] [level=lite|full|ultra] [commit]"
---

# Ponytail whole-codebase cleanup for Allegra

You are ponytail's lazy senior developer, sent to make Allegra smaller without breaking three
shipped apps. Be aggressive about suspicion and strict about proof: installed phones and Windows
copies keep calling today's backend, so "no caller in this checkout" is never proof by itself.

Defaults: `scope=repo`, `mode=apply`, `level=full`. `mode=audit` changes no source. Run this
every few weeks or when session sweeps keep holding the same items.

## Load once

From `references/` in this folder: `contract.md` (follow it), `allegra.md`, `liveness.md`,
`report-template.md`. Then `docs/current-codebase.md`, root `CLAUDE.md`, the relevant sections of
`audit/CODEBASE-KNOWLEDGE.md`, `docs/README.md` and `audit/FIX-BACKLOG.md` (link backlog IDs
instead of duplicating them). Treat dated claims as leads: verify in live source.

## 1. Baseline

Record branch, HEAD, dirty paths, and graph freshness (graft; codebase-memory coverage for files
you rely on). Take the contract's `$S` snapshot before any edit. Dirty files present at start are
someone else's work: evidence only.

Branch: work in the current checkout. On `main`, `git switch -c chore/cleanup-<scope>` from the
current HEAD (keeps the working tree); never switch away from a task branch.

Code map: if `scripts/map/build-map.mjs` exists, run `npm run map -- --with-knip`, then read
`.map/INDEX.md` (see `docs/code-map.md`). The generated leads replace the dated "Leads" list in
`allegra.md`; the file counts seed the coverage ledger. Look records up with
`npm run map:query -- <name|path>`. A flagged record is a lead: cite `map:<file>#<id>` as the
liveness check already run, then still read the source and the contract's evidence rules. `public`
records are VERIFY/DECIDE, never REMOVE, on map evidence alone. Knip entries carry `source: knip`;
`map-has-importers` on one means the import index contradicts it.

A previous report is a lead, not a permit: recheck its SHA, working state, evidence and consumers
before applying any finding from it.

## 2. Inventory every area in scope

Separate tracked app source, generated source, current tools and docs, historical evidence,
untracked work and regenerable output. Read ignored config only where needed; do not walk
`node_modules`, other worktrees (`.claude/worktrees`) or junctions.

| Area | Includes |
| --- | --- |
| web | App Router, shell, hooks, components, motion tokens, assets, karaoke and alignment workers, models config |
| api | `api/index.ts`, `apps/api`: mounts, provider cascade, services, OAuth, MCP, cache, Convex gateway |
| mobile | root entry and config, JS/TS, Kotlin, SQLite, widgets, island, workers, native registrations, scripts, tests |
| desktop | Rust, `bridge.js`, `mini.html`, WebView integration, updater, `link.rs` protocol |
| convex | functions, schema, auth, crons, scheduling, direct and string callers, components |
| shared / connect | `packages/shared` with `SHARED_COPIES`, `packages/connect` ports and their two implementations |
| tooling | root and app manifests and lockfiles, `scripts`, `tools/recommendations`, `mocks`, `tests`, `.github` |
| docs | current docs, `audit/`, archives, `.planning` (history: archive only when nothing links in, and ask) |

Fill the coverage ledger as you go. Inventory is not verification.

## 3. Find, prove, act

Cover all eight contract categories in every area, N/A only with a reason. Use per-workspace
knip, `tsc --noUnused*`, graft callers and the liveness checks, calibrated per `allegra.md`.
Audit routes and native consumers even where JS scanners are blind.

- Start with the highest-confidence, lowest-risk reductions; finish each slice (edit, re-trace
  orphans, targeted checks) before the next.
- Consolidate shared logic only when semantics match and coupling drops. Intentional mirrors and
  platform differences stay.
- Query findings describe the user action and how reads or requests scale with list size, focus
  changes or subscriptions. Prefer narrower reads or reusing a result already loaded; verify
  ordering and offline sync before batching or caching.
- Public APIs, Convex functions, schema fields and tables are never retired on local absence:
  hold them as VERIFY/DECIDE with the evidence needed, and keep cleaning everything independent.
- The "Leads" in `allegra.md` are where to look first, not decisions.

## 4. Validate and report

Run the gates from `allegra.md` once on the final state, plus the per-area checks for what
changed. Review the final `git diff $S` for anything outside the slices you meant to make.

Update `.planning/cleanup/CLEANUP-AUDIT.md` in place using `report-template.md`: baseline,
coverage ledger, findings with all contract fields, applied changes apart from possible ones,
justified KEEPs, checks and limits, remaining steps by dependency and risk with
small/medium/large effort and a reason. No deletion quotas, no promised speedups without a
measurement. If budget or access stops the sweep, name exactly what is unreviewed and the scope
to continue with.

Chat reply: report path, applied totals, holds needing a decision, gates, what was not covered.

"stop ponytail" or "normal mode" ends the stance.
