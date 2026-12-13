Copy everything below the line.
---
Continue LuvLyrics phone playback reliability and the scoped player UI follow-up in C:\Users\nithy\.codex\worktrees\luv-reliability\allegra, branch fix/mobile-playback-reliability. Do not rely on any earlier chat.

Read .planning/playback-glitches/HANDOFF-2026-12-12-phone-playback.md first, then docs/current-codebase.md, AGENTS.md, CLAUDE.md, audit/CODEBASE-KNOWLEDGE.md, docs/README.md, audit/FIX-BACKLOG.md, apps/mobile/AGENTS.md, apps/mobile/CLAUDE.md, apps/mobile/DESIGN.md, apps/mobile/src/ui/AGENTS.md and .planning/playback-glitches/2026-12-12-UI-REVIEW.md. Preserve all existing changes. The original checkout C:\dev\allegra is on an unrelated dirty branch.

The user authorized playback management, reliability, player button motion/layout, tests and end-to-end version bump and launch. They asked to hand off before completion. No PR or release yet.

1. Inspect git status, git diff and the two running gate logs named in the handoff. Confirm the restored song pauses once, then plays on the next deliberate load. Repeat the seven focused suites.
2. Finish the missing-engine and recovery edge cases, then implement the UI review using Luna Max and the Charles UX and polish skills. The prior Luna worker made no edits. Preserve native ownership and do not double-skip.
3. Validate every lifecycle case listed in the handoff. Finish the architecture and quality review and cleanup. Run root typecheck, lint and tests, then mobile:check and Android unit tests. Verify the player on a device or emulator. Report missing evidence.
4. Recheck 1.73.2, listener notes and rollback source. Commit, push, open a draft PR, wait for green checks and emulator launch, merge normally, monitor publication and verify apk-latest and upgrade. No attribution lines. Follow the handoff defaults. Ask once only for material unresolved decisions.
5. Give short factual progress updates. Finish with the diff, test counts, PR and release links, and any remaining risks or blockers.
