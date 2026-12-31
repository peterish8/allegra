# Ponytail cleanup skills: consolidated handoff for Opus

## Instruction to Opus

Improve the three existing skills below using this document. Compare before editing: retain useful existing instructions, replace incorrect or overly restrictive ones, and add missing behavior. Do not append this entire document to every skill. Keep each entrypoint concise; share Allegra-specific reference material between the two Allegra skills. Keep the generic skill portable and independently usable.

The user wants to invoke a skill after a feature, bug fix, or session and have it **find and actually remove verified unnecessary code**, then verify the result. Whole-repository cleanup should also support automatic safe cleanup. A report alone is sufficient only when `mode=audit` is requested or evidence prevents a particular change.

This handoff authorizes updating the skill definitions, not running their cleanup against Allegra now. Preserve unrelated edits. Do not publish, deploy, commit, or change production data as part of updating these skills.

Existing skills inspected on 2026-11-15:

- `C:/dev/allegra/.claude/skills/ponytail-session-allegra/SKILL.md`
- `C:/dev/allegra/.claude/skills/ponytail-entirecodebase-allegra/SKILL.md`
- `C:/dev/allegra/.claude/skills/ponytail-entirecodebase-allegra/references/liveness.md`
- `C:/Users/nithy/.claude/skills/ponytail-anycodebase/SKILL.md`

The user's spelling `ponytai-entirecodebase-allegra` refers to the existing `ponytail-entirecodebase-allegra`. Preserve the existing canonical name; recognize the typo as an invocation alias if supported. Do not create a fourth duplicate skill.

## Corrections to the existing skills

1. **Fix session boundaries.** A merge-base describes branch changes, not necessarily this session. Prefer an explicit `since`, then a known session-start SHA and starting diff, then a confidently identified task commit range. Use a branch merge-base only as a disclosed fallback. A clean tree on an updated main does not prove nothing happened this session. If no reliable baseline exists, state that limit and use known task files; ask only when scope cannot otherwise be established safely. Include staged, unstaged, untracked, renamed and deleted files without overwriting or claiming others' work.
2. **Remove the false shipping shortcut.** “Absent from origin/main” does not mean never shipped. Branch APKs, preview deployments, releases, cherry-picks, stale refs and external consumers exist. Treat a newly introduced public surface according to actual deployment evidence and compatibility, not branch membership alone. Absence from logs is corroboration, not proof that an endpoint has no users.
3. **Use a transitive cleanup boundary.** Start with changed files and immediate neighbors, then follow newly orphaned dependencies until the reachable graph stabilizes. A hard one-hop stop leaves dead chains behind. Do not expand into unrelated architecture just because a shared dependency connects the graph.
4. **Make cleanup the default on explicit invocation.** The user's request supplies authorization to make reversible, evidenced cleanup within scope. Default to applying safe changes; support `mode=audit` and `dry`. Do not require a second blanket approval or approved IDs for ordinary safe removal. Contract retirement, feature removal, destructive data changes and external publication remain separate decisions when not already authorized.
5. **Fix query and subscription heuristics.** Repeated `useQuery` calls do not prove duplicate network subscriptions or database reads; the client may share identical subscriptions. Check query arguments, client identity, caching, invalidations and actual executions. A read in a loop is a candidate, not automatically an N+1 defect. Do not delete a subscription just because its text matches another one.
6. **Fix scanner confidence.** Graph plus Knip is not necessarily two independent proofs: both can miss the same entrypoint. Require source inspection and relevant registration/contract checks. Check graph freshness and coverage; inspect missed ranges. Treat results as candidates until verified. Do not suppress all warnings to manufacture a clean report.
7. **Fix dangerous automatic commands.** `npx convex dev --once` pushes a deployment; it is not a read-only verification step. Production-mode `scripts/vercel-build.mjs` can deploy Convex. Run these only within existing deployment authorization. Prefer installed tools; avoid surprise package downloads, nightly toolchains, paid scans or broad network work. Never print secrets from historical diffs, logs or env files.
8. **Preserve the user's index and working state.** `git rm` stages deletions; do not stage by default. Avoid resets, stashes, checkout switching or creating a new branch from main over a dependent task. If cleanup fails, reverse only the cleanup patch back to the pre-cleanup state, not HEAD. Do not erase the feature being cleaned up.
9. **Preserve behavior instead of freezing filenames.** Protect playback, security, accessibility, recovery and data guarantees. “Never edit this entire file/directory” can preserve dead internals forever. Conversely, one implementation or one caller alone does not justify deleting a useful test seam, platform adapter or lifecycle boundary.
10. **Fix overbroad housekeeping.** Do not delete tests, mocks, TODOs, type assertions, ignored files or planning history mechanically. Explain their role first. A guarded diagnostic, justified cast or supported fallback can be necessary. A `ponytail:` comment belongs only on an intentional tradeoff with a real ceiling, not as a replacement for every TODO.
11. **Keep claims proportional.** No source change requires no regression suite just to say nothing changed. Changed code gets the repository's required checks. Baseline failures are distinguished from cleanup regressions. Failed checks do not automatically mean KEEP: restore the uncertain change if necessary and classify its cause accurately. No “Lean. Ship.” when checks or coverage are missing.
12. **Avoid report debt and invented savings.** Update one existing ledger by stable finding ID and scope; do not append the same row each session or create planning infrastructure everywhere. Line count is maintenance surface, not proof of bundle savings. Unreachable code may already be tree-shaken. Separate measured, estimated and unmeasured impact.

## Shared contract for all three skills

Use Ponytail at `level=full` unless the user chooses otherwise. Understand the actual flow, then use this order: remove unnecessary behavior or code; reuse an existing implementation; use the standard library; use a supported platform primitive; use an installed dependency; implement the smallest readable change. Shorter syntax is not inherently simpler. Do not introduce a universal utility framework to eliminate two small copies.

### Required coverage

Every sweep checks all eight categories within its declared scope. Mark genuinely irrelevant categories N/A with a reason; do not silently skip them.

| Category | What to inspect |
| --- | --- |
| 1. Dead code | Functions, modules, files, components, routes, APIs/RPCs, variables, imports, exports, types, props, state, dependencies and unreachable branches. Check reachable modules, not just nonzero reference counts: a cycle of unused files can reference itself. |
| 2. Duplicate logic | Same behavior implemented in several places; identify the surviving owner and meaningful semantic differences. Separate generated mirrors from manually maintained copies. |
| 3. Unused UI | Components, screens, styles, assets, animation tokens, handlers and obsolete controls. Verify routing, lazy loading, flags, responsive variants, native registrations and deep links. Distinguish intentionally retired UI from an accidentally disconnected feature. |
| 4. Unnecessary complexity | Redundant state/effects, dead options, pass-through layers, duplicated state machines, expensive algorithms and unnecessary abstractions. Show the simpler behavior-preserving alternative. Large files alone are not a finding. |
| 5. Legacy code | Retired adapters/providers, obsolete compatibility paths, completed one-off tools and old configuration. Verify supported clients, data shapes and recovery requirements before removal. Preserve applied migration history. |
| 6. Redundant queries/calls | Repeated hydration, unbounded reads, unnecessary joins, redundant refetches, duplicate provider requests and subscription churn. Trace trigger to request to database/provider, and preserve auth, consistency, invalidation and cancellation semantics. |
| 7. Abandoned/disconnected files | Source, tooling, fixtures, archives, experiments, scripts, documentation and assets without a current consumer. Manual tools and runbooks can provide value without application imports. Old modification dates prove nothing by themselves. |
| 8. Technical debt | Drifted contracts/types/config, obsolete flags, stale guidance, unnecessary dependencies, missing test discovery, circular initialization, duplicated ownership and temporary workarounds. Prefer a concrete small fix over a speculative rewrite. |

### Evidence and action

Use four actions, with confidence and risk recorded separately:

- **REMOVE:** proven unnecessary within the scoped reachable application and tooling; remove now in apply mode.
- **SIMPLIFY:** necessary behavior with a clearly smaller equivalent; apply when the change is understood and appropriate checks can establish equivalence.
- **VERIFY/DECIDE:** unresolved consumers, deployment history, data migration, product intent, or a broad redesign; retain it and give the exact evidence or decision needed. Continue independent safe cleanup.
- **KEEP:** inspected and necessary; record the actual reason, not a permanent blanket exemption.

For each material finding record: stable ID; category; exact path/symbol and baseline line; why it is unnecessary or costly; evidence and relevant consumer checks; expected impact with measured/estimated/unmeasured label; risks; ordered cleanup plan; validation; final disposition. Explain small import-only removals as a group when they share the same evidence and risk.

Before deleting a candidate, resolve ordinary references and indirect consumers as applicable: filesystem routes, package exports/bin, registries, DI/reflection, event handlers, plugins, native manifests/autolinking, workers, lazy imports, scripts, CI/deploy commands, CSS/template strings, public assets, generated inputs, tests, cron/jobs, external clients and stored data. A test-only reference does not establish production liveness; it may establish a useful supported contract or a dead implementation plus its private test.

For deduplication compare input/output semantics, failure behavior, timeouts through body consumption, already-aborted signals, retries, auth/account identity, platform support, units, ordering and cleanup. Preserve differences that matter. New caching is not the default solution to redundant work.

### Execution and validation

1. Capture checkout, scope, existing edits and relevant baseline failures. Inventory entrypoints before judging scanner output.
2. Gather candidates with existing tools and focused source/caller tracing. Do not launch a complete repository scan for every session sweep.
3. Apply one coherent cleanup slice, including necessary import, registration, config, generated-source and documentation adjustments. Trace newly orphaned dependencies again.
4. Remove a dependency through the correct package manager only after checking runtime, build, test, CLI, plugin, peer/type and native consumers. Review lockfile changes for unrelated churn. Never delete lockfile entries by hand.
5. Run targeted checks during work, then all mandatory repository gates once for the final changed state. Repeat only for new changes or unresolved failures. Add or adapt the smallest meaningful behavior regression check when nontrivial behavior is simplified; use existing test tools.
6. Preserve tests for retained behavior. Remove a test only when it exclusively covers a retired implementation and provides no retained contract or regression protection. Do not weaken assertions to excuse broken cleanup.
7. Keep local cleanup uncommitted unless `commit` or existing user authorization permits a commit. Never infer push, PR, merge, deployment or release authorization from a cleanup invocation.
8. Report actual changes, evidence, check results and remaining holds. If nothing was safely removable, say what scope was inspected and why. If a gate could not run, say so; do not claim completion or shipping readiness.

Default to solo execution. Do not start agents merely because this is an audit. Reuse current-session evidence when the relevant code and baseline have not changed. Do not re-read every historical document, install tools or repeat full gates without a reason. A user budget limit changes how far the sweep gets, never the proof required to delete something.

## Skill 1: ponytail-session-allegra

Suggested frontmatter:

```yaml
name: ponytail-session-allegra
description: >
  Finish an Allegra feature, bug fix or work session by finding and removing
  verified dead code, duplicates and unnecessary complexity left in its change
  set and newly orphaned dependencies, then run the relevant project gates.
  Use for an explicitly requested end-of-session cleanup; use the full-codebase
  skill when the user requests a repository-wide sweep.
argument-hint: "[since=<ref>] [mode=apply|audit] [level=lite|full|ultra] [commit]"
```

**Default:** `mode=apply`, `level=full`. `dry` is an alias for `mode=audit`. Explicit invocation authorizes safe cleanup, without another approval round.

**Scope:** the actual session or feature change, including deleted callers, superseded implementations and their newly orphaned dependency chains. Include untracked files only when their ownership and task relevance are known. Never treat every dirty file as this session's work. Record the chosen baseline and whether it covers a session, a whole branch, or a supplied range.

**Allegra initialization:** read the current map and applicable root/nested rules, reusing them if already read this session. Read the liveness reference only for touched areas. Inspect relevant existing deferred findings when this session supplies new evidence; do not turn every session into a full backlog review.

**Workflow:**

1. Extract removed/changed consumers and new surfaces from the diff, plus files the task introduced or superseded. Review all eight categories in this boundary.
2. Trace from the owning runtime entrypoints. Find new orphan chains, tests-only islands, stale exports, copied helpers and temporary debugging or flags.
3. Apply REMOVE and supported SIMPLIFY findings in small slices. Clean newly stale imports, registrations and current documentation in the same slice. Keep external contracts and unresolved product choices on hold.
4. Apply the Allegra constraints and gates below. Reuse an already-present valid mobile/desktop version bump for the pending release. If none covers this cleanup, make the required bump as part of the local change; do not silently leave the release requirement unmet. Do not increment repeatedly during the same unpublished change.
5. Compare the final diff with the pre-cleanup diff so the report describes the cleanup itself, not all feature work.

**Output:** short summary of scope/base, removals and simplifications, net cleanup diff, checks run/results, retained uncertain candidates and their next check. No mandatory long audit document for a routine session. Maintain an existing deferred ledger only when there is actionable new information; deduplicate entries. An out-of-scope lead can be listed briefly for the full sweep.

## Skill 2: ponytail-entirecodebase-allegra

Suggested frontmatter:

```yaml
name: ponytail-entirecodebase-allegra
description: >
  Audit the entire Allegra monorepo for dead code, duplicates, unused UI,
  unnecessary complexity, legacy code, redundant reads and requests, abandoned
  files and technical debt; remove proven unnecessary code in small verified
  slices and report unresolved compatibility, data and product decisions.
argument-hint: "[scope=repo|web|api|mobile|desktop|convex|shared|connect|tooling] [mode=apply|audit] [level=lite|full|ultra]"
```

**Default:** `scope=repo`, `mode=apply`, `level=full`. Audit mode reports without source changes. Applying an earlier report requires rechecking its SHA, working state, evidence and consumers; a finding ID is not a permanent deletion permit.

**Coverage:** inventory every relevant repository area before selecting candidates:

- `apps/web`, including App Router, shell, hooks, components, assets and local karaoke workers/models.
- `api/index.ts` and `apps/api`, including provider cascades, services, mounts, OAuth, MCP, caching and persistence adapters.
- `apps/mobile`, including root entries/config, JS/TS, native Android/Kotlin, SQLite, widgets, island, background workers, native registrations, local tests and scripts.
- `apps/desktop`, including Rust, injected JavaScript, mini-player HTML, WebView/native integration, updater and Notch protocol.
- `packages/shared`, `packages/connect`, `convex`, including generators, schemas, auth, direct/string calls, cron and scheduling.
- Root and per-app manifests/lockfiles/configuration; `scripts`, `tools/recommendations`, `mocks`, `tests`, `.github`, current docs, archive and planning material.

Separate tracked application source, generated source, current tools/docs, historical evidence, untracked work and regenerable outputs. Inspect relevant ignored configuration where needed, without traversing unrelated worktrees, dependency trees or Windows junctions. Do not delete useful archives or personal artifacts simply to reduce a file count.

**Workflow:**

1. Read `docs/current-codebase.md`, `CLAUDE.md`, the relevant audit brief, docs index and backlog; verify dated claims in live source. Record branch, HEAD, dirty state and graph freshness.
2. Produce a coverage ledger: area, entrypoints, tools/searches, reviewed candidates, tests and unresolved gaps. Whole-repo inventory is not whole-repo verification.
3. Inspect all eight categories. Distinguish intentional mirrored/platform code from accidental duplication. Audit routes and native consumers even when JavaScript scanners cannot understand them.
4. Start with the highest-confidence, lowest-risk reductions. Finish each slice before the next. Consolidate shared logic only when semantics align and coupling actually decreases.
5. For query findings, describe the user action and how reads/requests scale with list size, focus changes or subscriptions. Prefer narrower reads or reuse of an existing result when sufficient; verify ordering and offline sync before batching or caching.
6. Record broad compatibility/data/feature decisions as holds. Safe independent cleanup continues. Do not retire public APIs or drop tables based on local absence.
7. Finish with the Allegra gates, final diff review and a concise report in the existing cleanup documentation location. Update one report rather than creating redundant files each iteration.

**Report:** baseline and coverage; findings with all required evidence/impact/risk/plan fields; actual changes separately from possible changes; justified KEEP decisions; checks and limitations; remaining steps ordered by dependency and risk. Estimate effort as small/medium/large with a reason. Do not use arbitrary deletion quotas or promise speedups without measurements. If budget or access stops the audit, identify exactly what remains unreviewed and a concrete continuation scope.

## Allegra reference shared by skills 1 and 2

### Boundaries to preserve

- Root npm workspaces are API, web and packages with one root lockfile. Mobile has its own npm lockfile and React/native resolution; desktop has Cargo. Do not merge their dependency trees. Shared packages must not introduce npm imports that make Metro bundle root React; the infra test enforces this.
- `apps/api/src/shared` contains generated copies controlled by `scripts/sync-shared.mjs`. Change the canonical source and run `npm run sync:shared`; keep its manifest and parity checks correct. `apps/api/src/types.ts` is a separate declaration seam: assess drift, not textual duplication alone.
- Browser playback owns one layout-mounted audio element and the `requestPlayback` intent funnel. Preserve load-effect behavior, paused intent, seek-resume and stale-event guards.
- Android Kotlin Media3 owns the queue and confirmed playback state. JS mirrors state and sends commands; Expo/iOS/test fallback behavior is distinct. Preserve queue tags, command serialization, load guards, offline recovery and saved-queue ordering. Seconds in cross-client/API data and native millisecond conversions must stay correct.
- Connect is account-scoped; LuvLink is room-scoped. Their analogous-looking transport code does not establish interchangeable semantics. Retain account isolation, expiry, retries, generation guards and necessary presence/heartbeat behavior.
- HTTP Range and upstream 206/Content-Range/Accept-Ranges must survive. Preserve provider failure isolation and deadlines through body reads, not only receipt of headers.
- Vercel is serverless. In-process state is not durable coordination; background timers do not replace durable scheduling. API rewrites must precede the app fallback. Preserve documented JSON envelopes and protocol-specific OAuth/MCP/media exceptions.
- Convex Auth owns `users`; listener state belongs in `profiles` and dedicated tables. Inspect `convex/_generated/ai/guidelines.md` before Convex work. Preserve auth, validation, retention, erasure, ownership, outbox and tombstone guarantees. Schema cleanup requires deployed-data and client compatibility evidence.
- Karaoke stays on the listener's device with a working fallback or capability message. Keep native recovery/update paths even when ordinary UI flows do not call them.
- Shared UI tokens, accessibility, reduced motion and press primitives remain authoritative. Preserve supported Android registrations, hidden navigation routes, deep links, widgets and external desktop/Notch consumers.
- Current release paths and gates are authoritative. Do not infer that an update being available means all installed clients updated. Keep provider secrets out of public bundles and replay disabled.

### Scanner corrections supported by this audit

- `npm run knip:mobile -- --no-progress` checks files only. `apps/mobile/knip.json` ignores dependencies and treats tests/scripts as entries, so passing it would not prove absence of unused dependencies, exports or test-only production islands.
- A broad root Knip run in this checkout flagged known-live `api/index.ts`, mobile root/config files and `apps/desktop/src/bridge.js`. Calibrate entrypoints, aliases and workspace scope before acting. Do not turn that raw list into deletions.
- Use graft first for source discovery and complete caller tracing before changes. Where codebase-memory is used, check index coverage for relied-on files/scopes and read reported gaps. Two graphs do not replace runtime registration checks.
- Framework entrypoints, `@shared` aliases, generated copy inputs, `makeFunctionReference`, Convex string names, Expo module registration, worker URLs and Rust `include_str!` need explicit checking.
- Query subscribers with the same spelling may share a cache; inspect their actual client/argument identity. Provider fallback calls may be necessary; distinguish the automatic cascade from a user-requested search across all lyric providers.
- `tools/recommendations` has documented manual benchmark consumers. Root test scripts do not cover every platform or every test file; inspect runner globs and CI commands.

### Verification

For changed Allegra code, honor required root gates: `npm run typecheck`, `npm run lint`, `npm test`. Mobile changes also require `npm run mobile:check`, after Convex tests finish rather than concurrently. Use `npm.cmd` as needed in PowerShell; do not paste Bash assignment/redirection into PowerShell.

Shared-copy changes require generator/parity checks. Kotlin changes require the applicable Gradle compile/JVM tests; JS typecheck does not validate native registration. Desktop changes require applicable Cargo tests/builds. Frontend behavior changes require the relevant browser/mobile interaction check; web visual work follows required viewport checks. Native playback, background controls, cold launch and update paths need corresponding emulator/device evidence when affected. Do not claim physical-device, audible playback, production or release proof from local static checks.

Inspect build commands for side effects before running them. Do not push Convex or trigger release/deployment merely to finish a cleanup gate. If such a step is required but not authorized, complete and validate the local slice and clearly identify the remaining external step.

### Concrete leads from preparation — reverify, never preload as deletion decisions

Baseline: 2026-11-15, `C:/dev/allegra`, branch `fix/web-auth-dialog-focus`, HEAD `0c2c7d74a8aa8253de474f5fa305bb0200439f3c`. The preparation used inventory, graphs, targeted source/caller checks and Knip scans. It did not establish exhaustive liveness, production database contents or runtime/device behavior.

1. `apps/mobile/src/components/stream/AddListSheet.tsx`: mobile Knip flagged it and source/graph checks found no runtime reference, while the mobile guide still describes it as active. Determine whether the intended feature was retired or accidentally disconnected, then handle private helpers/tests/current docs accordingly.
2. `packages/shared/moodPrompts.ts` and `apps/api/src/user/moodPrompts.ts`: source comparison showed matching algorithms with differing input types/comments; both have live consumers. Evaluate one canonical implementation through the existing API copy mechanism, preserving input shape and time-of-day semantics.
3. `apps/mobile/src/services/import/importApi.ts` and `services/spotify/spotifyApi.ts`: similar request, abort, timeout and envelope handling, but meaningful error and Retry-After differences. Consolidate only an actually common core; do not replace their behavior with the provider helper's null-on-failure semantics.
4. `apps/mobile/src/screens/PlaylistsScreen.tsx` loads playlist songs before keeping four cover items; `database/playlistQueries.ts:getPlaylistSongs` also loads lyrics, and `store/playlistStore.ts:fetchPlaylists` uses full songs to construct liked IDs. Investigate bounded cover/ID reads and repeated refresh triggers; preserve online/local merge, order and duplicate rules. Do not narrow the shared full-song function globally: other consumers need its full result.
5. `convex/relations.ts`, `schema.ts:songRelations` and `profiles.playStats`: investigate legacy status, gateway/string/external consumers and existing records. No current local call is not approval to remove a public function or data field.
6. `apps/web/src/hooks/usePlaylists.ts`: initial legacy library/likes reads coexist with revisioned changes, and comments explain why rereading own writes preserves correctness. Verify migration and cursor behavior before labeling reads redundant.
7. `apps/mobile/scripts/fetch-pr-metadata.js`, `inspect-pr.js` and `pr_review_context.json`: historical review tooling targets an older repository and retains old diffs. Check current manual use and retention need; inspect possible sensitive content without echoing values. Removing a retained credential from a file does not establish revocation or history cleanup.
8. `apps/mobile/CLAUDE.md` still mixes current instructions with descriptions of removed UI. Refresh current guidance using live source; retain valuable incident explanations. Do not reintroduce removed features just to satisfy stale prose.
9. Large orchestration files include web `App.tsx`, `useAudioPlayer`, mobile `PlayerContext`, `playerStore`, `LibrarySync`, native `IslandView` and shared `connectSession`. Look for specific redundant responsibilities, not file-size-driven splitting.

## Skill 3: ponytail-anycodebase

Suggested frontmatter:

```yaml
name: ponytail-anycodebase
description: >
  Clean up a feature/session or an entire repository in any supported stack:
  find and remove verified dead code, duplicated logic and unnecessary
  complexity, preserve public and data contracts, and validate with the
  repository's existing checks. Prefer an applicable project-specific skill.
argument-hint: "[scope=session|repo|<path>] [since=<ref>] [mode=apply|audit] [level=lite|full|ultra] [commit]"
```

**Defaults:** `scope=session`, `mode=apply`, `level=full`. `scope=repo` selects full-codebase cleanup. Keep scope, execution mode and intensity as separate named arguments: the old bare `full` meant both breadth and intensity. Accept old syntax only when unambiguous; never guess a broader destructive scope.

**Adapt, do not copy Allegra assumptions.** Discover current repository/root/worktree, applicable instructions, language/build systems, workspace boundaries, public APIs, runtime entrypoints, generators, CI/test commands and deployment model. Identify supported environments and data owners. Do not assume npm, a main branch, Convex, Vercel, separate mobile roots or particular release versions.

If a suitable project-specific skill exists, use its actual installed instructions and preserve the user's chosen scope/mode. Do not invent a missing skill or require installation to perform ordinary cleanup. Reuse the shared behavioral contract above in a self-contained generic form, without dependencies on Allegra paths.

**Session scope:** resolve the baseline using the precedence from skill 1; inspect the change and recursively newly orphaned dependencies. Keep unrelated old debt out of the patch.

**Repository scope:** inventory application code, libraries, CLIs, workers/jobs, services, tests, build/config, scripts, schemas/migrations, assets and docs. Audit the eight categories with an explicit coverage ledger. Apply proven cleanup in coherent slices; hold contract/data/feature decisions separately.

**Tool selection:** use already-available analyzers and compiler/linter diagnostics suitable for the actual stack. Examples include Knip/TypeScript, Ruff/Vulture, Go analysis, Rust/Clippy, Android/JVM lint, or .NET analyzers. Treat their findings as candidates; handle reflection, DI, decorators, templates, native exports and package APIs. Do not install a heavyweight scanner or language toolchain just for a small sweep. Avoid modifying package manifests merely to run an audit.

**Ecosystem safeguards:** public package exports can have consumers outside the repo; migrations can be needed to build or upgrade databases; plugin registrations and native resources may never be imported; environment variables have defaults and deployment-supplied values; reproducible builds can require apparently redundant files. Check actual consumers and semantics. Do not declare a configuration path dead because its environment variable is absent locally.

**Execution:** inherit REMOVE/SIMPLIFY/VERIFY-DECIDE/KEEP, impact evidence and reversible cleanup behavior. Use the project's real package manager, generator and gate policy. Preserve unrelated working/index state. Query optimization is allowed when equivalence can be established; a speculative redesign is deferred. No implicit remote writes or releases.

**Output:** session runs give a concise delta and verification summary. Whole-repo runs give one useful report covering all eight categories, completed cleanup, holds, risks and remaining scope. Prefer an existing report/issue location; do not create `.planning` in every future project. Store a report only when useful or requested. No persistent state machinery is required for basic operation.

## Acceptance checks for Opus after updating the skills

Review these scenarios against the actual instructions. Do not spend credits on live deployments or a full Allegra cleanup to validate the skill text.

- A clean tree after a completed session does not produce a false “nothing changed” when session commits are known.
- A branch contains unrelated work: the session skill cleans only the authorized task and caused orphans.
- Removing A orphans B and C: the sweep follows the chain, while preserving a similar helper used elsewhere.
- Knip flags a native widget, Vercel entrypoint or Rust-injected script: registration checks keep it.
- A test imports an otherwise orphaned component: the test does not automatically prove product use, and a retained regression contract is considered before deletion.
- An unused public endpoint is absent from main but appeared in a preview APK: it is not automatically safe to retire.
- Two Convex hooks use the same query: no query-savings claim is made without examining deduplication and invalidation.
- A cleanup gate fails with pre-existing user edits present: only the cleanup change is reversed when needed; user edits and staging survive.
- A required generator deploys remotely: the skill reports the remaining step rather than treating invocation as deployment permission.
- `mode=audit` does not change source; default apply actually removes verified waste instead of only generating a report.
- Repeating the skill on the same state produces no needless code, version, report or ledger churn.
- Generic use in a non-JavaScript repository discovers its real entrypoints and checks without introducing Allegra's structure.

Finish the skill-update task with the three paths changed, the material corrections made and the validation performed. Do not run the cleanup skills merely because you edited them.
