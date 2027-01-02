# Allegra codebase map

Checked 2027-01-02: LuvLyrics 2.2.0 (versionCode 1067001) is released from `ce2641cf` on `apk-latest`,
`luvlyrics-android-latest` and `v2.2.0`. Check the matching workflow, release asset, or device before
claiming that a later feature or version has shipped.

## Start here

1. Read the [session brief](session-start.md) and [agent rules](../CLAUDE.md), then use the row for your task below.
2. Load the matching [codebase knowledge](../audit/CODEBASE-KNOWLEDGE.md) section and its cited source entry points. The core brief is enough to choose the owning layer.
3. Check the live diff before changing a cited area. The [fix backlog](../audit/FIX-BACKLOG.md) records findings against the initial audit snapshot. Concurrent playback work can change their status.

| Change | Read first | Entry points |
| --- | --- | --- |
| Web routes, shell or controls | [Architecture](architecture.md), [web design](../DESIGN.md), audit §§2, 5, 9 | [Root layout](../apps/web/app/layout.tsx) → [ClientShell](../apps/web/app/ClientShell.tsx) → [App](../apps/web/src/App.tsx). App routes local and remote transport. [useAudioPlayer](../apps/web/src/hooks/useAudioPlayer.ts) owns the browser audio lifecycle. |
| Express API and providers | [API contract](api-contract.md), [provider integration](provider-integration.md), audit §§4, 7 | [Vercel API export](../api/index.ts) → [Express app](../apps/api/src/app.ts) → [service wiring](../apps/api/src/services.ts). Catalog supplies the stream destination. Preserve Range and 206 in the [stream resolver](../apps/api/src/lib/streamResolver.ts). |
| Auth, accounts and library | [Google setup](auth-convex-google.md), [API contract](api-contract.md), audit §§2, 4, 7 | [Convex Auth](../convex/auth.ts), [Express auth](../apps/api/src/auth/auth.ts), [schema](../convex/schema.ts), [shared library operations](../packages/shared/library.ts), [phone outbox](../apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics/data/LibrarySync.kt). Convex Auth owns users. Listener data lives in profiles and dedicated tables. |
| Connect and LuvLink | [Connect contract](connect-contract.md), [LuvLink contract](luvlink-contract.md), audit §§2, 4 | [Connect session](../packages/connect/src/connectSession.ts), [routing](../packages/connect/src/routing.ts), [the phone's own session](../apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics/live/Session.kt), [Connect functions](../convex/connect.ts), [LuvLink functions](../convex/luvLink.ts). Connect is account-scoped. LuvLink is room-scoped. Audio stays on the playing device. |
| Music World Cup and taste signals | [API contract](api-contract.md), [MCP contract](mcp-contract.md#music-world-cup) | [Web Cup](../apps/web/src/components/WorldCupPage.tsx), [Android Cup](../apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics/ui/WorldCupPage.kt), [API routes](../apps/api/src/routes/worldCup.ts), [service](../apps/api/src/services/worldCup.ts), [shared bracket and vote rules](../packages/shared/worldCup.ts), [Convex persistence](../convex/worldCup.ts), [recommendations](../apps/api/src/services/recommendations.ts). |
| AI Connect and MCP | [MCP contract](mcp-contract.md) | [Setup and prompts](../apps/web/src/components/AiConnectPage.tsx), [MCP HTTP server](../apps/api/src/mcp/server.ts), [tool registry](../apps/api/src/mcp/tools.ts), [device and playback tools](../apps/api/src/mcp/connect.ts). |
| Android player, library or design | [LuvLyrics rules](../apps/luvlyrics-android/CLAUDE.md), [style guide](../.planning/luvlyrics-android/DESIGN.md) | The [LuvLyrics code map](../.planning/luvlyrics-android/CODEMAP.md) has a row per feature. Start at [App](../apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics/App.kt), [Room](../apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics/ui/Room.kt) (layout) and [Player](../apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics/play/Player.kt). |
| Friends and profile pictures | [API contract](api-contract.md), [Convex README](../convex/README.md) | [Friends functions](../convex/friends.ts), [picture permits](../convex/faces.ts), [Cloudflare worker](../workers/faces/index.mjs), [phone side](../apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics/social/Friends.kt). Pictures stay off until the worker is deployed and Convex has its two settings. |
| The retired React Native app | [Its rules](../apps/mobile/CLAUDE.md), audit §§2, 9–11 | `apps/mobile`. Kept for reference; it no longer ships. |
| Windows shell | [Desktop README](../apps/desktop/README.md), audit §§2, 11 | [Main and mini WebViews](../apps/desktop/src/main.rs), [page bridge](../apps/desktop/src/bridge.js), [updater](../apps/desktop/src/update.rs). Hosted UI changes reach the Windows app through the live site. |
| Deploy, updates or verification | [Workflows](workflows.md), audit §§10–12 | [Vercel routing](../vercel.json), [Vercel build](../scripts/vercel-build.mjs), [root CI](../.github/workflows/ci.yml), [LuvLyrics checks](../.github/workflows/luvlyrics-android.yml), [LuvLyrics release](../.github/workflows/luvlyrics-android-release.yml), [Windows workflow](../.github/workflows/desktop.yml). |

## Recent changes in source

| Revision | What is present | Where to work |
| --- | --- | --- |
| LuvLyrics 2.2.0 | Play on both (one account's devices in step, Connect protocol 4). The player beside the page on wide tablets, and two columns for artists and search. Tap the open tab for the top, then back; pages left alone tidy themselves up. New glass logo and icons. Profile pictures are built and off. Two real devices playing together has not been recorded yet. | [Sync engine](../apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics/live/Session.kt), [its tests](../apps/luvlyrics-android/app/src/test/java/com/peterish8/luvlyrics/live/SessionTest.kt), [side player](../apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics/ui/SidePlayer.kt), [tabs and pages](../apps/luvlyrics-android/app/src/main/java/com/peterish8/luvlyrics/ui/Nav.kt), [tablet tests](../apps/luvlyrics-android/app/src/test/java/com/peterish8/luvlyrics/ui/TabletTest.kt). |
| Web PR #174 | Private Quick and AI Cups share account progress across web and Android. Completed Cups show the podium and can export private playlists. Votes feed the recommendation mix and the MCP taste summary when personalization is enabled. AI Connect guides ChatGPT and Claude setup. | [API tests](../apps/api/src/app.worldCup.test.ts), [Convex tests](../convex/worldCup.test.ts). |
| Realtime MCP and bulk catalog tools | Playback commands use a separately granted playback scope and the existing Connect session. Batch catalog lookup and bulk playlist actions remain in the MCP registry. | [Connect MCP tools](../apps/api/src/mcp/connect.ts), [batch search](../apps/api/src/mcp/batch.ts), [MCP tests](../apps/api/src/mcp/server.test.ts). |
## Boundaries that matter

- The browser keeps one layout-owned audio element. On Android, `play/Player.kt` and its Media3 service own the sound and the only queue.
- Root workspaces use the root npm lockfile. LuvLyrics is built and tested with Gradle, one run at a time. The retired `apps/mobile` has its own lockfile; run `npm run mobile:check` only when it changes, after Convex tests finish. Desktop has its own Cargo lockfile.
- Changes to shared implementation modules copied into the API require `npm run sync:shared` and the infra parity test. `apps/api/src/types.ts` is a separate declaration seam. Review its shape alongside `packages/shared/types.ts`.
- Vercel production waits for the website build and Convex push to succeed. LuvLyrics is released by hand and Windows from `main`, each on its own channel. Check the matching version field and actual release gate.
- Local tests prove their exercised paths. Credentials, actual deployed routes, release signing, browser playback, Android installation and physical-device performance require their own evidence. Use the [audit baseline](../audit/CODEBASE-KNOWLEDGE.md) for the recorded check results.

