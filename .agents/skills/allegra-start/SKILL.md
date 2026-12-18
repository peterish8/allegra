---
name: allegra-start
description: Start an Allegra repository session by loading its engineering rules, code owners, branch convention, and the decisions or past failures relevant to the task.
---

# Allegra session start

Run this when the user asks for `allegra-start`. Locate the active Allegra checkout with `git rev-parse --show-toplevel`. The repo has `apps/web`, `apps/mobile` and `convex`. From outside a checkout on the owner's Windows machine, use `C:/dev/allegra` for orientation.

1. Read `docs/session-start.md` first and check `git status --short --branch`. Take account of changes already in progress.
2. Follow root `AGENTS.md` and `CLAUDE.md`, plus any instructions for the affected directory. Read only missing context and the matching references from the brief. If the active checkout predates the brief, read the copy on the known current main ref for orientation. Check the working checkout before acting on paths, versions, or behavior.
3. Continue the user's task using the actual source and the repository's checks. If this was a startup-only request, acknowledge readiness and report the active branch and any relevant pending work briefly.

When work uncovers a confirmed, reusable decision or failure, add a short entry to the existing decision or learning log as appropriate. Include the cause, the prevention, and where it was verified. Refresh an outdated pointer in the startup brief when ownership or workflow changes. Keep release snapshots and task chatter out of the brief.
