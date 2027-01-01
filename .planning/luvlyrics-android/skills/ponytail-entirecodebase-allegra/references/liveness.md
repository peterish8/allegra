# Allegra liveness map: looks dead, is not

Static import graphs (knip, `tsc`, graft callers) miss every path below. Before a candidate
becomes a finding, run each check that matches its kind and record the command in the finding.
`rg` stands for ripgrep or the Grep tool; exclude `node_modules`, `.next`, `dist`, `graft/`.

## By kind of thing

| Kind | Reached through | Check |
| --- | --- | --- |
| Next.js file | File-system routing: `apps/web/app/**/{page,layout,route,loading,error,not-found}.tsx`, `next.config.ts`, `instrumentation*.ts`, `middleware.ts`/`proxy.ts` | Never report by import count. The web app has one catch-all page; views live in `apps/web/src/lib/routes.ts` (`AppView`, `parseRoute`, `paths`). |
| Web view or component | `App.tsx` view switch, `dynamic()`, `React.lazy`, flag-gated branches (`apps/web/src/lib/flags.ts`) | `rg "<ComponentName>" apps/web` including lazy imports by path string. |
| Web worker | `new Worker(new URL('./x.ts', import.meta.url))` in `ImportPage.tsx`, `liveKaraoke/processInWorker.ts`, `liveKaraoke/roformer/separatorClient.ts`, `lyricAlign/client.ts` | `rg "new URL\('\./<file>" apps/web/src`. |
| Web public asset | URL strings in TSX/CSS, `manifest`, metadata, the desktop shell, mobile share cards | `rg "<filename>" apps packages docs`. Models under `public/models` are git-ignored downloads. |
| Express route | `app.use('/api', …Router)` in `apps/api/src/app.ts`; called by URL string | `rg "'/api/<path>\|\`/api/<path>\|\"/<path>" apps packages tests docs/api-contract.md`. Installed LuvLyrics and Windows builds call production. Quiet `vercel logs` corroborate disuse; they do not prove it. |
| Express middleware or option | Conditional mounts (`options.importEnabled`, `options.recommendationPreview`) | Find where `createAppFromEnv.ts` sets the option before calling the branch dead. |
| MCP tool | Registered by name in `apps/api/src/mcp/tools.ts`, called by external MCP clients | Never dead by import count; dead only if unregistered. Contract: `docs/mcp-contract.md`. |
| OAuth endpoint | `/.well-known/*` rewrites in `vercel.json` → `apps/api/src/oauth/router.ts` | External clients only. `RISKY` at best. |
| Convex public function | `api.<module>.<fn>` (web, mobile), `anyApi` / `makeFunctionReference` (mobile `services/connect/convexTransport.ts`, `services/luvLink/client.ts`, `services/sync/LibrarySync.ts`; web `hooks/useConnect.ts`), string names `'module:fn'` from the API (`apps/api/src/db/convexGateway.ts` lists, `apps/api/src/db/convex.ts`) | `rg "<module>\.<fn>\b\|'<module>:<fn>'" apps packages convex tests`. Shipped phones call Convex directly, so a public function can be live with zero callers in this checkout. |
| Convex internal function | `internal.*` from `convex/crons.ts`, `ctx.scheduler.runAfter/runAt`, `ctx.runQuery/runMutation/runAction`, `convex/http.ts` | `rg "internal\.<module>\.<fn>" convex`. |
| Convex schema field or index | Read by handlers; old documents may still hold it | `rg "<field>" convex apps packages`; a field kept as `v.optional` may exist only for old rows. Removing one needs a migration and a data check, never a plain delete. |
| Convex component | `convex/convex.config.ts` (`app.use(...)`), root deps `@convex-dev/*` | Check the config before calling a root dependency unused. |
| Shared module | Imported directly by web (`@shared/...`), Convex and mobile; copied into the API by `scripts/sync-shared.mjs` `SHARED_COPIES` | `rg "<file-stem>" apps packages convex scripts/sync-shared.mjs`. Deleting a listed file means removing it from `SHARED_COPIES` and its API copy too. |
| `packages/connect` export | Imported by web and mobile through `packages/connect/src/index.ts` | Check both apps; mobile is outside the root workspaces, so root knip does not see its imports. |
| Mobile screen | Registered in `apps/mobile/src/navigation/RootNavigator.tsx` or a nested navigator; deep links in `hooks/useDeepLinks.ts` | `rg "<ScreenName>" apps/mobile/src`. |
| Mobile native module (JS side) | `NativeModules.X`, `requireNativeModule('X')` (`services/NativeStartup.ts` and others); `src/nativeModuleList.test.ts` pins the list | Check the Kotlin side registers it (`android/app/src/main/java/com/lyricflow/app/modules/**`, `MainApplication.kt`). |
| Kotlin class | Android manifest (services, receivers, widgets, activities), `MainApplication` package list, WorkManager workers, reflection | `rg "<ClassName>" apps/mobile/android`. Include `AndroidManifest.xml` and `res/xml/*`. |
| Mobile config | `app.json` plugins, `eas.json`, `babel.config.js`, `metro.config.js`, `jest.config.js` | A dependency listed only in these is live. |
| Mobile file guarded by a test | `designGuards.baseline.json`, `workletSafety.test.ts`, `nativeRegressions.test.ts`, `media3Version.test.ts` | These read files by path. `rg "<path>" apps/mobile/src/*.test.ts apps/mobile/src/*.json`. |
| Desktop | `bridge.js` and `mini.html` are compiled in with `include_str!` (`main.rs`) and injected into WebViews; `link.rs` handles the app protocol; `update.rs` reads release assets | `rg "<name>" apps/desktop apps/web/src`. A web global the bridge calls is live; knip cannot see any of this. |
| Script | `package.json` scripts (root and each app), `vercel.json` `buildCommand`, `.github/workflows/*.yml`, `docs/workflows.md` | `rg "<script-name>" package.json apps/*/package.json vercel.json .github docs`. |
| Test file | Runner globs: API `src/**/*.test.ts`, web `src/lib/*.test.ts` only, root `convex:test` lists files explicitly, `infra:test` lists files explicitly, mobile Jest, Playwright `tests/e2e` | A test outside its runner's glob never runs. That is a real finding (dead test or missing gate); say which. |
| Doc or planning file | Linked from `CLAUDE.md`, `AGENTS.md`, `docs/**`, `audit/**`, `apps/mobile/CLAUDE.md`, handoffs, memory | `rg "<filename>" --glob '*.md' .` before proposing removal or archive. |
| Environment variable | `apps/api/src/config.ts`, `createAppFromEnv.ts`, `NEXT_PUBLIC_*` in web, workflow `env:` blocks, `scripts/sync-vercel-env.mjs` | Code reading an env var that no environment sets is dead; you cannot see Vercel's values, so this is `VERIFY` unless the user confirms. |

## Outside-the-checkout callers

These decide `VERIFY/DECIDE` versus `REMOVE` for public surface (routes, public Convex
functions, schema fields, MCP tools, OAuth endpoints, desktop-used web globals).

Absence from `origin/main` does **not** mean never shipped: branch APKs, preview deployments,
`apk-latest` and `desktop-latest` releases, cherry-picks and stale refs all exist. Classify new
public surface by deployment evidence (release assets, preview builds, Convex dev/prod pushes),
not branch membership. Purely internal code with no runtime registration needs no such check.

1. **Installed LuvLyrics builds.** Phones update from `apk-latest`, but old builds keep running
   until they update. They call Express routes and public Convex functions as they existed when
   built. Check the oldest version still able to run before removing anything they call.
2. **Installed Allegra for Windows.** Wraps the live site, so web changes reach it at once, but
   `bridge.js` hooks ship with the installer. Web globals the bridge uses stay until a desktop
   release without them is out.
3. **Production data.** Convex documents written by older code. Schema changes need a migration.
4. **External clients.** MCP clients and OAuth clients call by URL and tool name.
5. **Crons and the scheduler.** Run without any UI caller.

## Commands cookbook

```bash
# Unused files, exports, dependencies per root workspace
npx knip --workspace apps/web
npx knip --workspace apps/api
npx knip --workspace packages/shared
npx knip --workspace packages/connect
npm run knip:mobile -- --no-progress     # files only; proves nothing about deps or exports

# Unused locals and parameters, without touching tsconfig
npx tsc --noEmit --noUnusedLocals --noUnusedParameters -p apps/web
npx tsc --noEmit --noUnusedLocals --noUnusedParameters -p apps/api/tsconfig.json

# Callers and blast radius
graft callers <symbol> --depth all
graft grep "<literal>"

# Express routes with their callers
rg -n "router\.(get|post|put|patch|delete)\('" apps/api/src/routes
rg -n "/api/" apps/web/src apps/mobile/src apps/desktop/src

# Convex functions and every way they are referenced
rg -n "export const \w+ = (query|mutation|action|internalQuery|internalMutation|internalAction)" convex --glob '!_generated/**'
rg -n "api\.\w+\.\w+|internal\.\w+\.\w+|'\w+:\w+'" apps packages convex --glob '!**/_generated/**'

# Debt markers
rg -n "(//|#) ?ponytail:|TODO|FIXME|HACK|@ts-expect-error|@ts-ignore|eslint-disable|as unknown as|: any\b|<any>" apps packages convex --glob '!**/node_modules/**' --glob '!**/_generated/**'

# Tracked or not, and last touched
git ls-files <path>
git log -1 --format='%h %ad %s' --date=short -- <path>
```
