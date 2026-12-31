Copy everything below the line.

---

Continue Allegra assistant-playlist taste guardrails in `C:\dev\allegra-mcpcontrol`, branch `feat/mcp-control`. Read `C:\dev\allegra\.planning\mcp-control\HANDOFF-2026-12-17-assistant-playlist-taste.md` first and follow it exactly. Do not rely on prior conversation.

Read these files before editing, in order:

1. `C:\dev\allegra-mcpcontrol\AGENTS.md`
2. `C:\dev\allegra-mcpcontrol\CLAUDE.md`
3. `C:\dev\allegra-mcpcontrol\docs\current-codebase.md`
4. `C:\dev\allegra-mcpcontrol\audit\CODEBASE-KNOWLEDGE.md`
5. `C:\dev\allegra-mcpcontrol\docs\README.md`
6. `C:\dev\allegra-mcpcontrol\audit\FIX-BACKLOG.md`
7. `C:\dev\allegra\.planning\mcp-control\HANDOFF-2026-12-17-assistant-playlist-taste.md`
8. `C:\dev\allegra-mcpcontrol\apps\api\src\user\actions.ts` and inspect its current diff before changing it.
9. The MCP, shared-library, Convex, Blend, and test files listed in the handoff.

The user approved investigating the profile shift, marking AI-created playlists in the background, and excluding their songs from taste until an explicit like or qualifying listen. A partial edit exists only in `apps/api/src/user/actions.ts`; preserve and complete it. The recommended default for “80%” is at least 80% of a track's duration. The exact meaning was asked but not answered; ask once if useful, otherwise use the handoff default. Do not infer or bulk-tag historical playlists without trustworthy action logs or user-provided IDs.

Work order:

1. Check `git status --short --branch` and the partial diff; preserve all unrelated changes.
2. Add assistant origin to the shared library type and persist/read it through API records, Convex, and sync. Mark only MCP `create_playlist` calls as assistant-created.
3. Suppress assistant playlist-add profile signals and Blend/TasteTally signals. Preserve explicit likes and allow listen signals only at or above the agreed per-track threshold. Ensure idempotency allows a later qualifying report.
4. Add behavior tests covering MCP creation, persistence, normal playlists, sync adds, explicit likes, below/at-threshold listens, unknown duration, and Blend/tally inputs.
5. If shared code changes, run `npm run sync:shared`. Read `convex/_generated/ai/guidelines.md` before Convex edits.
6. Run focused tests and then `npm run typecheck`, `npm run lint`, and `npm test` from the target checkout root. Inspect the complete diff/status and report exact results.

Local implementation and tests are authorized. No production migration, deployment, commit, or push is authorized for this separate taste change; earlier push authorization applied to realtime controls. Keep updates concise and evidence-based. Distinguish verified source behavior from the unproven historical cause of the aggregate taste shift.
