# Allegra specifics for cleanup

Shared by ponytail-session-allegra and ponytail-entirecodebase-allegra. Root `CLAUDE.md` wins
on any conflict. Read only the sections the scope touches.

## Behavior to preserve

Protect the guarantee, not the filename: dead internals inside these areas can go if the
guarantee and its tests survive. One implementation or one caller alone does not justify
deleting a test seam, platform adapter or lifecycle boundary.

- **Workspaces.** Root npm workspaces are `apps/api`, `apps/web`, `packages/*`, with one root
  lockfile. `apps/mobile` has its own lockfile and React pin; `apps/desktop` uses Cargo. Do not
  merge dependency trees. `packages/*` must not gain bare npm imports that make Metro bundle the
  root React (`tests/infra/infra-files.test.mjs` enforces this).
- **Generated copies.** `apps/api/src/shared/*` come from `scripts/sync-shared.mjs`
  (`SHARED_COPIES`). Change the source in `packages/shared`, run `npm run sync:shared`, keep the
  list and parity test right. `apps/api/src/types.ts` is a separate seam: judge drift, not text.
- **Web playback.** One layout-mounted `<audio>` (`apps/web/app/layout.tsx`), the
  `requestPlayback` funnel, load effects that read play state imperatively, seek-resume, paused
  intent and stale-event guards.
- **Android playback.** Kotlin Media3 owns the queue and confirmed state; JS mirrors and sends
  commands; Expo, iOS and test fallbacks are distinct. Keep queue tags, command serialization,
  load guards, offline recovery, saved-queue order, and correct ms ↔ seconds conversion
  (seconds everywhere outside native code).
- **Connect and LuvLink.** Connect is account-scoped, LuvLink room-scoped. Similar transport code
  is not interchangeable. Keep account isolation, expiry, retries, generation guards, presence.
- **Streaming and providers.** `Range` forwarded; upstream 206, `Content-Range`, `Accept-Ranges`
  preserved. Deadlines cover body reads; one provider failing never blocks the next.
- **Vercel.** Serverless: in-process state is not durable coordination and timers do not replace
  scheduling. API and `.well-known` rewrites precede the app fallback. Keep the documented JSON
  envelope and the OAuth, MCP and media exceptions.
- **Convex.** Read `convex/_generated/ai/guidelines.md` first. Convex Auth owns `users`; listener
  data lives in `profiles` and dedicated tables. Keep auth, validation, retention, erasure,
  ownership, outbox and tombstone guarantees. Schema cleanup needs evidence about deployed data
  and every client version still running.
- **Karaoke** stays on the device with a working fallback or capability message. Native recovery
  and update paths stay even when normal UI never calls them.
- **UI.** Shared tokens, accessibility, reduced motion and press primitives stay authoritative.
  Keep Android registrations, hidden navigation routes, deep links, widgets, the island, and
  desktop consumers (`bridge.js`, `mini.html` via `include_str!`, `link.rs` protocol handling).
- **Release and privacy.** An available update does not mean every installed client updated.
  No provider secrets in public bundles. Session replay stays off.

## Commands with side effects

- `npx convex dev --once` **pushes the dev deployment**. It is the project's required step after
  editing `convex/`; run it only when the user's dev deployment is set up and the session already
  works against it. Otherwise report it as the remaining step. Never run `convex deploy`.
- `scripts/vercel-build.mjs` in production mode deploys Convex. Do not run it to finish a gate.
- No release workflows, pushes, tags or `vercel` deploys from cleanup.

## Scanners: known calibration

- `npm run knip:mobile -- --no-progress` checks **files only**. `apps/mobile/knip.json` ignores
  dependencies and treats tests and scripts as entries, so it cannot prove deps, exports or
  test-only islands unused.
- A broad root knip run flags known-live `api/index.ts`, mobile root and config files, and
  `apps/desktop/src/bridge.js`. Calibrate entries and workspace scope; never turn raw output into
  deletions. Prefer `npx knip --workspace <dir>` per root workspace.
- graft first for discovery and `graft callers <sym> --depth all` before any change.
  codebase-memory needs `check_index_coverage` on relied-on files. Neither replaces registration
  checks.
- Check explicitly: framework entrypoints, `@shared` aliases, `SHARED_COPIES` inputs,
  `makeFunctionReference` / `anyApi`, Convex `'module:fn'` strings, Expo module registration,
  worker URLs, Rust `include_str!`.
- The lyric provider cascade falls back on purpose; a user-requested search across all providers
  is a different path. Don't merge them.
- `tools/recommendations` has documented manual benchmark use. Root test scripts do not cover
  every file; check runner globs and CI commands.

## Gates

Root, for any changed code (PowerShell: `npm.cmd`; don't paste Bash syntax into PowerShell):

```bash
npm run typecheck && npm run lint && npm test
```

Add only what the change touches:

| Changed | Also run |
| --- | --- |
| `packages/shared` copied files | `npm run sync:shared`, then `npm run infra:test` (parity) |
| `convex/` | `npm run convex:test`; `npx convex dev --once` under the rule above |
| `apps/mobile` JS/TS | `npm run mobile:check`, after `convex:test` finishes, never concurrently |
| Kotlin | `cd apps/mobile/android && ./gradlew :app:testDebugUnitTest` (JDK 17, Android SDK) |
| `apps/desktop` | `cargo test --locked` in `apps/desktop` |
| Web UI behavior | the e2e specs for that view (`npm run e2e -- <spec>`); visual changes at 360 / 768 / 1280 / 1920 |
| Native playback, background, cold launch, updates | emulator or device evidence, or state it is missing |

Version bumps: a change reaching APK build paths (`.github/workflows/mobile-apk.yml`) needs
`expo.version` in `apps/mobile/app.json` above the last released one; a change under
`apps/desktop/` needs `version` in `apps/desktop/Cargo.toml` above the last released one. Reuse a
bump the pending change already has; never bump twice for one unreleased change. Local static
checks never prove physical-device, audible, production or release behavior.

## Leads to reverify (2026-11-15, HEAD `0c2c7d74`)

Candidates from preparation only. Recheck live source before any action.

1. `apps/mobile/src/components/stream/AddListSheet.tsx`: knip and graph found no runtime caller;
   the mobile guide still calls it active. Retired or disconnected?
2. `packages/shared/moodPrompts.ts` vs `apps/api/src/user/moodPrompts.ts`: same algorithm,
   different input types. Candidate for one source via `SHARED_COPIES`, keeping input shape and
   time-of-day semantics.
3. `apps/mobile/src/services/import/importApi.ts` vs `services/spotify/spotifyApi.ts`: shared
   request, abort, timeout and envelope code; error and Retry-After handling differ. Extract only
   the truly common core.
4. `apps/mobile/src/screens/PlaylistsScreen.tsx` loads full playlist songs (with lyrics, via
   `database/playlistQueries.ts:getPlaylistSongs`) to show four covers; `store/playlistStore.ts:
   fetchPlaylists` builds liked IDs from full songs. Consider bounded cover/ID reads; keep
   online/local merge, order and dedupe rules; don't narrow the shared function for other callers.
5. `convex/relations.ts`, `schema.ts` `songRelations`, `profiles.playStats`: possible legacy.
   Check gateway string callers, external consumers and stored records. DECIDE, not REMOVE.
6. `apps/web/src/hooks/usePlaylists.ts`: legacy library reads beside revisioned changes, with
   comments explaining own-write rereads. Verify migration and cursor behavior first.
7. `apps/mobile/scripts/fetch-pr-metadata.js`, `inspect-pr.js` and `pr_review_context.json`: old
   review tooling for another repo with old diffs. Check use and sensitive content without echoing
   it. Removing a secret from a file does not revoke it or clean history.
8. `apps/mobile/CLAUDE.md` mixes current rules with removed UI. Refresh from live source; keep the
   incident explanations.
9. Large orchestrators (`apps/web/src/App.tsx`, `useAudioPlayer`, mobile `PlayerContext`,
   `playerStore`, `LibrarySync`, native `IslandView`, `packages/connect/src/connectSession.ts`):
   look for specific redundant responsibilities, not size-driven splits.
