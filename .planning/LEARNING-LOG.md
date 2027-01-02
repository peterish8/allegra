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

## 2027-01-01 — LuvLyrics 2.0.0 (Kotlin): what went wrong

**24. YouTube Music search returned no songs in the app.** "The Book of Love" could not be found,
although earlier `curl` checks had looked fine.
*Cause:* the response used a different renderer, and `text()` in `yt/YTMusic.kt` did not accept a
`runs` array; `curl` never exercised the parser. *Fix:* `songsIn()` collects
`musicResponsiveListItemRenderer` anywhere, with `yt/YTMusicTest.kt`. *Rule:* check a reader with the
app's own parser, not with the raw response.

**25. Unit tests hung until the 590 s timeout.** *Cause:* the Liked light asked for a frame on every
frame, so `TroubleTest`'s main looper never went idle. *Fix:* a `delay()` between frames in
`ui/Hero.kt`. *Rule:* an endless Compose animation waits between frames.

**26. The Liked shader took several rebuilds.** Dotted wave, curling liquid and a page-wide opening
arch were each built and then rejected. The wanted picture was three blurred waves (the listener's
own sample), opening from the tapped tile. *Cause:* the reference pins were read as the spec without
first agreeing which part of them was meant. *Fix:* `res/raw/liked.frag`, one clock for tile and page.
*Rule:* show rendered frames before wiring a new visual into the app.

**27. The shader window would have restarted on every frame of the opening flight.** Caught before
shipping. *Cause:* its effect was keyed on the window size, which a shared element changes each
frame. *Fix:* fixed-size bitmaps stretched to the window.

**28. The old app's workflow would have replaced 2.0.0 on `apk-latest`.** Caught before the merge.
*Cause:* `mobile-apk.yml` published on every `apps/mobile` or `packages` change. *Fix:* it runs by
hand only (commit 7300726b).

**29. An empty Vercel project was reported as a broken website.** The `allegramusic` project's build
failed after the merge, and the session told the owner to add `CONVEX_DEPLOY_KEY` there.
*Cause:* the project was taken to serve `allegramusic.vercel.app` from its name; the domain belongs to
the `allegra` project, which had deployed. *Fix:* checked both projects' domains; the spare project was
removed. *Rule:* check which project holds a domain before calling the site broken.

**30. The live site showed "Music service is having a moment".** Home and search returned 502 while
playback routes were deployed correctly. *Cause:* Production `SAAVN_API_URL` still named a service
that did not answer; only the phone app had moved to the Worker. *Fix:* pointed it at the Worker and
redeployed. *Rule:* after moving a music source, change it for the website too and request `/api/home`.

**31. A downloaded song lost its cover on the other device.** *Cause:* `SongRow.song()` shows the
cover file on the phone, and `Song.snapshot()` sends only web links. *Fix:* `Song.web` keeps the web
cover (`live/CoverTravelTest.kt`). *Rule:* what travels to another device is never a file path.

**Would do differently:** look at the real output (parsed songs, rendered frames, every deployment)
before calling a step done.

## 2027-01-02 — LuvLyrics 2.2.0 (play on both, tablet): what went wrong

**32. A pause from the headset could be ignored while two devices played together.** Caught before
shipping by `SessionTest`. *Cause:* every small correction (a seek, a new queue, repeat) also started
the 1.5 s in which `live/Session.kt` takes the player's changes for its own. *Fix:* only loading,
playing and pausing start it. *Rule:* `hush()` goes with a change `asked()` could mistake for the listener's.

**33. 2.2.0 was merged with a failing test on `main`.** "A player that falls silent while a slow song
loads" failed: 495 of 496 passed. *Cause:* the first fix guarded only the `finally` of `copy()`; a
superseded load that cannot be cancelled still ran on into `hush()` in `alike()`. The owner had asked
for the release without waiting for the checks. The app's own loader can be cancelled, so the release
went ahead. *Fix:* `ensureActive()` straight after the load. *Rule:* after a suspending player call,
check that this job is still the current one.

**34. Tapping the open tab nearly changed what links do.** Caught before shipping. *Cause:* the new "top,
then back" was written into `Nav.open`, which links, voice and import call to clear a tab's pages.
*Fix:* `Nav.tap` for the finger, `Nav.open` unchanged, a case in `ui/StayTest.kt`.

**35. `convex/faces.ts` did not type-check, and nothing in it was wrong.** *Cause:* `_generated/api.d.ts`
did not know the new file, and the worktree has no `.env.local`. *Fix:* `npx convex codegen` with the dev
`CONVEX_DEPLOYMENT` set for that one command. *Rule:* run it after adding a file to `convex/`.

**36. `tests/infra/allegra-benchmark.test.mjs` failed in the worktree only.** *Cause:* `node_modules` is a
junction to the main checkout, and the test compares the path of `typescript.js`. *Fix:* none needed;
judge that test from a real install.

**37. The profile circle was too big.** The owner said so from a picture of the side menu. *Cause:* its size
was chosen on its own, not beside the row it stands in. *Fix:* smaller in all five places (`ui/OwnFace.kt`).

**38. Two readability checks failed on GitHub and passed on the PC.** *Cause:* "Try again" on the empty lyrics
page really was cut off with the largest text, but `EasyLargeTest` met that page only when the lyrics search
had failed in time. "Three to start with" was readable: `EasyBrightTest` opened Library while its songs were
still being written. *Fix:* the buttons stack (`Either`), `NoWordsTest` opens that page every time, and
`EasyTest` waits for its library and reads the empty one on purpose. *Rule:* a page that depends on timing
gets a test that opens it directly.

**Would do differently:** run a new test alone before the full suite, so it fails in a minute and not
after the merge.

**39. Saved rooms need a separate listening session.** A saved room keeps its name, icon, colour and members after everyone leaves. Creating a live session on entry lets the room use the existing presence and playback rules, with no heartbeats while it sits empty. Test simultaneous entry and access after removing a friendship.

---

---

> **Good entry:** "Learned that a proxy returning 200 instead of 206 makes an audio element unable to seek at all — the browser needs a byte-range to seek within. Took two hours to find because playback itself looked perfect."
>
> **Weak entry:** "Learned a lot about AWS today."
>
> The good one is a story you can tell on camera. The weak one is filler.
