# Allegra codebase map

Source checked 2026-12-18 against `main` at `99e448e5`. The checkout targets LuvLyrics 1.82.0
and Allegra for Windows 0.3.1. Check the matching workflow, release asset, or device before
claiming that a feature or version has shipped.

## Start here

1. Read the [session brief](session-start.md) and [agent rules](../CLAUDE.md), then use the row for your task below.
2. Load the matching [codebase knowledge](../audit/CODEBASE-KNOWLEDGE.md) section and its cited source entry points. The core brief is enough to choose the owning layer.
3. Check the live diff before changing a cited area. The [fix backlog](../audit/FIX-BACKLOG.md) records findings against the initial audit snapshot. Concurrent playback work can change their status.

| Change | Read first | Entry points |
| --- | --- | --- |
| Web routes, shell or controls | [Architecture](architecture.md), [web design](../DESIGN.md), audit §§2, 5, 9 | [Root layout](../apps/web/app/layout.tsx) → [ClientShell](../apps/web/app/ClientShell.tsx) → [App](../apps/web/src/App.tsx). App routes local and remote transport. [useAudioPlayer](../apps/web/src/hooks/useAudioPlayer.ts) owns the browser audio lifecycle. |
| Express API and providers | [API contract](api-contract.md), [provider integration](provider-integration.md), audit §§4, 7 | [Vercel API export](../api/index.ts) → [Express app](../apps/api/src/app.ts) → [service wiring](../apps/api/src/services.ts). Catalog supplies the stream destination. Preserve Range and 206 in the [stream resolver](../apps/api/src/lib/streamResolver.ts). |
| Auth, accounts and library | [Google setup](auth-convex-google.md), [API contract](api-contract.md), audit §§2, 4, 7 | [Convex Auth](../convex/auth.ts), [Express auth](../apps/api/src/auth/auth.ts), [schema](../convex/schema.ts), [shared library operations](../packages/shared/library.ts), [mobile outbox](../apps/mobile/src/services/sync/LibrarySync.ts). Convex Auth owns users. Listener data lives in profiles and dedicated tables. |
| Connect and LuvLink | [Connect contract](connect-contract.md), [LuvLink contract](luvlink-contract.md), audit §§2, 4 | [Connect session](../packages/connect/src/connectSession.ts), [routing](../packages/connect/src/routing.ts), [Connect functions](../convex/connect.ts), [LuvLink functions](../convex/luvLink.ts). Connect is account-scoped. LuvLink is room-scoped. Audio stays on the playing device. |
| Music World Cup and taste signals | [API contract](api-contract.md), [MCP contract](mcp-contract.md#music-world-cup) | [Web Cup](../apps/web/src/components/WorldCupPage.tsx), [Android Cup](../apps/mobile/src/screens/WorldCupScreen.tsx), [API routes](../apps/api/src/routes/worldCup.ts), [service](../apps/api/src/services/worldCup.ts), [shared bracket and vote rules](../packages/shared/worldCup.ts), [Convex persistence](../convex/worldCup.ts), [recommendations](../apps/api/src/services/recommendations.ts). |
| AI Connect and MCP | [MCP contract](mcp-contract.md) | [Setup and prompts](../apps/web/src/components/AiConnectPage.tsx), [MCP HTTP server](../apps/api/src/mcp/server.ts), [tool registry](../apps/api/src/mcp/tools.ts), [device and playback tools](../apps/api/src/mcp/connect.ts). |
| Android player, library or design | [Mobile rules](../apps/mobile/CLAUDE.md), [mobile design](../apps/mobile/DESIGN.md), audit §§2, 9–11 | [RootNavigator](../apps/mobile/src/navigation/RootNavigator.tsx), [PlayerContext](../apps/mobile/src/contexts/PlayerContext.tsx), [NativeAudioPlayer](../apps/mobile/src/services/NativeAudioPlayer.ts), [Kotlin playback](../apps/mobile/android/app/src/main/java/com/lyricflow/app/playback). |
| Windows shell | [Desktop README](../apps/desktop/README.md), audit §§2, 11 | [Main and mini WebViews](../apps/desktop/src/main.rs), [page bridge](../apps/desktop/src/bridge.js), [updater](../apps/desktop/src/update.rs). Hosted UI changes reach the Windows app through the live site. |
| Deploy, updates or verification | [Workflows](workflows.md), audit §§10–12 | [Vercel routing](../vercel.json), [Vercel build](../scripts/vercel-build.mjs), [root CI](../.github/workflows/ci.yml), [APK workflow](../.github/workflows/mobile-apk.yml), [Windows workflow](../.github/workflows/desktop.yml). |

## Recent changes in source

| Revision | What is present | Where to work |
| --- | --- | --- |
| 1.82.0 source and web PR #174 | Private Quick and AI Cups share account progress across web and Android. Create opens the Cup on Android. Completed Cups show the podium and can export private playlists. Votes feed the recommendation mix and the MCP taste summary when personalization is enabled. AI Connect guides ChatGPT and Claude setup. | [Android Create](../apps/mobile/src/components/nav/CreateSheet.tsx), [Stream shelf](../apps/mobile/src/components/stream/WorldCupShelf.tsx), [API tests](../apps/api/src/app.worldCup.test.ts), [Convex tests](../convex/worldCup.test.ts). |
| Realtime MCP and bulk catalog tools | Playback commands use a separately granted playback scope and the existing Connect session. Batch catalog lookup and bulk playlist actions remain in the MCP registry. | [Connect MCP tools](../apps/api/src/mcp/connect.ts), [batch search](../apps/api/src/mcp/batch.ts), [MCP tests](../apps/api/src/mcp/server.test.ts). |
| Android 1.80–1.81 source | Auto Ambient uses an idle threshold. Playlist detail uses one song search field. | [Ambient idle rules](../apps/mobile/src/utils/ambientIdle.ts), [AmbientMode](../apps/mobile/src/components/player/AmbientMode.tsx), [playlist detail](../apps/mobile/src/screens/PlaylistDetailScreen.tsx). |

## Boundaries that matter

- The browser keeps one layout-owned audio element. Android's Kotlin Media3 service and queue engine own Android audio and its confirmed state. JavaScript mirrors native state and routes intent. Keep web, Android native and Expo fallback behavior distinct.
- Root workspaces use the root npm lockfile. Mobile has its own lockfile and native tests. Run the root gate, then `npm run mobile:check` after Convex tests finish. Desktop has its own Cargo lockfile.
- Changes to shared implementation modules copied into the API require `npm run sync:shared` and the infra parity test. `apps/api/src/types.ts` is a separate declaration seam. Review its shape alongside `packages/shared/types.ts`.
- Vercel production waits for the website build and Convex push to succeed. Mobile and Windows release workflows use separate channels. Check the matching version field and actual release gate.
- Local tests prove their exercised paths. Credentials, actual deployed routes, release signing, browser playback, Android installation and physical-device performance require their own evidence. Use the [audit baseline](../audit/CODEBASE-KNOWLEDGE.md) for the recorded check results.

