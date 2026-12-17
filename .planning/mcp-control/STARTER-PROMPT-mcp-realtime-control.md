Copy everything below the line.

---

You are working on Allegra, a music streaming monorepo at `C:\dev\allegra` (default branch `main`;
create a `feat/mcp-control` branch or reuse the empty worktree `C:\dev\allegra-mcpcontrol`).

Goal: let an assistant connected over MCP (ChatGPT, Claude) control Allegra in real time — see
what's playing and on which device, control playback, move it between devices, edit the queue,
play any song/playlist/album/artist/mix — by adding MCP tools that send Allegra Connect commands.

Read these first, in order, and do not rely on any earlier conversation:
1. `.planning/mcp-control/HANDOFF-2026-12-17-mcp-realtime-control.md`
2. `CLAUDE.md`
3. `docs/mcp-contract.md`
4. `docs/connect-contract.md`
5. `.planning/connect-and-sync/REMOTE-CONTROL-PLAN.md` and `V2-IMPLEMENTATION-SPEC.md`
6. `convex/_generated/ai/guidelines.md` (before any change in `convex/`)

Approved by the user (2026-12-17): the tool list in the handoff section 10 and the build order
devices/state → playback → queue → play anything → library extras → AI features → navigation.
You may implement, test, commit on the feature branch and update docs. Ask before pushing to
`main` or merging.

Work order:
1. Secret-gated Convex functions in `convex/connect.ts` for state, devices, send, transfer and
   command outcome (handoff section 11 step 1), with `convex/connect.test.ts` tests.
   `npx convex dev --once`, `npm run convex:test`.
2. API gateway references and MCP tools for devices/state, playback control and queue, with a
   bounded send-and-wait-for-ack helper; tests in `apps/api/src/mcp/server.test.ts`; update
   `docs/mcp-contract.md`.
3. Real check on http://localhost:5173 (`npm run dev`) with an MCP client against
   `http://localhost:8080/api/mcp`: the web player must respond.
4. Then play-anything, library extras, AI features, navigation, one change each.

Quality gates for every change: `npm run typecheck`, `npm run lint`, `npm test`,
`npm run convex:test`. A web test in `androidRelease.test.ts` is flaky; rerun before blaming your
change. Bump `expo.version` only if `apps/mobile` changes. Finish the goal with
`/ponytail-session-allegra level=full`.

Open questions: ask the user once; if there's no answer, use the defaults in handoff section 12.

Report to the user after each step: what changed (paths), test results with numbers, what you
checked live, and what's next.
