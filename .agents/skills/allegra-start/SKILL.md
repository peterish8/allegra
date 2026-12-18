---
name: allegra-start
description: Start an Allegra repository session by loading its engineering rules, code owners, branch convention, and the decisions or past failures relevant to the task.
---

# Allegra session start

Run this when the user asks for `allegra-start`. Locate the active Allegra checkout with `git rev-parse --show-toplevel`. The repo has `apps/web`, `apps/mobile` and `convex`. From outside a checkout on the owner's Windows machine, use `C:/dev/allegra` for orientation.

1. Read `docs/session-start.md` first and check `git status --short --branch`. Take account of changes already in progress.
2. Treat `docs/current-codebase.md` as the main map. Verify its relevant rows against the active source and Git. Follow root `AGENTS.md` and `CLAUDE.md`, plus any instructions for the affected directory. Read only missing context and the matching references from the brief. If the checkout predates the brief, read the copy on the known current main ref for orientation and verify it against the working checkout.
3. Continue the user's task using the actual source and the repository's checks. If this was a startup-only request, acknowledge readiness and report the active branch and any relevant pending work briefly.

## Session closeout

Before ending each session, the main agent checks `docs/current-codebase.md` against the verified session changes. Update stale owners, entry points, source versions, or verification links before the final report. Record source and deployment evidence separately. Leave accurate sections alone. Subagents report the affected rows, suggested changes, and evidence to the parent. Only the main agent edits the map.

Record confirmed, reusable decisions and failures in the existing decision or learning log. Include the cause, prevention, and verification. Update the startup brief when ownership or workflow changes.
