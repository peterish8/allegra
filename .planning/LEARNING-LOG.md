# LEARNING LOG

> **Learning & Growth is a named judging criterion.** This file is scored material.
> Fill it in at every checkpoint. It cannot be honestly reconstructed the night before — and a reconstructed one reads exactly like a reconstructed one.

One entry per person per checkpoint. Two minutes each. Specific beats profound.

---

### Template
```
## T+__ — <name>
**Did:** 
**Learned:** (something you didn't know this morning)
**Stuck on:** 
**Would do differently:** 
```

---

## T+0 — kickoff

**P1:**
**P2:**
**P3:**
**P4:**

---

## 2026-09-21 — Sing / AWS Batch (team)

**Did:** Replaced Scarleta karaoke with AWS Batch Spot dual-stem Sing on `fe/karaoke-aws`; deleted `fe/karaoke-scarleta`; wrote decisions + deploy docs; updated `.planning` so “visual-only karaoke” is no longer the story.

**Learned:** Keeping `KaraokeService` + the claim/dedupe seam mattered more than swapping HTTP providers — concurrency safety and “generate once” live above Scarleta/Batch. Also: an infra test that bans `@aws-sdk/*` forced an explicit allowlist for Batch+S3 only, instead of silently violating the hand-rolled SigV4 rule elsewhere.

**Stuck on:** Live GPU E2E (quota + CFN deploy) — left as human follow-up; agent session was code+CFN only.

**Would do differently:** Encode job identity in Batch parameters from day one (not only an in-memory map) before the first restart during polling.

Canonical: `docs/karaoke-aws-decisions.md`.

## Next dev served 404 for every route, including `/`

**What happened:** after running `next build` to inspect the Vercel output, `next dev` in the same
directory answered `404` with an empty body for `/`, `/discover`, everything. The app directory was
intact and the build had just succeeded, so it read like a routing or config bug. It was neither:
`.next/` held production build artifacts, and dev mode read them instead of compiling.

**The fix:** `rm -rf apps/web/.next`. Two racing `next dev` processes (one left over from another
terminal, which had silently taken port 5174) made it look intermittent on top of that.

**What it cost:** most of an hour chasing `turbopack.root` and the optional catch-all route, both of
which were fine.

**Would do differently:** treat "every route 404s, including the root" as a stale-artifact symptom
rather than a routing one — a real routing bug almost always spares `/`. Clear `.next` and confirm
exactly one dev server before reading any config.

---

## 2026-10-05 — Blend, import and Spotify transfer: what went wrong

Each of these shipped, or nearly shipped, looking finished. Rules distilled from them are in
`CLAUDE.md` ("Before you call it done"); the choices they led to are in `docs/decisions.md`.

**1. A whole feature returned 404.** `routes/spotify.ts` was written, tested in isolation and
documented, but never mounted in `app.ts`. Nothing failed: unit tests called the service, not HTTP.
*Fix:* mounted it, plus a supertest that hits `/api/spotify/status` and expects 401, not 404.
*Rule:* a new router ships with one request-level test through `createApp`.

**2. The API would not compile on a clean checkout.** `apps/api/src/shared/spotify.ts` was missing:
the shared file existed in `packages/shared` but `npm run sync:shared` had not been run.
*Rule:* any edit under `packages/shared` is followed by `npm run sync:shared` and a root typecheck.

**3. Spotify's 2026 Web API is not the one in tutorials.** Three silent differences:
the playlist list no longer reliably carries `tracks.total` (renamed `items`, often missing), so every
playlist read "0"; the `/playlists/{id}/items` page has no `snapshot_id`, so "playlist edited mid-scan"
detection never fired; and in development mode a playlist you don't own answers 403.
*Fix:* counts from `/playlists/{id}/items?limit=1&fields=total`, snapshot from the playlist object,
a plain 403 message. PixelPlayer (`aclones/PixelPlayer/.../SpotifyApiClient.kt`) had already solved
the count; reading a working client first would have saved a round trip with the owner.

**4. "Daily sync" synced 50 songs a day.** The daily hook ran one 50-row step per playlist, so a
500-song playlist took ten days and new songs waited for the scan to wrap.
*Fix:* steps run until a 45 s budget, the API answers `{ more }`, Convex calls again (max 40 rounds),
and an unchanged `snapshot_id` costs nothing.

**5. The daily switch looked broken.** It only re-checks playlists synced once; the owner turned it
on without syncing anything, and nothing happened. Production logs (`vercel logs`) showed no
`/api/spotify/sync` call at all, which settled it in one query.
*Rule:* read the production logs before theorising about a user-reported failure.

**6. Matching rejected most Indian film songs.** "Exact" required the same *lead* artist; Spotify
lists the composer first ("Mithoon, Arijit Singh"), Saavn often only the singer. Sync auto-adds only
exact matches and has no review screen, so those songs were silently dropped.
*Fix:* same title + a shared artist + a length within 5 s is exact. The match cache key was bumped
(`import-match-v3`), otherwise 30 days of old "close" results would have survived the fix.
*Rule:* changing a scorer means bumping its cache key.

**7. Hard-coded production URLs.** The OAuth callback redirected to `allegravibe.vercel.app/import`
even in local dev. *Fix:* derive the return page from `SPOTIFY_REDIRECT_URI`'s origin.

**8. Sign-in lost the page you were on.** `signIn('google')` had no `redirectTo`, so following an
invite link while signed out ended on the home page and the invite was gone.
*Fix:* pass the current path; Convex's redirect allow-list already accepted same-site paths.

**9. A message that never showed.** The web panel set "Spotify is connected" from `?spotify=` and the
account effect cleared it in the same render, because `refresh()` calls `setMessage('')`
synchronously. *Fix:* declare the URL-result effect after the account effect and gate it on the account.

**10. Convex was quietly behind the code.** The local site threw `Could not find public function for
'connect:disconnect'`: the dev deployment had never been pushed, and `_generated/api.d.ts` had been
hand-edited to make types pass. *Fix:* `npx convex dev --once` (pushes and regenerates).
*Rule:* never hand-edit `convex/_generated`; push dev after any `convex/` change.

**11. A glow that ignored its opacity.** The hovered-cover glow had `opacity: 0.18` in CSS, but
`motion`'s `animate={{ opacity: 1 }}` writes an inline style that wins, so every "tone it down" edit
did nothing. *Fix:* the target opacity lives in `animate`.

**12. Unreadable member discs.** Three of the six disc colours were near-black tokens
(`--accent-deep`, `--field-*`) under dark initials, and two members could hash to the same colour.
*Fix:* six bright tones and per-Blend assignment (`lib/blendTones.ts`).

**13. A lonely Blend deleted on schedule.** The sweep timed "nobody joined" from `createdAt`, so a
months-old pair that dropped to one member was deleted the next night.
*Fix:* `waitingSince`, set when a Blend becomes (or is re-invited as) one member.

**14. "Close" import matches were pre-ticked**, so a different recording imported unless someone
noticed. Only exact matches start ticked now; a "Tick all" button keeps bulk review fast.

**15. A phone release that looked like no release.** `apps/mobile/app.json` stayed `1.0.7`, so
About → Updates offered "1.0.7" to people on 1.0.7. Now a rule in both CLAUDE.md files.

**16. Design misreads cost three rounds.** "Frosted glass" meant *clear* glass showing the moving
backdrop, not a dark veil; "less vibrant" needed a real opacity change (see 11). Asking which
element, or sharing a screenshot before polishing, would have been faster.

**17. Spotify-created playlists did not satisfy the library edit contract.** During the handoff,
`SpotifyTransferService.sync` still generated `spotify:<playlistId>`, while `parseLibraryOps`
accepted only letters, numbers, `_` and `-`. A direct parser check rejected the generated ID and
accepted `spotify-<playlistId>`.
*Cause:* the transfer called `auth.library.apply` directly; its service test used a fake that
accepted every operation, bypassing the device request parser.
*Fix:* **fixed 2026-10-05**: the transfer now generates `spotify-<playlistId>`, and the transfer
test runs the generated ops through `parseLibraryOps` (it fails on the old `spotify:` form). No
migration was needed: production Convex held 0 `spotifyPlaylists`, 0 `spotifyReceipts` and 0
library playlists with a `spotify:` ID, because no sync had run since release.
*Rule:* generated playlist IDs must pass `parseLibraryOps` in the transfer regression test.

**18. A shared identity change broke existing deduplication checks.** An intermediate identity
implementation used only a lead credit and failed existing API/web tests.
*Cause:* fuzzy import matching and canonical recording identity were treated as the same rule.
*Fix:* `packages/shared/identity.ts` normalised and sorted complete credited names, preserving
word order inside each name, Unicode marks and recording versions; `identity.test.ts` covered
those distinctions. The subsequent root test run passed.

**19. The mobile invite test expected an invalid code to open.** The full mobile run failed in
`src/hooks/useDeepLinks.test.ts` on `ABCD1234`; the production parser rejected it.
*Cause:* the test fixture did not satisfy the lowercase 12-character invite alphabet.
*Fix:* used the valid `abcdefghjkmn` fixture; the four focused deep-link tests passed. The earlier
full-run failure log remains historical evidence, not a current release result.
*Rule:* valid invite fixtures must satisfy the production generator's length and alphabet.

**20. Concurrent validation looked like a Convex regression.** Mobile coverage ran for about
732 seconds while root/Convex checks also ran; the standalone Convex log showed timeout failures.
*Cause:* competing validation processes overloaded this host. The same six Convex files passed
after the mobile run ended, without increasing their timeout.
*Fix:* the subsequent `npm.cmd test` run passed, including 66 Convex tests in 2.67 seconds.
*Rule:* rerun timed-out Convex checks without overlapping mobile coverage before changing timeouts.

**21. The session summary no longer described the live release.** The initial handoff context
described unfinished worker changes; the checkout already had the implementation merged and later
fixes on `main`.
*Cause:* another session advanced Git and the APK workflow after the earlier summary.
*Fix:* checked `git status`, local/remote SHAs, `gh run view` and `gh release view apk-latest`
before writing the handoff. Published 1.0.8 and the in-progress 1.0.9 release were kept distinct.
The final check confirmed the 1.0.9 workflow succeeded and published; the handoff was updated again.

**22. The Join button sat under the phone's player.** An invite link opened a popup that rendered
beneath the mini player and bottom nav, so it could not be tapped. The popup had `z-index: 90`, above
the player's 40, yet still lost.
*Cause:* the page wrapper is a `motion.section` that animates `transform`. A transformed ancestor
becomes the containing block and stacking context for `position: fixed` children, so the popup's
z-index only competed inside the page.
*Fix:* Blend sheets, the join popup and every info walkthrough render through `createPortal` to
`<body>`, at z-index 110 (above the player and nav, under sign-in at 120).
*Rule:* an overlay inside an animated page is portalled to `<body>`; check it at 375 px with the
player showing.

**23. Browse showed Hindi to everyone.** "Loved right now" and "Top 10 today" ignored the listener's
languages although the catalog could already build per-language shelves (`getLanguageHome`).
*Cause:* `GET /api/home` never passed any languages in, and no client asked.
*Fix:* `/api/home` takes `languages` and a `region` (a state, or the Vercel geo headers); the web
sends the listener's top played languages and a Settings → Browse region. Tamil Nadu now gets Tamil.
*Rule:* when a service has a personalised path, trace a request end to end and see it taken.

**Would do differently:** before reporting a feature finished, hit it live: the route, the
deployment, the device. Passing service tests alone did not prove the API boundary or release;
refresh the checkout and release evidence before handing work to the next session.

---

## 2026-12-25 — Android CI speed: what went wrong

**24. A 2.3 GB emulator snapshot cache that no other PR could use.** #182 cached the emulator
snapshot in `mobile-ci.yml`; the first run saved 2.3 GB under its own pull request.
*Cause:* Mobile CI runs only on pull requests, a cache saved there is scoped to that PR, and the
repository has about 10 GB of cache for everything. *Fix:* the snapshot steps were removed (#183).
*Rule:* before caching in a PR-only workflow, say who restores it; check with `gh cache list`.

**25. A failed `apt-get update` would have passed the ccache install step.** Review caught it on #181.
*Cause:* under `set -e` a failure on the left of `a && b` does not stop the script. *Fix:*
`.github/actions/android-ccache/action.yml` uses an `if` block and `command -v ccache` (`c1731ff1`).
*Rule:* required commands in a `run` step go on their own lines, not in an `&&` chain.

**26. The speed estimate was too hopeful.** The PR check was estimated at 11–14 min; the first run
took 17.1 min (from 21.5), and #181 alone took 24.8 min.
*Cause:* the estimate came before any measured run, and the first runs had no compiler cache.
*Fix:* the measured figures were reported. *Rule:* label a build time as measured or estimated, and
compare warm-cache runs before claiming a gain.

**27. The workflow doc still described the old PR build.** `docs/workflows.md` said arm64 + x86_64
after #182 changed it to x86_64 only.
*Cause:* #182 changed the workflow without the doc. *Fix:* the line was updated on
`docs/ci-build-lessons`. *Rule:* a workflow behaviour change updates `docs/workflows.md`.

**Would do differently:** treat cache scope and cache size as part of a CI change, and measure a run
before quoting what it saves.

---

---

> **Good entry:** "Learned that a proxy returning 200 instead of 206 makes an audio element unable to seek at all — the browser needs a byte-range to seek within. Took two hours to find because playback itself looked perfect."
>
> **Weak entry:** "Learned a lot about AWS today."
>
> The good one is a story you can tell on camera. The weak one is filler.
