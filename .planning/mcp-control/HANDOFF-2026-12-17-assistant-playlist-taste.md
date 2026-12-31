# Allegra assistant-playlist taste guardrails — handoff

## 1. Read first

Continue in this order:

1. This handoff: `C:\dev\allegra\.planning\mcp-control\HANDOFF-2026-12-17-assistant-playlist-taste.md`.
2. `C:\dev\allegra-mcpcontrol\AGENTS.md` and `C:\dev\allegra-mcpcontrol\CLAUDE.md`.
3. `C:\dev\allegra-mcpcontrol\docs\current-codebase.md`, then `audit\CODEBASE-KNOWLEDGE.md`, `docs\README.md`, and `audit\FIX-BACKLOG.md` as required by AGENTS.md.
4. `C:\dev\allegra-mcpcontrol\docs\api-contract.md` and `C:\dev\allegra-mcpcontrol\packages\shared\library.ts` for current library/taste contracts.
5. `C:\dev\allegra-mcpcontrol\apps\api\src\user\actions.ts` and its test, plus `apps\api\src\mcp\tools.ts` / `apps\api\src\mcp\server.test.ts`.
6. Relevant Blend paths: `apps\api\src\services\blendBuild.ts`, its test, `apps\api\src\user\tasteTally.ts`, and Convex schema/library/taste implementation and tests.

No MCP-specific earlier handoff is present in either current checkout. `C:\dev\allegra-mcpcontrol\HANDOFF.md` is an older general recovery handoff; it is not the source of truth for this task.

## 2. Project context

Allegra is a Windows-first music app with a Node 22 / Express / TypeScript API, Convex persistence, Next.js web app, and Expo/React Native Android app. The MCP server uses the existing per-user `ListenerActions` service. Root npm workspaces share the root lockfile. The target checkout is `C:\dev\allegra-mcpcontrol`, branch `feat/mcp-control`, based at `d06fcd240104f39dafbb3612b7002f33680fd1d7` (`feat(api): add realtime Allegra Connect tools to MCP`), which was `origin/main` when checked. It now has one uncommitted partial edit in `apps/api/src/user/actions.ts`.

The current interactive checkout is `C:\dev\allegra`, branch `codex/monochrome-allegra`. It has substantial unrelated dirty changes, including web palette/aura work, World Cup files, and Allegra Blend changes. Do not use that branch as the implementation checkout and do not reset or overwrite its dirty files. The handoff files live there only because that is the permitted planning folder in this session; the code work is in `C:\dev\allegra-mcpcontrol`.

Project commands from the repository root:

```powershell
npm run sync:shared                 # after editing packages/shared source
npm run typecheck
npm run lint
npm test
```

For a focused API test: `cd apps/api; node --import tsx --test src/user/actions.test.ts` (substitute the relevant test file). AGENTS.md also requires the full root gate before calling the code complete. Convex source work must first read `convex/_generated/ai/guidelines.md`.

## 3. Goal and current status

The user noticed taste signals rising from 2,875 to 3,451, Tamil preference falling from 69.564 to 16.493, English rising from 8.817 to 116.368, and top artist changing from Sai Abhyankkar to Olivia Rodrigo after playlist-creation experiments. They asked to investigate whether playlist additions are overweighted, persist an assistant-created marker on AI-created playlists, and keep their songs out of taste learning until the listener explicitly likes them or meaningfully listens. Work is **incomplete**: only a partial guard was added to `actions.ts`; the MCP tool does not yet set the origin, the data model does not yet persist it, sync/Blend paths are unchanged, no tests were added or run, and nothing was committed or pushed.

## 4. Decisions and approvals

| Date | Decision or request | User's words | Status |
|---|---|---|---|
| 2026-12-17 | Investigate the taste shift without treating timing as proof; tag AI-created playlists and gate their songs on real engagement. | “investigate this and thn propelry give tag these playlkist ai created in baground so we know it properly and then only if the user listens and likes or liek listens untill 80 percent of songs or so it will contribute to taste for those playlists” | Approved request; implementation incomplete. |
| 2026-12-17 | Clarify what “80 percent” measures. | Assistant asked whether it means 80% of an individual song or 80% of playlist tracks. | Open. The last update stated the recommended default: at least 80% of an individual track's duration. Ask once if the user returns; if no answer, proceed with that default. |
| 2026-12-17 | Local implementation and verification. | Earlier in this conversation the user said “properly test urself locally.” | Authorized to implement and run local tests. |
| 2026-12-17 | Push/merge. | Earlier push authorization was given for the realtime MCP tool change: “no probs u just push to main…” | Do not assume it authorizes this separate taste change. No commit, push, deploy, or production data change was authorized for this new task. Finish locally and report the concrete result; get authorization before pushing this change. |

No production user data or historical event log was accessed. No new dependency or version bump was made.

## 5. What was done this session

Only `C:\dev\allegra-mcpcontrol\apps\api\src\user\actions.ts` was edited. The current diff:

- Adds an optional fourth `origin?: 'assistant'` argument to `createPlaylist`, writes it on `playlist_upsert`, and avoids applying playlist-add profile signals when that argument is assistant.
- Avoids profile and tally playlist-add signals when `addManyToPlaylist` or `addToPlaylist` targets a record whose origin is assistant.
- In device sync processing, suppresses playlist-add taste/tally when the target playlist record has assistant origin.
- Suppresses the early `recordPlay` signal and explicit skip signal for songs found in assistant-origin playlists.
- Gates `listened` profile and tally learning for those tracks on `heardSeconds >= durationSeconds * 0.8` and duration greater than zero.
- Adds private canonical-ref/membership helpers.

This edit is intentionally partial and may not typecheck yet: `LibraryRecord` still has no `origin` field, and the other data paths do not yet preserve the new origin. Inspect the diff before extending it.

## 6. Where everything lives

| Artifact | Purpose / current state |
|---|---|
| `C:\dev\allegra-mcpcontrol` | Correct implementation worktree, `feat/mcp-control`; one uncommitted edit in `apps/api/src/user/actions.ts`. |
| `C:\dev\allegra-mcpcontrol\apps\api\src\user\actions.ts` | Partial behavior gates; continue here after checking current diff. |
| `C:\dev\allegra-mcpcontrol\apps\api\src\mcp\tools.ts` | `create_playlist` calls `actions.createPlaylist`; it must mark MCP-created playlists as assistant-created. |
| `C:\dev\allegra-mcpcontrol\packages\shared\library.ts` | `LibraryOrigin`, library operation parsing, row persistence and API DTO conversions. Currently supports only `import`. |
| `C:\dev\allegra-mcpcontrol\apps\api\src\user\store.ts` / `user\library.ts` | `LibraryRecord` and profile/library materialization. Currently lacks assistant origin. |
| `C:\dev\allegra-mcpcontrol\apps\api\src\db\convexLibrary.ts` | Convex reply parsing for recent library entries; currently only retains `import`. |
| `C:\dev\allegra-mcpcontrol\convex\schema.ts` / `convex\library.ts` | Convex validators, persisted playlist origin, changes and recent-item queries. Currently allow/read `import` only. |
| `C:\dev\allegra-mcpcontrol\apps\api\src\services\blendBuild.ts` | Blend tally seed and library-item input. Must ignore assistant playlist rows until their songs qualify. |
| `C:\dev\allegra-mcpcontrol\apps\api\src\user\tasteTally.ts` and `convex\taste.ts` | Separate song tally used by Blend; playlist-add bonuses are distinct from profile taste. |
| `C:\dev\allegra\.planning\mcp-control\HANDOFF-2026-12-17-assistant-playlist-taste.md` | This continuation record. |
| `C:\dev\allegra\.planning\mcp-control\STARTER-PROMPT-assistant-playlist-taste.md` | Cold-start instructions for the next session. |

## 7. How to work with the artifacts

1. Confirm `git -C C:\dev\allegra-mcpcontrol status --short --branch`; preserve the existing `actions.ts` hunk.
2. Implement origin as a persisted enum value, likely `LibraryOrigin = 'import' | 'assistant'`. Preserve it when serializing library changes, materializing `LibraryRecord`, parsing Convex recent items, and reading playlist origin for device sync. Do not let later playlist edits clear the creation origin.
3. Set `origin: 'assistant'` only in the MCP `create_playlist` handler. Do not accept arbitrary user-supplied origin through a public route.
4. Suppress AI-playlist additions in both profile taste and TasteTally, including `BlendBuild.seedTally` and direct playlist-item contribution in `BlendBuild.load`. Preserve explicit likes. For assistant tracks, count a listen only after the agreed threshold; do not count below-threshold listens or skips. Ensure a later qualifying report for the same playback can still be accepted.
5. Update source tests and add behavior tests at action/MCP, Convex/library, and Blend seams. Use existing fakes and test style.
6. If `packages/shared` changes, run `npm run sync:shared` and inspect the generated API copy. Read Convex AI guidelines before editing Convex.
7. Run focused tests, then `npm run typecheck`, `npm run lint`, and `npm test` from `C:\dev\allegra-mcpcontrol`. Report exact failures. No production deploy or push is part of the current authorization.

## 8. Verified facts

- `apps/api/src/user/taste.ts` defines profile weights: play `+1`, skip `-0.5`, like `+3`, playlist add `+2`. The `applySignal` path increments `signals` for each applied signal.
- `apps/api/src/user/actions.ts` originally learned from playlist additions in `createPlaylist`, `addManyToPlaylist`, `addToPlaylist`, and `applyFromDevice`; MCP creation routes through `ListenerActions.createPlaylist`.
- `apps/api/src/user/tasteTally.ts` has a separate playlist-add bonus; `docs/api-contract.md` describes native playlist adds as `+5`, likes as `+10`, and heard minutes as another tally input.
- `apps/api/src/services/blendBuild.ts` seeds the tally from native likes and playlist items, excluding imported rows only. Its member load also uses recent library rows in the Blend candidate/taste layers. Assistant origin must be filtered there too.
- `packages/shared/library.ts` and the generated copy `apps/api/src/shared/library.ts` currently define `LibraryOrigin` as only `'import'`; parsing normalizes other values to no origin.
- `convex/schema.ts`, `convex/library.ts`, `apps/api/src/user/library.ts`, and `apps/api/src/db/convexLibrary.ts` currently persist or expose import origin only.
- The reported signal total changed by exactly 576 (3,451 minus 2,875). This is consistent with 576 additional profile signals, but does not identify their source. No event-level attribution was verified; correlation is not proven causality.
- Current target branch before this task was `d06fcd240104f39dafbb3612b7002f33680fd1d7`. Current target status after the partial edit: only `apps/api/src/user/actions.ts` modified. No test command has been run in this work session.

## 9. Known problems and findings

1. The underlying risk is real in code: a playlist add is a positive profile signal, and Blend has a separate playlist-add tally path. An AI-generated playlist with many tracks can contribute many profile signals without playback.
2. The user's before/after top artist and language metrics are aggregate snapshots. The repo does not currently tag existing MCP-created playlists or expose an event history proving which actions contributed to those scores. Do not claim the exact drift was caused by the experiment.
3. Existing AI-created playlists have no provenance marker. Do not infer their identity solely from title, artist, timing, or playlist contents. Backfill only if trustworthy MCP action logs or explicit playlist IDs are found.
4. Partial source edit refers to `LibraryRecord.origin` before that type exists. Finish type/storage changes before running the quality gate.
5. The current `listened` gate uses the 80% track-duration default, but that interpretation remains unanswered. Check whether all clients provide reliable duration and playback seconds, and make sure a below-threshold report does not consume the idempotency marker for a later qualifying update.
6. The root checkout contains unrelated dirty changes. Do not clean, reset, cherry-pick, or stage them as part of this task.

## 10. Remaining work, prioritised

1. Resolve or apply the default for the 80% threshold; inspect and preserve the partial `actions.ts` diff.
2. Complete assistant-origin persistence across shared types, API library records, Convex schema/functions, and client/API parsing.
3. Mark MCP `create_playlist` output as assistant-origin while leaving non-MCP user-created playlists unmarked.
4. Suppress assistant playlist additions from profile taste, TasteTally seeding, and Blend's direct library-row influence. Keep likes and qualifying listens.
5. Add regression tests for every path, including device sync, playlist edits, 79% vs 80%, unknown duration, explicit like, and tally/Blend seed behavior.
6. Run focused tests and the complete local gates; inspect `git diff` and `git status`.
7. Report findings and verification. Do not push this feature without explicit authorization for this change.

## 11. Plan for the next agent

1. Re-read the rules and inspect branch/status/diff. Acceptance: no unrelated files are changed and the partial edit is understood.
2. Implement and test persistence for `'assistant'` origin in a vertical slice: MCP creation -> library store -> Convex -> sync/readback. Acceptance: a created playlist retains origin after later updates and restart/readback.
3. Finish taste gates at every source. Acceptance: additions from assistant playlists add no taste or tally; normal playlists preserve existing behavior; likes still count; assistant-track listening below 80% is neutral; 80% or more counts once; unknown duration is ineligible.
4. Filter assistant items from Blend seed and live library candidate signals. Acceptance: tests show assistant rows cannot affect Blend until eligible engagement; likes and qualifying listens still can.
5. Run `npm run sync:shared` if needed, focused tests, then full typecheck/lint/test gate. Acceptance: all pass, or exact failures are recorded.
6. Review diff and status; provide evidence-tiered findings. Leave commit/push/deploy to a later explicit instruction.

## 12. Open questions

- Does “80 percent” mean 80% of an individual track's duration or 80% of all tracks in the playlist? Recommended default: individual track duration, matching the wording “listens until 80%” and the existing per-track listen event.
- Which already-created playlists came from AI? Recommended default: tag future MCP `create_playlist` calls now; do not backfill old playlists without trustworthy IDs or logs.
- Should AI-created playlists be visibly labeled in MCP `list_playlists` or only marked in storage? Recommended default: persist an internal origin and expose it only if needed for diagnostics; the user asked for background tagging.
- Push to main? Recommended default: do not push this separate taste change. Prior push authorization concerned realtime MCP controls.

## 13. Rules and guardrails

- `AGENTS.md`: read the current codebase map, CLAUDE.md, knowledge brief, docs index, and backlog; verify before claiming done; run typecheck, lint, and tests; one vertical slice at a time; preserve unrelated work.
- `CLAUDE.md`: `docs/api-contract.md` is the contract; shared source edits require `npm run sync:shared`; Convex source work requires generated AI guidelines; use strict TypeScript and existing test seams.
- User boundary: local implementation and tests are authorized; no production data access was done. Do not claim production impact, migrate live playlist rows, deploy, commit, or push this new feature without appropriate explicit authorization.
- Worktree boundary: use `C:\dev\allegra-mcpcontrol` (`feat/mcp-control`) for code. Preserve all unrelated dirty files in `C:\dev\allegra`.

## 14. Continuation instruction

Start by checking the target worktree status and reading the existing diff in `apps/api/src/user/actions.ts`. Then implement the assistant origin end to end, keeping the unanswered threshold question at the handoff default unless the user clarifies it. Finish the local tests and quality gates before reporting completion; do not claim the historical metrics are causally explained without event evidence.
