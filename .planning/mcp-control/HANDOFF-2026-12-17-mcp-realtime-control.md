# Handoff — realtime MCP control of Allegra (2026-12-17)

Status: **designed, not built.** The user decided on 2026-12-17 that Codex builds this later
("u dont do heyclicky stuffs let u do /detail-handoff i will do with codex later!").

## 1. Read first

1. This file.
2. `CLAUDE.md` (repo root): hard rules, the three playback invariants, commit/branch/version rules.
3. `docs/mcp-contract.md`: the MCP server contract (auth, statelessness, tool list, error shape).
4. `docs/connect-contract.md`: the Connect wire contract (devices, ownership epochs, commands,
   args, errors). Everything in this plan rides on it.
5. `.planning/connect-and-sync/REMOTE-CONTROL-PLAN.md` and `V2-IMPLEMENTATION-SPEC.md`: how remote
   control between the apps was designed (V2 = `sendV2`, deadlines, request ids).
6. `convex/_generated/ai/guidelines.md`: mandatory before touching `convex/`.
7. `apps/mobile/CLAUDE.md` only if a change touches the phone app.

## 2. Project context

- Allegra: music streaming web app + LuvLyrics Android + Windows wrapper. Monorepo at
  `C:\dev\allegra` (npm workspaces, one root `npm install`).
- `apps/api`: Node 22 + Express + TypeScript, one Vercel Function. The MCP server is
  `apps/api/src/mcp/` (stateless, one `McpServer` per HTTP request, OAuth 2.1 bearer).
- `convex/`: Convex backend. Connect (cross-device playback) is `convex/connect.ts`; validators in
  `convex/schema.ts`.
- `packages/connect`: the client-side Connect session, routing, queue staging used by web and phone.
- Production: https://allegravibe.vercel.app (MCP endpoint `/api/mcp`). Vercel only.
- Branch: work on a `feat/` branch off `main`. The user has been asking for direct pushes to
  `main`; confirm per task (see section 4).
- Commands (from repo root):
  - `npm run dev` (API :8080 + web :5173), `npm run typecheck`, `npm run lint`, `npm test`
  - API tests only: `npm test --prefix apps/api`; one file:
    `cd apps/api && node --import tsx --test src/mcp/server.test.ts`
  - Convex: `npm run convex:test`; push dev deployment + regenerate `_generated`:
    `npx convex dev --once` (never hand-edit `convex/_generated`). Production Convex deploys from
    the Vercel build.

## 3. Goal and current status

Goal: an assistant connected over MCP (ChatGPT, Claude) can run Allegra in real time like the
phone remote does: see what is playing and on which device, play/pause/skip/seek/volume, move
playback between devices, play any song/playlist/album/artist/mix, edit the live queue, and use
lyrics/DJ/blend features. The user's reference was heyclicky.com (a screen-reading desktop
assistant); Allegra does not need screen reading because Connect already carries every playback
command between devices in real time.

Status: nothing of this is implemented. What exists on `main` today (commit `be7e4866`,
2026-12-17): 23 MCP tools including `search_catalog_batch`, `discover_music` (top_songs only),
`create_playlist` with ordered `songIds`, `add_songs_to_playlist`, `remove_songs_from_playlist`,
`reorder_playlist`, `update_playlist`. A worktree `C:\dev\allegra-mcpcontrol` on branch
`feat/mcp-control` was created for this work and left empty (no commits); delete or reuse it.

## 4. Decisions and approvals

| Date | Decision | User's words | Status |
| --- | --- | --- | --- |
| 2026-12-17 | Build realtime control as MCP tools over Connect, list in section 10 | "now say that list" → "Start building" | approved scope |
| 2026-12-17 | Claude does not build it; Codex will | "u dont do heyclicky stuffs let u do /detail-handoff i will do with codex later!" | approved |
| 2026-12-17 | Push directly to `main` after testing (for the earlier MCP work) | "propelry test propelry and push directly!" | approved for that task; ask again for this one |
| 2026-12-17 | Order: devices + playback + queue first, then play-anything, then AI features, then navigation | presented, user said "Start building" | approved |

The next agent may: implement, test, commit on a feature branch, update docs. It must ask the user
before pushing to `main` or merging unless the user repeats the direct-push instruction.

## 5. What was done this session (context, not this feature)

- `fix(api)` 5b9f9311: ChatGPT OAuth sign-in failed with "Unknown client or redirect_uri is not
  registered". Cause: ChatGPT's client metadata document declares `private_key_jwt` but lists
  `none` as supported; `apps/api/src/oauth/clients.ts` now accepts a document that supports `none`.
- `feat(api)` be7e4866: batch search, bulk playlist tools, `discover_music`, version-aware matcher
  (`apps/api/src/mcp/match.ts`, `batch.ts`, `tools.ts`, `apps/api/src/user/actions.ts`
  `createPlaylist`/`addManyToPlaylist`/`removeManyFromPlaylist`/`reorderPlaylist` = one library
  batch each). Matcher was checked against live catalog results (Arabic Kuthu, Naa Ready, Yaathe).
- `fix(infra)` 4459ca4e: every Vercel deploy failed in `npm install` because `onnxruntime-node`'s
  postinstall downloads GPU binaries from nuget.org and timed out. `vercel.json` install command
  is now `ONNXRUNTIME_NODE_INSTALL=skip npm install` (documented in `infra/README.md`).

## 6. Where everything lives

| Artifact | Purpose |
| --- | --- |
| `apps/api/src/mcp/tools.ts` | every MCP tool; add new tools here (or split into `tools/*.ts` if it grows) |
| `apps/api/src/mcp/server.ts`, `context.ts` | per-request server, caller loading |
| `apps/api/src/mcp/server.test.ts` | drives tools through the real MCP client with fakes; copy its pattern |
| `apps/api/src/db/convexGateway.ts` | every Convex function the API calls (via `makeFunctionReference`, secret-gated) |
| `convex/connect.ts` | Connect functions: `devices` :738, `state` :748, `sendV2` :986, `transfer` :1062, `enqueue` :536, `requireUser` :202, `requireOwnedDevice` :208 |
| `convex/schema.ts` | `connectCommandKind` :87, `connectCommandArgs` :135, `playerStateSnapshot` :105 |
| `convex/library.ts` | example of secret-gated server functions (`requireSecret` from `convex/profiles.ts`) |
| `packages/connect/src/` | client session/queue logic; receivers of commands live in the apps |
| `docs/connect-contract.md` | command table, queue edit rules, errors |
| `docs/mcp-contract.md` | update with every new tool |
| `.planning/mcp-control/` | this handoff and the starter prompt |

## 7. How to work with the artifacts

- Add a Convex function: read `convex/_generated/ai/guidelines.md`, write it with validators,
  run `npx convex dev --once`, then `npm run convex:test`. Don't run `convex:test` and
  `mobile:check` at the same time (CLAUDE.md, learning log item 20).
- Call it from the API: add a reference in `apps/api/src/db/convexGateway.ts` the way the existing
  ones are declared, pass the server secret, wrap with the existing timeout helpers.
- New MCP tool: register in `tools.ts` with `bound(...)` (needs the listener) or `safely(...)`
  (catalog only); return `ok(...)` compact JSON or `fail('user-facing message')`; set annotations
  (`READ`, `LOOKUP`, `WRITE`, `DESTRUCTIVE`). Add a test in `server.test.ts`.
- Deploy: pushing to `main` deploys; check `gh api repos/peterish8/allegra/commits/<sha>/status`
  for the `Vercel` context, and `npx vercel inspect <dpl> --logs` on failure.
- After a deploy, ChatGPT only sees new tools after the connector is disconnected and reconnected
  and a new chat is started (observed 2026-12-17).

## 8. Verified facts

- MCP identity: the API's `userId` is the Convex Auth user id (`apps/api/src/auth/verifier.ts:68-81`,
  `subjectUserId` splits `<userId>|<sessionId>`). Connect keys everything on the same id
  (`convex/connect.ts:202`, `liveAuthUserId` in `convex/liveUser.ts:14`). So an MCP caller maps
  to the listener's Connect state with no lookup.
- Every public Connect function authenticates with `requireUser` (Convex Auth). The API cannot call
  them as the user; it needs **new secret-gated functions** (pattern: `convex/library.ts:216`
  `apply` with `requireSecret(args.secret)` and `userId` as an argument).
- `sendV2` (`convex/connect.ts:986`) requires a registered, owned source device
  (`requireOwnedDevice(fromDeviceId)`), the target to be the active device, the matching ownership
  epoch, and `requireV2Target`. Queue edits need protocol ≥ `PROTOCOL_QUEUE_EDIT` (3).
- Command kinds (`convex/schema.ts:87`): play, pause, seek, next, prev, volume, shuffle, repeat,
  play_song, queue_add, queue_remove, queue_move, queue_clear, take_over. Arg shapes in
  `docs/connect-contract.md` "Commands" (queue max 50 snapshots, `queue_add.more` max 49).
- `playerState.queue` holds at most 50 snapshots; `play_song.queue` is the new queue.
- `issuedBy` (schema :584) records the account id; `sourceDeviceId` records the device.
- Device online status comes from the Presence component (room `connect:<userId>`), not the
  `devices` table.
- Not re-checked: how each client renders a command whose `sourceDeviceId` is not one of its
  registered devices (UI like "Controlled from …"). Check web and Android receivers before choosing
  a virtual source id.

## 9. Known problems and findings

- No server-side identity exists for "the assistant" as a Connect source. Options: (a) register a
  virtual device per account (`kind` would need a new value, e.g. `assistant`, with
  `canPlay: false`, which touches the schema and both clients' device lists), or (b) let the
  secret-gated server mutation enqueue with a reserved `sourceDeviceId` like `mcp` and skip the
  source-device check. (b) is smaller; confirm clients don't crash on an unknown source.
- Command results are asynchronous: `sendV2` only queues. A tool that says "done" must wait for the
  outcome (poll the command row up to its deadline, ~a few seconds) and return the confirmed state,
  or say clearly that the device didn't confirm.
- Android receivers from build `a8577af` require `ownershipEpoch` in `take_over` state; the server
  already always sends it (connect-contract.md).
- The phone app cannot be woken remotely; a command to an offline device must fail with `offline`.
- Vercel function time: keep each tool under ~10 s (deadline + one poll loop).

## 10. Remaining work, prioritised (the tool list the user approved)

1. **Devices and state** — `get_now_playing` (song, position computed from `positionSec` +
   `positionAt`, playing, device, volume, shuffle, repeat), `list_devices` (name, kind, online,
   active), `transfer_playback` (to a device; server-side equivalent of `transferV2`/`transfer`).
   Done = works against a real web tab and the phone, tests in `convex/connect.test.ts` and
   `server.test.ts`.
2. **Playback control** — `play`, `pause`, `next_track`, `previous_track`, `seek`, `set_volume`,
   `set_shuffle`, `set_repeat`. Done = each returns the confirmed state after the device acks.
3. **Queue** — `get_queue`, `add_to_queue` (many, next or end), `remove_from_queue`,
   `move_in_queue`, `clear_queue`, `save_queue_as_playlist`. Done = protocol-3 targets only, a clear
   `update_required` message otherwise.
4. **Play anything** — `play_song` (id, or search text via the batch matcher), `play_playlist`,
   `play_liked_songs`, `play_album`, `play_artist` (from start, from a song, shuffled; queue built
   server-side, max 50), `play_mix` (several playlists/artists shuffled, optional save),
   `play_radio` (radio service exists: `services.radio`).
5. **Library extras** — `like_current_song`, `add_current_song_to_playlist`, `duplicate_playlist`,
   `merge_playlists`, `get_recently_played`.
6. **AI features** — `get_lyrics_now` (line at current position), `translate_current_song`,
   `start_dj`/`dj_say` (DJ routes exist), `mood_mix`, `sleep_timer` (needs a client-side timer or a
   scheduled pause command), `start_blend`/`get_blend` (Blend exists in Convex), `luvlink_room`.
7. **App navigation** — `open_view` (show playlist/artist/lyrics/settings on the open app),
   `show_karaoke`/`set_karaoke_mix`. Needs a new non-playback command kind and client handling
   in web and Android; biggest change, do last.

## 11. Plan for the next agent

1. Convex: add secret-gated `mcpState`, `mcpDevices`, `mcpSend` (and `mcpTransfer`) in
   `convex/connect.ts` reusing `findPlayerState`, `readOwnership`, `listDevices`, `enqueue`,
   `assertCommandPair`; pick the source-identity option from section 9 after checking the clients.
   Add `mcpOutcome` (read one command's status). Tests in `convex/connect.test.ts` (cross-user
   refusal, offline target, stale epoch, queue edit on protocol 2 → `update_required`).
   `npx convex dev --once`, `npm run convex:test`.
2. API: gateway references; MCP tools for sections 10.1–10.3 in `tools.ts` with a shared
   "send then wait for outcome" helper (bounded, ≤ ~5 s). Tests in `server.test.ts` with a fake
   gateway. Update `docs/mcp-contract.md` and, if new Convex functions are public-facing,
   `docs/connect-contract.md`.
3. Real check: `npm run dev`, open http://localhost:5173 signed in, start a song, call the tools
   through an MCP client (e.g. MCP Inspector against `http://localhost:8080/api/mcp` with a token)
   and watch the web player respond. Then the phone if available.
4. Section 10.4 (play anything), then 10.5, 10.6, 10.7, each its own change.
5. Gates every step: `npm run typecheck`, `npm run lint`, `npm test` (the web test
   `androidRelease.test.ts` "an open page picks up a build..." is flaky: rerun before blaming your
   change), `npm run convex:test`. No phone build changes expected; if `apps/mobile` changes, bump
   `expo.version` in `apps/mobile/app.json`.
6. End of goal: run `/ponytail-session-allegra level=full` (CLAUDE.md) and report its line.

## 12. Open questions (with defaults)

- Virtual source identity for the assistant: default option (b), reserved source `mcp`, if both
  clients tolerate an unknown source; otherwise (a).
- Should playback tools require the listener's confirmation in the host? Default: annotate as
  non-destructive writes (no confirmation), except `clear_queue` (destructive).
- Push straight to `main`? Default: feature branch + ask, because this touches Convex and both
  clients.
- `sleep_timer` implementation: default a Convex scheduled `pause` command at the chosen time.

## 13. Rules and guardrails

- Hard rules (CLAUDE.md): `docs/*-contract.md` changes are announced, never silent; no secrets in
  the frontend; duration always seconds; strict TS, no `any`; bound outbound work; no `console.log`.
- Playback invariants (CLAUDE.md): one funnel `requestPlayback`; load effects never depend on
  `isPlaying`; seek resumes if it was playing. Client receivers must keep these.
- Never log listens, likes or skips because an assistant played or queued a song.
- Identity only from the verified bearer token, never a tool argument (docs/mcp-contract.md).
- Never claim a command worked without the device's acknowledgement.
- Convex: never hand-edit `_generated`; read the guidelines file first.
- Commits: conventional (`feat(api):`, `feat(convex):`); no co-author or tool-origin lines
  (CLAUDE.md "Commits"); regular merge commits, no squash.
- Worktrees: remove `node_modules` junctions with `rmdir` before `git worktree remove`.

## 14. Continuation instruction

Start with section 11 step 1: read `convex/connect.ts` around `sendV2` and the client receivers to
choose the assistant's source identity, then add the secret-gated Convex functions with tests.
Keep each step one reviewable change and report to the user after each.
